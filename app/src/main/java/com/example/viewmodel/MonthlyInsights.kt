package com.example.viewmodel

import androidx.compose.runtime.Immutable
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.util.LedgerFormatters
import kotlin.math.abs
import kotlin.math.roundToInt

/** How an insight should be coloured: good news (blue), a warning (red) or neutral. */
enum class InsightTone { GOOD, BAD, NEUTRAL }

@Immutable
data class InsightNote(val title: String, val detail: String, val tone: InsightTone)

@Immutable
data class InsightCategoryDelta(
    val categoryId: String,
    val name: String,
    val colorHex: String,
    val current: Double,
    val previous: Double
) {
    val change: Double get() = current - previous
}

@Immutable
data class InsightTopExpense(val transaction: LedgerTransaction, val categoryName: String, val colorHex: String)

@Immutable
data class InsightMonthBar(
    val year: Int,
    val monthZeroBased: Int,
    val label: String,
    val income: Double,
    val expense: Double
) {
    val net: Double get() = income - expense
}

@Immutable
data class MonthlyInsights(
    val year: Int,
    val monthZeroBased: Int,
    val label: String,
    val income: Double,
    val expense: Double,
    val previousIncome: Double,
    val previousExpense: Double,
    /** Average monthly expense over the 6 months before this one (only months with any activity). */
    val averageExpense: Double,
    val daysInMonth: Int,
    /** Days of this month that have passed (all of them for past months, 0 for future months). */
    val daysElapsed: Int,
    val isCurrentMonth: Boolean,
    val dailyExpense: List<Double>,
    val previousDailyExpense: List<Double>,
    /** Expense per weekday, Monday first. */
    val weekdayExpense: List<Double>,
    val categoryDeltas: List<InsightCategoryDelta>,
    val topExpenses: List<InsightTopExpense>,
    val trend: List<InsightMonthBar>,
    val transactionCount: Int,
    val noSpendDays: Int,
    val notes: List<InsightNote>
) {
    val net: Double get() = income - expense

    /** Share of income kept, 0..100 (can be negative when spending exceeds income). Null without income. */
    val savingsRate: Double? get() = if (income > 0.0) (net / income) * 100.0 else null

    val averageDailyExpense: Double get() = if (daysElapsed > 0) expense / daysElapsed else 0.0

    /** Expected month-end expense at the current pace; equals [expense] for finished months. */
    val projectedExpense: Double
        get() = if (isCurrentMonth && daysElapsed in 1 until daysInMonth) {
            averageDailyExpense * daysInMonth
        } else {
            expense
        }

    val hasData: Boolean get() = income != 0.0 || expense != 0.0
}

/** Pure calculator for the Monthly Insights report. Safe to run on a background thread. */
object MonthlyInsightsCalculator {

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val WEEKDAYS_FULL = listOf("Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")
    private val PALETTE = com.example.ui.theme.ChartColorHexes

    /** Monday = 0 … Sunday = 6. Epoch day 0 (1 Jan 1970) was a Thursday. */
    fun weekdayIndex(epochDay: Long): Int = Math.floorMod(epochDay + 3L, 7L).toInt()

