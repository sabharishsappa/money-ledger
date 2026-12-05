package com.example

import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.util.LedgerFormatters
import com.example.viewmodel.InsightTone
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.MonthlyInsightsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MonthlyInsightsTest {

    private val food = Category(id = "food", name = "Food", type = CategoryType.EXPENSE.name)
    private val rent = Category(id = "rent", name = "Rent", type = CategoryType.EXPENSE.name)
    private val salary = Category(id = "salary", name = "Salary", type = CategoryType.INCOME.name)

    private fun day(month: Int, d: Int, year: Int = 2026) = LedgerFormatters.calendarToEpochDay(year, month, d)

    private fun tx(id: String, type: TransactionType, amount: Double, epochDay: Long, cat: String? = null) =
        LedgerTransaction(id = id, type = type.name, amount = amount, epochDay = epochDay, categoryId = cat, accountId = "a1")

    private val bundle = LedgerDataBundle(
        categories = listOf(food, rent, salary),
        transactions = listOf(
            // October
            tx("o1", TransactionType.INCOME, 100_000.0, day(Calendar.OCTOBER, 1), "salary"),
            tx("o2", TransactionType.EXPENSE, 30_000.0, day(Calendar.OCTOBER, 3), "rent"),
            tx("o3", TransactionType.EXPENSE, 10_000.0, day(Calendar.OCTOBER, 10), "food"),
            // November
            tx("n1", TransactionType.INCOME, 100_000.0, day(Calendar.NOVEMBER, 1), "salary"),
            tx("n2", TransactionType.EXPENSE, 30_000.0, day(Calendar.NOVEMBER, 3), "rent"),
            tx("n3", TransactionType.EXPENSE, 15_000.0, day(Calendar.NOVEMBER, 9), "food"), // a Monday
            tx("n4", TransactionType.EXPENSE, 5_000.0, day(Calendar.NOVEMBER, 16), "food"), // a Monday
            tx("n5", TransactionType.TRANSFER, 50_000.0, day(Calendar.NOVEMBER, 20)),
            // December (outside the selected month, must be ignored)
            tx("d1", TransactionType.EXPENSE, 99_999.0, day(Calendar.DECEMBER, 2), "food")
        )
    )

    @Test
    fun `weekday index starts on Monday`() {
        // 1 Jan 1970 was a Thursday.
        assertEquals(3, MonthlyInsightsCalculator.weekdayIndex(0L))
        assertEquals(0, MonthlyInsightsCalculator.weekdayIndex(day(Calendar.NOVEMBER, 9)))
        assertEquals(6, MonthlyInsightsCalculator.weekdayIndex(day(Calendar.NOVEMBER, 15)))
    }

    @Test
    fun `totals, comparisons and savings rate for a finished month`() {
        val i = MonthlyInsightsCalculator.compute(
            bundle, 2026, Calendar.NOVEMBER, todayEpochDay = day(Calendar.DECEMBER, 5)
        )
        assertEquals(100_000.0, i.income, 0.001)
        assertEquals(50_000.0, i.expense, 0.001)
        assertEquals(40_000.0, i.previousExpense, 0.001)
        assertEquals(40_000.0, i.averageExpense, 0.001)
        assertEquals(50.0, i.savingsRate!!, 0.001)
        assertFalse(i.isCurrentMonth)
        assertEquals(30, i.daysInMonth)
        assertEquals(30, i.daysElapsed)
        assertEquals(50_000.0, i.projectedExpense, 0.001)
        assertEquals(5, i.transactionCount) // transfers count as entries
        assertEquals(27, i.noSpendDays)
        assertEquals(20_000.0, i.weekdayExpense[0], 0.001)
        assertEquals(15_000.0, i.dailyExpense[8], 0.001)
        assertEquals(10_000.0, i.previousDailyExpense[9], 0.001)
    }

    @Test
    fun `category movers and top expenses`() {
        val i = MonthlyInsightsCalculator.compute(
            bundle, 2026, Calendar.NOVEMBER, todayEpochDay = day(Calendar.DECEMBER, 5)
        )
        assertEquals(listOf("Rent", "Food"), i.categoryDeltas.map { it.name })
        val foodDelta = i.categoryDeltas.first { it.categoryId == "food" }
        assertEquals(20_000.0, foodDelta.current, 0.001)
        assertEquals(10_000.0, foodDelta.change, 0.001)
        assertEquals(listOf("n2", "n3", "n4"), i.topExpenses.map { it.transaction.id })
        assertTrue(i.notes.any { it.title == "Food jumped" && it.tone == InsightTone.BAD })
        assertTrue(i.notes.any { it.title == "Spending up" })
        assertTrue(i.notes.any { it.title == "Excellent savings" && it.tone == InsightTone.GOOD })
    }

    @Test
    fun `trend covers twelve months ending at the selected month`() {
        val i = MonthlyInsightsCalculator.compute(
            bundle, 2026, Calendar.NOVEMBER, todayEpochDay = day(Calendar.DECEMBER, 5)
        )
        assertEquals(12, i.trend.size)
        assertEquals(Calendar.NOVEMBER, i.trend.last().monthZeroBased)
        assertEquals(Calendar.DECEMBER, i.trend.first().monthZeroBased)
        assertEquals("Dec '25", i.trend.first().label)
        assertEquals(50_000.0, i.trend.last().net, 0.001)
        assertEquals(60_000.0, i.trend[i.trend.size - 2].net, 0.001)
    }

    @Test
    fun `current month projects spending at the daily pace`() {
        val i = MonthlyInsightsCalculator.compute(
            bundle, 2026, Calendar.NOVEMBER, todayEpochDay = day(Calendar.NOVEMBER, 10)
        )
        assertTrue(i.isCurrentMonth)
        assertEquals(10, i.daysElapsed)
        // Everything entered for the month (50,000) spread over the 10 days that have passed.
        assertEquals(50_000.0 / 10 * 30, i.projectedExpense, 0.001)
        assertTrue(i.notes.any { it.title.startsWith("On pace for") })
    }

    @Test
    fun `empty month has no savings rate and no notes`() {
        val i = MonthlyInsightsCalculator.compute(
            bundle, 2026, Calendar.MARCH, todayEpochDay = day(Calendar.DECEMBER, 5)
        )
        assertFalse(i.hasData)
        assertNull(i.savingsRate)
        assertTrue(i.notes.isEmpty())
        assertEquals(0.0, i.averageExpense, 0.001)
    }
}