    fun compute(
        bundle: LedgerDataBundle,
        year: Int,
        monthZeroBased: Int,
        todayEpochDay: Long = LedgerFormatters.todayEpochDay(),
        trendMonths: Int = 12
    ): MonthlyInsights {
        val monthIdx = year * 12 + monthZeroBased
        val prevIdx = monthIdx - 1
        val firstTrendIdx = monthIdx - (trendMonths - 1).coerceAtLeast(0)
        val firstAvgIdx = monthIdx - 6
        val windowStartIdx = minOf(firstTrendIdx, firstAvgIdx)

        fun bounds(idx: Int): Pair<Long, Long> = LedgerFormatters.monthEpochBounds(idx / 12, idx % 12)

        val (monthStart, monthEnd) = bounds(monthIdx)
        val (prevStart, prevEnd) = bounds(prevIdx)
        val windowStart = bounds(windowStartIdx).first
        val daysInMonth = (monthEnd - monthStart + 1).toInt()
        val prevDays = (prevEnd - prevStart + 1).toInt()

        // Month starts for every month in the window, used to bucket each transaction.
        val windowSize = monthIdx - windowStartIdx + 1
        val monthStarts = LongArray(windowSize + 1)
        for (i in 0..windowSize) monthStarts[i] = bounds(windowStartIdx + i).first
        val incomeByMonth = DoubleArray(windowSize)
        val expenseByMonth = DoubleArray(windowSize)
        val activeMonth = BooleanArray(windowSize)

        val daily = DoubleArray(daysInMonth)
        val prevDaily = DoubleArray(prevDays)
        val weekday = DoubleArray(7)
        val catCurrent = HashMap<String, Double>()
        val catPrevious = HashMap<String, Double>()
        val monthExpenses = ArrayList<LedgerTransaction>()
        var txCount = 0

        bundle.transactions.forEach { tx ->
            val day = tx.epochDay
            if (day < windowStart || day > monthEnd) return@forEach
            val type = tx.txType()
            if (day in monthStart..monthEnd) txCount++
            if (type == TransactionType.TRANSFER) return@forEach

            // Locate the month bucket (window is at most ~13 months, linear scan is fine).
            var b = 0
            while (b < windowSize - 1 && day >= monthStarts[b + 1]) b++
            activeMonth[b] = true
            if (type == TransactionType.INCOME) incomeByMonth[b] += tx.amount else expenseByMonth[b] += tx.amount

            if (type != TransactionType.EXPENSE) return@forEach
            val catKey = tx.categoryId ?: "uncategorized"
            if (day in monthStart..monthEnd) {
                daily[(day - monthStart).toInt()] += tx.amount
                weekday[weekdayIndex(day)] += tx.amount
                catCurrent[catKey] = (catCurrent[catKey] ?: 0.0) + tx.amount
                monthExpenses.add(tx)
            } else if (day in prevStart..prevEnd) {
                prevDaily[(day - prevStart).toInt()] += tx.amount
                catPrevious[catKey] = (catPrevious[catKey] ?: 0.0) + tx.amount
            }
        }

        val cur = windowSize - 1
        val income = incomeByMonth[cur]
        val expense = expenseByMonth[cur]
        val prevIncome = if (cur >= 1) incomeByMonth[cur - 1] else 0.0
        val prevExpense = if (cur >= 1) expenseByMonth[cur - 1] else 0.0

        val avgStart = firstAvgIdx - windowStartIdx
        var avgSum = 0.0
        var avgCount = 0
        for (i in avgStart until cur) {
            if (i >= 0 && activeMonth[i]) {
                avgSum += expenseByMonth[i]
                avgCount++
            }
        }
        val averageExpense = if (avgCount > 0) avgSum / avgCount else 0.0

        val isCurrentMonth = todayEpochDay in monthStart..monthEnd
        val daysElapsed = when {
            todayEpochDay > monthEnd -> daysInMonth
            todayEpochDay < monthStart -> 0
            else -> (todayEpochDay - monthStart + 1).toInt()
        }
        var noSpendDays = 0
        for (d in 0 until daysElapsed) if (daily[d] <= 0.0) noSpendDays++

        // Category colours follow the same order as the Stats report (largest first).
        val colorFor = HashMap<String, String>()
        (catCurrent.keys + catPrevious.keys).distinct()
            .sortedWith(compareByDescending<String> { catCurrent[it] ?: 0.0 }.thenByDescending { catPrevious[it] ?: 0.0 })
            .forEachIndexed { i, key -> colorFor[key] = PALETTE[i % PALETTE.size] }

        fun catName(key: String) = bundle.categoryById(key)?.name ?: "Uncategorized"

        val deltas = (catCurrent.keys + catPrevious.keys).distinct().map { key ->
            InsightCategoryDelta(
                categoryId = key,
                name = catName(key),
                colorHex = colorFor[key] ?: PALETTE[0],
                current = catCurrent[key] ?: 0.0,
                previous = catPrevious[key] ?: 0.0
            )
        }.sortedWith(compareByDescending<InsightCategoryDelta> { it.current }.thenByDescending { it.previous })

        val topExpenses = monthExpenses
            .sortedWith(compareByDescending<LedgerTransaction> { it.amount }.thenByDescending { it.epochDay })
            .take(5)
            .map { tx ->
                val key = tx.categoryId ?: "uncategorized"
                InsightTopExpense(tx, catName(key), colorFor[key] ?: PALETTE[0])
            }

        val trendStart = firstTrendIdx - windowStartIdx
        val trend = (trendStart..cur).map { i ->
            val idx = windowStartIdx + i
            val y = idx / 12
            val m = idx % 12
            val label = if (y != year) "${MONTHS[m]} '${(y % 100).toString().padStart(2, '0')}" else MONTHS[m]
            InsightMonthBar(y, m, label, incomeByMonth[i], expenseByMonth[i])
        }

        val base = MonthlyInsights(
            year = year,
            monthZeroBased = monthZeroBased,
            label = LedgerFormatters.formatMonthYear(year, monthZeroBased),
            income = income,
            expense = expense,
            previousIncome = prevIncome,
            previousExpense = prevExpense,
            averageExpense = averageExpense,
            daysInMonth = daysInMonth,
            daysElapsed = daysElapsed,
            isCurrentMonth = isCurrentMonth,
            dailyExpense = daily.toList(),
            previousDailyExpense = prevDaily.toList(),
            weekdayExpense = weekday.toList(),
            categoryDeltas = deltas,
            topExpenses = topExpenses,
            trend = trend,
            transactionCount = txCount,
            noSpendDays = noSpendDays,
            notes = emptyList()
        )
        return base.copy(notes = buildNotes(base, bundle.settings.mainCurrencySymbol))
    }

    /** Percent change from [previous] to [current]; null when there is nothing to compare with. */
    fun percentChange(current: Double, previous: Double): Double? =
        if (previous > 0.0) ((current - previous) / previous) * 100.0 else null

    private fun buildNotes(i: MonthlyInsights, symbol: String): List<InsightNote> {
        if (!i.hasData) return emptyList()
        val notes = mutableListOf<InsightNote>()
        fun money(v: Double) = LedgerFormatters.formatLakhs(v, symbol)

        i.savingsRate?.let { rate ->
            val r = rate.roundToInt()
            notes += when {
                r >= 30 -> InsightNote("Excellent savings", "You kept $r% of your income this month.", InsightTone.GOOD)
                r >= 10 -> InsightNote("Healthy savings", "You kept $r% of your income. 20% or more is a good target.", InsightTone.GOOD)
                r >= 0 -> InsightNote("Thin margin", "Only $r% of your income was left after spending.", InsightTone.NEUTRAL)
                else -> InsightNote("Spent more than earned", "Expenses were ${abs(r)}% higher than income.", InsightTone.BAD)
            }
        }

        percentChange(i.expense, i.previousExpense)?.let { pct ->
            val p = abs(pct).roundToInt()
            if (p >= 1 && (!i.isCurrentMonth || i.daysElapsed >= i.daysInMonth)) {
                notes += if (pct < 0) {
                    InsightNote("Spending down", "$p% less than last month (${money(i.previousExpense)}).", InsightTone.GOOD)
                } else {
                    InsightNote("Spending up", "$p% more than last month (${money(i.previousExpense)}).", InsightTone.BAD)
                }
            }
        }

        if (i.isCurrentMonth && i.daysElapsed in 1 until i.daysInMonth && i.expense > 0.0) {
            val projected = i.projectedExpense
            val compareTo = if (i.previousExpense > 0.0) i.previousExpense else i.averageExpense
            val tone = when {
                compareTo <= 0.0 -> InsightTone.NEUTRAL
                projected > compareTo * 1.05 -> InsightTone.BAD
                projected < compareTo * 0.95 -> InsightTone.GOOD
                else -> InsightTone.NEUTRAL
            }
            notes += InsightNote(
                "On pace for ${money(projected)}",
                "At ${money(i.averageDailyExpense)} a day, ${i.daysInMonth - i.daysElapsed} days to go.",
                tone
            )
        }

        if (i.averageExpense > 0.0 && i.expense > 0.0 && (!i.isCurrentMonth || i.daysElapsed >= i.daysInMonth)) {
            val pct = ((i.expense - i.averageExpense) / i.averageExpense * 100.0).roundToInt()
            if (abs(pct) >= 10) {
                notes += if (pct > 0) {
                    InsightNote("Above your average", "$pct% above your 6-month average of ${money(i.averageExpense)}.", InsightTone.BAD)
                } else {
                    InsightNote("Below your average", "${abs(pct)}% below your 6-month average of ${money(i.averageExpense)}.", InsightTone.GOOD)
                }
            }
        }

        i.categoryDeltas
            .filter { it.previous > 0.0 && it.change > 0.0 }
            .maxByOrNull { it.change }
            ?.let { d ->
                val pct = percentChange(d.current, d.previous)?.roundToInt() ?: 0
                if (pct >= 15) {
                    notes += InsightNote("${d.name} jumped", "Up ${money(d.change)} ($pct%) compared with last month.", InsightTone.BAD)
                }
            }

        i.categoryDeltas.firstOrNull()?.let { top ->
            if (i.expense > 0.0 && top.current > 0.0) {
                val share = (top.current / i.expense * 100.0).roundToInt()
                notes += InsightNote("Biggest category: ${top.name}", "$share% of this month's spending.", InsightTone.NEUTRAL)
            }
        }

        val maxDay = i.weekdayExpense.withIndex().maxByOrNull { it.value }
        if (maxDay != null && maxDay.value > 0.0 && i.daysElapsed >= 7) {
            notes += InsightNote("You spend most on ${WEEKDAYS_FULL[maxDay.index]}", "${money(maxDay.value)} this month.", InsightTone.NEUTRAL)
        }

        if (i.daysElapsed > 0 && i.noSpendDays > 0) {
            notes += InsightNote(
                "${i.noSpendDays} no-spend ${if (i.noSpendDays == 1) "day" else "days"}",
                "Out of ${i.daysElapsed} ${if (i.daysElapsed == 1) "day" else "days"} so far.",
                if (i.noSpendDays * 4 >= i.daysElapsed) InsightTone.GOOD else InsightTone.NEUTRAL
            )
        }
        return notes
    }
}
