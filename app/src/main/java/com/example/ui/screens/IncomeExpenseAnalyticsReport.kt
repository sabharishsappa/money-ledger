package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerSurfaceHighlight
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.LedgerFormatters
import com.example.viewmodel.LedgerDataBundle
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

private enum class AnalyticsMonthSpan(val label: String) {
    ACTIVE_SPAN("Active Months"),
    LAST_6_MONTHS("Last 6 Months"),
    LAST_12_MONTHS("Last 12 Months"),
    THIS_YEAR("This Year")
}

@Immutable
private data class MonthlyAnalyticsBucket(
    val key: String,
    val year: Int,
    val monthZeroBased: Int,
    val shortLabel: String,
    val fullLabel: String,
    val totalAmount: Double,
    val txCount: Int
)

@Immutable
private data class AnalyticsLedgerRow(
    val key: String,
    val name: String,
    val monthlyTotals: Map<String, Double>,
    val totalAmount: Double
)

@Immutable
private data class AnalyticsCategoryRow(
    val categoryId: String,
    val name: String,
    val colorHex: String,
    val monthlyTotals: Map<String, Double>,
    val totalAmount: Double,
    val txCount: Int,
    val subcategories: List<AnalyticsLedgerRow>,
    val mainGroup: String = com.example.data.Category.DEFAULT_MAIN_GROUP
)

private val SHORT_MONTH_NAMES = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)

private fun monthIndexKey(year: Int, monthZeroBased: Int): String = "$year-$monthZeroBased"

private fun shortMonthLabel(year: Int, monthZeroBased: Int): String {
    val shortYr = (year % 100).toString().padStart(2, '0')
    return "${SHORT_MONTH_NAMES[monthZeroBased.coerceIn(0, 11)]} '$shortYr"
}

private fun fullMonthLabel(year: Int, monthZeroBased: Int): String {
    return "${SHORT_MONTH_NAMES[monthZeroBased.coerceIn(0, 11)]} $year"
}

@Composable
fun IncomeExpenseAnalyticsContent(
    bundle: LedgerDataBundle,
    isExpense: Boolean,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val targetType = if (isExpense) TransactionType.EXPENSE else TransactionType.INCOME
    val accentColor = if (isExpense) LedgerCoral else LedgerBlue
    val reportTitle = if (isExpense) "Expense Analytics" else "Income Analytics"
    val metricNoun = if (isExpense) "Expenses" else "Income"
    val symbol = bundle.settings.mainCurrencySymbol

    var monthSpan by remember(isExpense) { mutableStateOf(AnalyticsMonthSpan.ACTIVE_SPAN) }
    var showSpanDropdown by remember { mutableStateOf(false) }
    var selectedTagKeys by remember(isExpense) { mutableStateOf(setOf<String>()) }
    var showTagFilterDialog by remember { mutableStateOf(false) }
    var latestFirstCols by remember(isExpense) { mutableStateOf(false) }
    var selectedMonthKey by remember(isExpense) { mutableStateOf<String?>(null) }
    var expandedCategoryIds by remember(isExpense) { mutableStateOf(setOf<String>()) }

    val availableTags = bundle.allTaggings

    // All transactions of this type (Income or Expense)
    val typeTransactions = remember(bundle.transactions, targetType) {
        bundle.transactions.filter { it.txType() == targetType }
    }

    // Tag counts within this report's transaction type
    val tagEntryCounts = remember(typeTransactions) {
        val counts = mutableMapOf<String, Int>()
        typeTransactions.forEach { tx ->
            val tags = tx.allEffectivePrimaryTaggings()
            if (tags.isEmpty()) {
                counts[UNTAGGED_KEY] = (counts[UNTAGGED_KEY] ?: 0) + 1
            } else {
                tags.map { it.lowercase() }.distinct().forEach { k ->
                    counts[k] = (counts[k] ?: 0) + 1
                }
            }
        }
        counts
    }
    val hasUntagged = (tagEntryCounts[UNTAGGED_KEY] ?: 0) > 0

    // Tag-filtered transactions
    val tagFilteredTransactions = remember(typeTransactions, selectedTagKeys) {
        if (selectedTagKeys.isEmpty()) {
            typeTransactions
        } else {
            typeTransactions.filter { tx ->
                val tags = tx.allEffectivePrimaryTaggings()
                if (tags.isEmpty()) {
                    UNTAGGED_KEY in selectedTagKeys
                } else {
                    tags.any { it.lowercase() in selectedTagKeys }
                }
            }
        }
    }

    // Build contiguous month column buckets based on chosen span & order
    val monthlyBuckets = remember(tagFilteredTransactions, monthSpan, latestFirstCols) {
        val (todayYear, todayMonth) = LedgerFormatters.todayYearMonth()
        val todayMIdx = todayYear * 12 + todayMonth

        val txMonthIndices = tagFilteredTransactions.map { tx ->
            val y = LedgerFormatters.epochDayYear(tx.epochDay)
            val m = LedgerFormatters.epochDayMonth(tx.epochDay)
            y * 12 + m
        }

        val (startMIdx, endMIdx) = when (monthSpan) {
            AnalyticsMonthSpan.ACTIVE_SPAN -> {
                if (txMonthIndices.isEmpty()) {
                    todayMIdx to todayMIdx
                } else {
                    val minIdx = txMonthIndices.min()
                    val maxIdx = txMonthIndices.max()
                    minIdx.coerceAtLeast(maxIdx - 36) to maxIdx
                }
            }
            AnalyticsMonthSpan.LAST_6_MONTHS -> (todayMIdx - 5) to todayMIdx
            AnalyticsMonthSpan.LAST_12_MONTHS -> (todayMIdx - 11) to todayMIdx
            AnalyticsMonthSpan.THIS_YEAR -> {
                val janIdx = todayYear * 12
                val decIdx = todayYear * 12 + 11
                janIdx to decIdx
            }
        }

        val groupedByKey = HashMap<String, MutableList<LedgerTransaction>>()
        tagFilteredTransactions.forEach { tx ->
            val y = LedgerFormatters.epochDayYear(tx.epochDay)
            val m = LedgerFormatters.epochDayMonth(tx.epochDay)
            val mIdx = y * 12 + m
            if (mIdx in startMIdx..endMIdx) {
                groupedByKey.getOrPut(monthIndexKey(y, m)) { mutableListOf() }.add(tx)
            }
        }

        val indices = if (latestFirstCols) {
            (endMIdx downTo startMIdx).toList()
        } else {
            (startMIdx..endMIdx).toList()
        }

        indices.map { mIdx ->
            val y = mIdx / 12
            val m = mIdx % 12
            val key = monthIndexKey(y, m)
            val list = groupedByKey[key].orEmpty()
            MonthlyAnalyticsBucket(
                key = key,
                year = y,
                monthZeroBased = m,
                shortLabel = shortMonthLabel(y, m),
                fullLabel = fullMonthLabel(y, m),
                totalAmount = list.sumOf { it.amount },
                txCount = list.size
            )
        }
    }

    val activeMonthKeySet = remember(monthlyBuckets) {
        monthlyBuckets.map { it.key }.toSet()
    }

    // Keep selectedMonthKey valid and default to peak/latest non-zero month
    LaunchedEffect(monthlyBuckets, latestFirstCols) {
        if (monthlyBuckets.isEmpty()) {
            selectedMonthKey = null
        } else if (selectedMonthKey == null || selectedMonthKey !in activeMonthKeySet) {
            val latestNonZero = if (latestFirstCols) {
                monthlyBuckets.firstOrNull { it.totalAmount > 0.0 } ?: monthlyBuckets.first()
            } else {
                monthlyBuckets.lastOrNull { it.totalAmount > 0.0 } ?: monthlyBuckets.last()
            }
            selectedMonthKey = latestNonZero.key
        }
    }

    val spanTransactions = remember(tagFilteredTransactions, activeMonthKeySet) {
        tagFilteredTransactions.filter { tx ->
            val key = monthIndexKey(
                LedgerFormatters.epochDayYear(tx.epochDay),
                LedgerFormatters.epochDayMonth(tx.epochDay)
            )
            key in activeMonthKeySet
        }
    }

    // Build Category x Monthly Columns Matrix
    val categoryRows = remember(spanTransactions, bundle.categories) {
        spanTransactions
            .groupBy { it.categoryId ?: "uncategorized" }
            .entries
            .map { (catId, catTxs) ->
                val catObj = bundle.categoryById(catId)
                val catName = catObj?.name ?: "Uncategorized"
                val colorHex = catObj?.colorHex ?: if (isExpense) "#F06458" else "#4C8BF5"

                val catMonthMap = HashMap<String, Double>()
                val subMonthMap = HashMap<String, HashMap<String, Double>>()
                val subTotals = HashMap<String, Double>()
                var catTotal = 0.0

                catTxs.forEach { tx ->
                    val y = LedgerFormatters.epochDayYear(tx.epochDay)
                    val m = LedgerFormatters.epochDayMonth(tx.epochDay)
                    val mKey = monthIndexKey(y, m)
                    catTotal += tx.amount
                    catMonthMap[mKey] = (catMonthMap[mKey] ?: 0.0) + tx.amount

                    val sub = tx.subcategory?.trim()?.takeIf { it.isNotEmpty() }
                    if (sub != null) {
                        subTotals[sub] = (subTotals[sub] ?: 0.0) + tx.amount
                        val perMonth = subMonthMap.getOrPut(sub) { HashMap() }
                        perMonth[mKey] = (perMonth[mKey] ?: 0.0) + tx.amount
                    }
                }

                val subRows = subTotals.entries
                    .sortedByDescending { it.value }
                    .map { (subName, subTotal) ->
                        AnalyticsLedgerRow(
                            key = "${catId}_$subName",
                            name = subName,
                            monthlyTotals = subMonthMap[subName].orEmpty(),
                            totalAmount = subTotal
                        )
                    }

                AnalyticsCategoryRow(
                    categoryId = catId,
                    name = catName,
                    colorHex = colorHex,
                    monthlyTotals = catMonthMap,
                    totalAmount = catTotal,
                    txCount = catTxs.size,
                    subcategories = subRows,
                    mainGroup = catObj?.mainGroupName() ?: com.example.data.Category.DEFAULT_MAIN_GROUP
                )
            }
            .sortedByDescending { it.totalAmount }
    }

    val grandTotal = remember(monthlyBuckets) { monthlyBuckets.sumOf { it.totalAmount } }
    val monthCount = monthlyBuckets.size.coerceAtLeast(1)
    val monthlyAvg = grandTotal / monthCount
    val peakBucket = remember(monthlyBuckets) {
        monthlyBuckets.maxByOrNull { it.totalAmount }
    }
    val selectedBucket = remember(monthlyBuckets, selectedMonthKey) {
        monthlyBuckets.firstOrNull { it.key == selectedMonthKey } ?: monthlyBuckets.lastOrNull()
    }

    val selectedMonthTxs = remember(spanTransactions, selectedBucket) {
        val target = selectedBucket ?: return@remember emptyList()
        spanTransactions
            .filter { tx ->
                LedgerFormatters.epochDayYear(tx.epochDay) == target.year &&
                    LedgerFormatters.epochDayMonth(tx.epochDay) == target.monthZeroBased
            }
            .sortedWith(
                compareByDescending<LedgerTransaction> { it.epochDay }
                    .thenByDescending { it.timestampMillis }
            )
    }

    val tagChipLabel = remember(selectedTagKeys, availableTags) {
        when {
            selectedTagKeys.isEmpty() -> "Tag: All"
            selectedTagKeys.size == 1 -> {
                val single = selectedTagKeys.first()
                val label = if (single == UNTAGGED_KEY) {
                    "Untagged"
                } else {
                    availableTags.firstOrNull { it.equals(single, ignoreCase = true) } ?: single
                }
                "Tag: $label"
            }
            else -> "Tags (${selectedTagKeys.size})"
        }
    }

    val hasActiveFilter = monthSpan != AnalyticsMonthSpan.ACTIVE_SPAN || selectedTagKeys.isNotEmpty()
    val tagPrefix = if (isExpense) "expense_analytics" else "income_analytics"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Filter Toolbar: Month Range + Tag Filter + Column Order + Reset
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .background(LedgerSurface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                ReportFilterPill(
                    icon = Icons.Filled.DateRange,
                    label = monthSpan.label,
                    active = monthSpan != AnalyticsMonthSpan.ACTIVE_SPAN,
                    accentColor = accentColor,
                    showDropdownChevron = true,
                    onClick = { showSpanDropdown = true },
                    modifier = Modifier.testTag("${tagPrefix}_span_chip")
                )
                DropdownMenu(
                    expanded = showSpanDropdown,
                    onDismissRequest = { showSpanDropdown = false },
                    containerColor = LedgerSurfaceElevated
                ) {
                    AnalyticsMonthSpan.entries.forEach { span ->
                        val active = monthSpan == span
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = span.label,
                                    color = if (active) accentColor else LedgerTextPrimary,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (active) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                monthSpan = span
                                showSpanDropdown = false
                            },
                            modifier = Modifier.testTag("${tagPrefix}_span_${span.name.lowercase()}")
                        )
                    }
                }
            }

            ReportFilterPill(
                icon = Icons.Filled.Label,
                label = tagChipLabel,
                active = selectedTagKeys.isNotEmpty(),
                accentColor = LedgerAmber,
                showDropdownChevron = true,
                onClick = { showTagFilterDialog = true },
                modifier = Modifier.testTag("${tagPrefix}_tag_chip")
            )

            ReportFilterPill(
                icon = Icons.Filled.SwapVert,
                label = if (latestFirstCols) "Newest Left" else "Chronological",
                active = latestFirstCols,
                accentColor = accentColor,
                showDropdownChevron = false,
                onClick = { latestFirstCols = !latestFirstCols },
                modifier = Modifier.testTag("${tagPrefix}_order_toggle")
            )

            if (hasActiveFilter) {
                Surface(
                    onClick = {
                        monthSpan = AnalyticsMonthSpan.ACTIVE_SPAN
                        selectedTagKeys = emptySet()
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder),
                    modifier = Modifier
                        .heightIn(min = 38.dp)
                        .testTag("${tagPrefix}_reset_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Reset filters",
                            tint = LedgerTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium,
                            color = LedgerTextSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = LedgerDivider)

        if (spanTransactions.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.BarChart,
                        contentDescription = null,
                        tint = accentColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(52.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (selectedTagKeys.isNotEmpty() || monthSpan != AnalyticsMonthSpan.ACTIVE_SPAN) {
                            "No ${metricNoun.lowercase()} entries match these filters"
                        } else {
                            "No ${metricNoun.lowercase()} recorded yet"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = LedgerTextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (selectedTagKeys.isNotEmpty() || monthSpan != AnalyticsMonthSpan.ACTIVE_SPAN) {
                            "Try expanding the month span or clearing the tag filter."
                        } else {
                            "Add ${metricNoun.lowercase()} transactions in Trans. to compare monthly columns by category."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = LedgerTextSecondary,
                        textAlign = TextAlign.Center
                    )
                    if (hasActiveFilter) {
                        Spacer(modifier = Modifier.height(14.dp))
                        OutlinedButton(
                            onClick = {
                                monthSpan = AnalyticsMonthSpan.ACTIVE_SPAN
                                selectedTagKeys = emptySet()
                            },
                            border = BorderStroke(1.dp, accentColor)
                        ) {
                            Text("Reset Filters", color = accentColor)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Hero Summary Card
                item(key = "${tagPrefix}_hero", contentType = "analytics_hero") {
                    AnalyticsHeroCard(
                        title = "Total $metricNoun",
                        grandTotal = grandTotal,
                        monthlyAvg = monthlyAvg,
                        peakBucket = peakBucket,
                        monthCount = monthlyBuckets.size,
                        entryCount = spanTransactions.size,
                        accentColor = accentColor,
                        isExpense = isExpense,
                        symbol = symbol,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                    )
                }

                // 2. Interactive Monthly Column Chart Card
                item(key = "${tagPrefix}_chart", contentType = "analytics_chart") {
                    MonthlyColumnsChartCard(
                        title = "Monthly $metricNoun Columns",
                        buckets = monthlyBuckets,
                        selectedMonthKey = selectedBucket?.key,
                        grandTotal = grandTotal,
                        accentColor = accentColor,
                        symbol = symbol,
                        latestFirstCols = latestFirstCols,
                        onSelectMonth = { key -> selectedMonthKey = key },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                    )
                }

                // 3. Category x Monthly Columns Breakdown Matrix Table
                item(key = "${tagPrefix}_matrix", contentType = "analytics_matrix") {
                    CategoryMonthlyMatrixCard(
                        metricNoun = metricNoun,
                        buckets = monthlyBuckets,
                        categoryRows = categoryRows,
                        grandTotal = grandTotal,
                        monthlyAvg = monthlyAvg,
                        selectedMonthKey = selectedBucket?.key,
                        expandedCategoryIds = expandedCategoryIds,
                        accentColor = accentColor,
                        symbol = symbol,
                        onSelectMonth = { key -> selectedMonthKey = key },
                        onToggleCategory = { catId ->
                            expandedCategoryIds = if (catId in expandedCategoryIds) {
                                expandedCategoryIds - catId
                            } else {
                                expandedCategoryIds + catId
                            }
                        },
                        onSetAllExpanded = { expand ->
                            expandedCategoryIds = if (expand) {
                                categoryRows.filter { it.subcategories.isNotEmpty() }.map { it.categoryId }.toSet()
                            } else emptySet()
                        },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                    )
                }

                // 4. Entries for the Selected Month Column (virtualized via LazyColumn)
                if (selectedBucket != null) {
                    item(key = "${tagPrefix}_selected_entries_hdr", contentType = "analytics_entries_hdr") {
                        SelectedMonthTransactionsHeaderCard(
                            bucket = selectedBucket,
                            entryCount = selectedMonthTxs.size,
                            accentColor = accentColor,
                            symbol = symbol,
                            modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                        )
                    }
                    if (selectedMonthTxs.isEmpty()) {
                        item(key = "${tagPrefix}_selected_entries_empty", contentType = "analytics_entries_empty") {
                            Surface(
                                shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                                color = LedgerSurface,
                                border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                            ) {
                                Text(
                                    text = "No entries recorded in ${selectedBucket.fullLabel}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LedgerTextMuted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = selectedMonthTxs,
                            key = { _, tx -> "${tagPrefix}_entry_${tx.id}" },
                            contentType = { _, _ -> "analytics_entry_row" }
                        ) { idx, tx ->
                            val isLast = idx == selectedMonthTxs.lastIndex
                            val rowShape = if (isLast) {
                                RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                            } else {
                                RoundedCornerShape(0.dp)
                            }
                            Surface(
                                shape = rowShape,
                                color = LedgerSurface,
                                border = BorderStroke(0.5.dp, LedgerDivider.copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                            ) {
                                SelectedMonthTransactionItemRow(
                                    tx = tx,
                                    bundle = bundle,
                                    accentColor = accentColor,
                                    symbol = symbol,
                                    onClick = { onEditTransaction(tx) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTagFilterDialog) {
        TagMultiSelectFilterDialog(
            availableTags = availableTags,
            hasUntaggedEntries = hasUntagged,
            entryCountsByKey = tagEntryCounts,
            initialSelectedKeys = selectedTagKeys,
            onDismiss = { showTagFilterDialog = false },
            onApply = { chosen ->
                selectedTagKeys = chosen
                showTagFilterDialog = false
            }
        )
    }
}

@Composable
private fun AnalyticsHeroCard(
    title: String,
    grandTotal: Double,
    monthlyAvg: Double,
    peakBucket: MonthlyAnalyticsBucket?,
    monthCount: Int,
    entryCount: Int,
    accentColor: Color,
    isExpense: Boolean,
    symbol: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isExpense) {
                            Icons.AutoMirrored.Filled.TrendingDown
                        } else {
                            Icons.AutoMirrored.Filled.TrendingUp
                        },
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = LedgerTextSecondary
                    )
                }
                Text(
                    text = "$monthCount ${if (monthCount == 1) "mo" else "mos"} • $entryCount ${if (entryCount == 1) "entry" else "entries"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = LedgerFormatters.formatLakhs(grandTotal, symbol),
                style = TabularAmountStyle.copy(fontSize = 25.sp, fontWeight = FontWeight.SemiBold),
                color = accentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = LedgerDivider)
            Spacer(modifier = Modifier.height(9.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Monthly Average",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = LedgerFormatters.formatLakhs(monthlyAvg, symbol),
                        style = TabularAmountStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (peakBucket != null) "Peak • ${peakBucket.fullLabel}" else "Peak Month",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (peakBucket != null) {
                            LedgerFormatters.formatLakhs(peakBucket.totalAmount, symbol)
                        } else "—",
                        style = TabularAmountStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        color = LedgerAmber,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyColumnsChartCard(
    title: String,
    buckets: List<MonthlyAnalyticsBucket>,
    selectedMonthKey: String?,
    grandTotal: Double,
    accentColor: Color,
    symbol: String,
    latestFirstCols: Boolean,
    onSelectMonth: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val niceMax = remember(buckets) {
        val rawMax = buckets.maxOfOrNull { it.totalAmount } ?: 0.0
        niceAnalyticsCeiling(rawMax)
    }

    val animProgress = remember { Animatable(0f) }
    val animKey = "${buckets.size}_${buckets.firstOrNull()?.key}_${buckets.lastOrNull()?.key}_$grandTotal"
    LaunchedEffect(animKey) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, animationSpec = LedgerMotion.chartTween(260))
    }

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
    val selectedBucket = buckets.firstOrNull { it.key == selectedMonthKey }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            val chartHeight = (maxWidth * 0.45f).coerceIn(156.dp, 204.dp)
            val yAxisWidth = if (maxWidth < 360.dp) 48.dp else 54.dp
            val scrollState = rememberScrollState()
            var lastAutoScrolled by remember { mutableStateOf("") }

            LaunchedEffect(animKey, latestFirstCols, scrollState.maxValue) {
                val scKey = "${animKey}_$latestFirstCols"
                if (lastAutoScrolled != scKey && scrollState.maxValue < Int.MAX_VALUE) {
                    scrollState.scrollTo(if (latestFirstCols) 0 else scrollState.maxValue)
                    lastAutoScrolled = scKey
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    if (selectedBucket != null) {
                        val sharePct = if (grandTotal > 0.0) {
                            ((selectedBucket.totalAmount / grandTotal) * 100.0).roundToLong()
                        } else 0L
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accentColor.copy(alpha = 0.14f),
                            border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "${selectedBucket.shortLabel}: ${LedgerFormatters.formatLakhs(selectedBucket.totalAmount, symbol)} ($sharePct%)",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                fontWeight = FontWeight.Medium,
                                color = accentColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Tap a monthly column to inspect its category & entry breakdown",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight + 26.dp)
                ) {
                    // Left Y-Axis
                    Box(
                        modifier = Modifier
                            .width(yAxisWidth)
                            .height(chartHeight)
                            .padding(end = 6.dp)
                    ) {
                        Text(
                            text = LedgerFormatters.formatAxisLakhs(niceMax, symbol),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextMuted,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.TopEnd)
                        )
                        Text(
                            text = LedgerFormatters.formatAxisLakhs(niceMax / 2.0, symbol),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextMuted,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                        Text(
                            text = "${symbol}0",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextSecondary,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }

                    // Monthly Bars + X-Axis
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val slotWidthDp = maxOf(56.dp, maxWidth / buckets.size.coerceAtLeast(1))
                        val totalChartWidth = slotWidthDp * buckets.size.coerceAtLeast(1)

                        val dividerCol = LedgerDivider
                        val highlightCol = LedgerSurfaceHighlight
                        val borderCol = LedgerBorder

                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .horizontalScroll(scrollState)
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .width(totalChartWidth)
                                    .height(chartHeight)
                                    .pointerInput(buckets) {
                                        detectTapGestures { offset ->
                                            if (buckets.isNotEmpty()) {
                                                val slotPx = size.width / buckets.size
                                                val idx = (offset.x / slotPx).toInt().coerceIn(0, buckets.lastIndex)
                                                onSelectMonth(buckets[idx].key)
                                            }
                                        }
                                    }
                            ) {
                                if (buckets.isEmpty()) return@Canvas
                                val progress = animProgress.value
                                val topPad = 10.dp.toPx()
                                val bottomPad = 4.dp.toPx()
                                val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                                val baseY = topPad + plotHeight
                                val slotPx = size.width / buckets.size
                                val barWidth = (slotPx * 0.46f).coerceIn(14.dp.toPx(), 34.dp.toPx())
                                val cornerPx = 6.dp.toPx()

                                // Gridlines
                                drawLine(
                                    color = dividerCol.copy(alpha = 0.6f),
                                    start = Offset(0f, topPad),
                                    end = Offset(size.width, topPad),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect
                                )
                                drawLine(
                                    color = dividerCol.copy(alpha = 0.45f),
                                    start = Offset(0f, topPad + plotHeight * 0.5f),
                                    end = Offset(size.width, topPad + plotHeight * 0.5f),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect
                                )

                                // Selected Column Highlight + Monthly Columns
                                buckets.forEachIndexed { idx, bucket ->
                                    val isSel = bucket.key == selectedMonthKey
                                    val slotLeft = idx * slotPx
                                    if (isSel) {
                                        drawRoundRect(
                                            color = highlightCol.copy(alpha = 0.55f),
                                            topLeft = Offset(slotLeft + 2.dp.toPx(), 0f),
                                            size = Size(slotPx - 4.dp.toPx(), size.height),
                                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                        )
                                    }

                                    val ratio = (bucket.totalAmount / niceMax).toFloat().coerceIn(0f, 1f)
                                    val barHeight = ratio * plotHeight * progress
                                    if (barHeight > 0.5f) {
                                        val centerX = slotLeft + slotPx / 2f
                                        drawRoundRect(
                                            color = if (isSel) accentColor else accentColor.copy(alpha = 0.72f),
                                            topLeft = Offset(centerX - barWidth / 2f, baseY - barHeight),
                                            size = Size(barWidth, barHeight),
                                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                                        )
                                    }
                                }

                                // Baseline
                                drawLine(
                                    color = borderCol,
                                    start = Offset(0f, baseY),
                                    end = Offset(size.width, baseY),
                                    strokeWidth = 1.4.dp.toPx()
                                )
                            }

                            // Month Labels Row
                            Row(modifier = Modifier.width(totalChartWidth).height(26.dp)) {
                                buckets.forEach { bucket ->
                                    val isSel = bucket.key == selectedMonthKey
                                    Box(
                                        modifier = Modifier
                                            .width(slotWidthDp)
                                            .fillMaxHeight()
                                            .clickable { onSelectMonth(bucket.key) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = bucket.shortLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                                fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal
                                            ),
                                            color = if (isSel) accentColor else LedgerTextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryMonthlyMatrixCard(
    metricNoun: String,
    buckets: List<MonthlyAnalyticsBucket>,
    categoryRows: List<AnalyticsCategoryRow>,
    grandTotal: Double,
    monthlyAvg: Double,
    selectedMonthKey: String?,
    expandedCategoryIds: Set<String>,
    accentColor: Color,
    symbol: String,
    onSelectMonth: (String) -> Unit,
    onToggleCategory: (String) -> Unit,
    onSetAllExpanded: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sharedHScroll = rememberScrollState()
    // Main group (Total) -> Sub group (category) -> Ledger (subcategory); every level collapsible.
    var mainCollapsed by remember { mutableStateOf(false) }
    var collapsedMainGroups by remember { mutableStateOf(setOf<String>()) }
    // Level 2: Main Group rows between the total and the categories (sub groups).
    val mainGroupRows = remember(categoryRows) {
        categoryRows.groupBy { it.mainGroup }
            .map { (mg, rows) ->
                val months = HashMap<String, Double>()
                rows.forEach { r -> r.monthlyTotals.forEach { (k, v) -> months[k] = (months[k] ?: 0.0) + v } }
                Triple(mg, rows, months as Map<String, Double>)
            }
            .sortedByDescending { (_, rows, _) -> rows.sumOf { it.totalAmount } }
    }
    val expandableIds = remember(categoryRows) {
        categoryRows.filter { it.subcategories.isNotEmpty() }.map { it.categoryId }.toSet()
    }
    val allExpanded = !mainCollapsed && expandableIds.isNotEmpty() && expandedCategoryIds.containsAll(expandableIds)
    val totalMonthValues = remember(buckets) {
        buckets.associate { it.key to it.totalAmount }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val labelColWidth = (maxWidth * 0.34f).coerceIn(112.dp, 168.dp)
            val monthColWidth = 84.dp
            val totalColWidth = 92.dp

            Column(modifier = Modifier.fillMaxWidth()) {
                // Card Title Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LedgerSurface)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Main Group → Sub Group → Ledger",
                            style = MaterialTheme.typography.titleSmall,
                            color = LedgerTextPrimary
                        )
                        Text(
                            text = "Swipe columns ↔",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                    }
                    if (expandableIds.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                mainCollapsed = false
                                collapsedMainGroups = emptySet()
                                onSetAllExpanded(!allExpanded)
                            },
                            modifier = Modifier.testTag("analytics_expand_all")
                        ) {
                            Text(
                                text = if (allExpanded) "Collapse all" else "Expand all",
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerTextSecondary
                            )
                        }
                    }
                }

                HorizontalDivider(color = LedgerDivider.copy(alpha = 0.7f))

                // Sticky Table Header Row
                MatrixHeaderRow(
                    labelColWidth = labelColWidth,
                    monthColWidth = monthColWidth,
                    totalColWidth = totalColWidth,
                    buckets = buckets,
                    selectedMonthKey = selectedMonthKey,
                    accentColor = accentColor,
                    scrollState = sharedHScroll,
                    onSelectMonth = onSelectMonth
                )

                HorizontalDivider(color = LedgerDivider.copy(alpha = 0.7f))

                // Grand Total Summary Row across all Monthly Columns
                MatrixDataRow(
                    label = "Total $metricNoun",
                    subtitle = "${mainGroupRows.size} main groups • ${categoryRows.size} sub groups",
                    dotColor = accentColor,
                    hasSubcategories = categoryRows.isNotEmpty(),
                    isExpanded = !mainCollapsed,
                    isHeaderRow = true,
                    isSubRow = false,
                    labelColWidth = labelColWidth,
                    monthColWidth = monthColWidth,
                    totalColWidth = totalColWidth,
                    buckets = buckets,
                    monthValues = totalMonthValues,
                    avgValue = monthlyAvg,
                    rowTotal = grandTotal,
                    selectedMonthKey = selectedMonthKey,
                    accentColor = accentColor,
                    symbol = symbol,
                    scrollState = sharedHScroll,
                    onLabelClick = if (categoryRows.isNotEmpty()) {
                        { mainCollapsed = !mainCollapsed }
                    } else null
                )

                HorizontalDivider(color = LedgerBorder.copy(alpha = 0.75f), thickness = 1.dp)

                // Category Rows & Optional Expanded Subcategory Rows
                if (!mainCollapsed) mainGroupRows.forEach { (mgName, mgRows, mgMonths) ->
                    val mgCollapsed = mgName in collapsedMainGroups
                    val mgTotal = mgRows.sumOf { it.totalAmount }
                    MatrixDataRow(
                        label = mgName,
                        subtitle = "${mgRows.size} sub ${if (mgRows.size == 1) "group" else "groups"}",
                        dotColor = accentColor.copy(alpha = 0.8f),
                        hasSubcategories = true,
                        isExpanded = !mgCollapsed,
                        isHeaderRow = true,
                        isSubRow = false,
                        labelColWidth = labelColWidth,
                        monthColWidth = monthColWidth,
                        totalColWidth = totalColWidth,
                        buckets = buckets,
                        monthValues = mgMonths,
                        avgValue = mgTotal / buckets.size.coerceAtLeast(1),
                        rowTotal = mgTotal,
                        selectedMonthKey = selectedMonthKey,
                        accentColor = accentColor,
                        symbol = symbol,
                        scrollState = sharedHScroll,
                        onLabelClick = {
                            collapsedMainGroups = if (mgCollapsed) collapsedMainGroups - mgName else collapsedMainGroups + mgName
                        }
                    )
                    HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                if (!mgCollapsed) mgRows.forEachIndexed { idx, cat ->
                    val hasSubs = cat.subcategories.isNotEmpty()
                    val isExpanded = cat.categoryId in expandedCategoryIds
                    val catColor = LedgerFormatters.parseColorHex(cat.colorHex, accentColor)
                    val catAvg = cat.totalAmount / buckets.size.coerceAtLeast(1)

                    MatrixDataRow(
                        label = cat.name,
                        subtitle = if (hasSubs) "${cat.subcategories.size} ledgers" else "${cat.txCount} ${if (cat.txCount == 1) "entry" else "entries"}",
                        dotColor = catColor,
                        hasSubcategories = hasSubs,
                        isExpanded = isExpanded,
                        isHeaderRow = false,
                        isSubRow = false,
                        labelColWidth = labelColWidth,
                        monthColWidth = monthColWidth,
                        totalColWidth = totalColWidth,
                        buckets = buckets,
                        monthValues = cat.monthlyTotals,
                        avgValue = catAvg,
                        rowTotal = cat.totalAmount,
                        selectedMonthKey = selectedMonthKey,
                        accentColor = accentColor,
                        symbol = symbol,
                        scrollState = sharedHScroll,
                        onLabelClick = if (hasSubs) {
                            { onToggleCategory(cat.categoryId) }
                        } else null
                    )

                    AnimatedVisibility(
                        visible = isExpanded && hasSubs,
                        enter = LedgerMotion.expandEnter(),
                        exit = LedgerMotion.shrinkExit()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            cat.subcategories.forEach { sub ->
                                HorizontalDivider(color = LedgerDivider.copy(alpha = 0.5f), thickness = 0.5.dp)
                                val subAvg = sub.totalAmount / buckets.size.coerceAtLeast(1)
                                MatrixDataRow(
                                    label = sub.name,
                                    subtitle = null,
                                    dotColor = catColor.copy(alpha = 0.65f),
                                    hasSubcategories = false,
                                    isExpanded = false,
                                    isHeaderRow = false,
                                    isSubRow = true,
                                    labelColWidth = labelColWidth,
                                    monthColWidth = monthColWidth,
                                    totalColWidth = totalColWidth,
                                    buckets = buckets,
                                    monthValues = sub.monthlyTotals,
                                    avgValue = subAvg,
                                    rowTotal = sub.totalAmount,
                                    selectedMonthKey = selectedMonthKey,
                                    accentColor = accentColor,
                                    symbol = symbol,
                                    scrollState = sharedHScroll,
                                    onLabelClick = null
                                )
                            }
                        }
                    }

                    if (idx < mgRows.lastIndex) {
                        HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                    }
                }
                    HorizontalDivider(color = LedgerBorder.copy(alpha = 0.6f), thickness = 1.dp)
                }
            }
        }
    }
}

@Composable
private fun MatrixHeaderRow(
    labelColWidth: Dp,
    monthColWidth: Dp,
    totalColWidth: Dp,
    buckets: List<MonthlyAnalyticsBucket>,
    selectedMonthKey: String?,
    accentColor: Color,
    scrollState: ScrollState,
    onSelectMonth: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LedgerSurfaceElevated),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(labelColWidth)
                .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Text(
                text = "Category",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = LedgerTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(26.dp)
                .background(LedgerDivider)
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically
        ) {
            buckets.forEach { bucket ->
                val isSel = bucket.key == selectedMonthKey
                Box(
                    modifier = Modifier
                        .width(monthColWidth)
                        .background(if (isSel) accentColor.copy(alpha = 0.14f) else Color.Transparent)
                        .clickable { onSelectMonth(bucket.key) }
                        .padding(horizontal = 6.dp, vertical = 9.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = bucket.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal,
                        color = if (isSel) accentColor else LedgerTextSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Box(
                modifier = Modifier
                    .width(monthColWidth)
                    .padding(horizontal = 6.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = "Avg/Mo",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Normal,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Box(
                modifier = Modifier
                    .width(totalColWidth)
                    .background(LedgerSurfaceHighlight.copy(alpha = 0.45f))
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = "Total",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = accentColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun MatrixDataRow(
    label: String,
    subtitle: String?,
    dotColor: Color,
    hasSubcategories: Boolean,
    isExpanded: Boolean,
    isHeaderRow: Boolean,
    isSubRow: Boolean,
    labelColWidth: Dp,
    monthColWidth: Dp,
    totalColWidth: Dp,
    buckets: List<MonthlyAnalyticsBucket>,
    monthValues: Map<String, Double>,
    avgValue: Double,
    rowTotal: Double,
    selectedMonthKey: String?,
    accentColor: Color,
    symbol: String,
    scrollState: ScrollState,
    onLabelClick: (() -> Unit)?
) {
    val rowBg = when {
        isHeaderRow -> LedgerSurfaceHighlight.copy(alpha = 0.48f)
        isSubRow -> LedgerBackground.copy(alpha = 0.5f)
        else -> LedgerSurface
    }
    val vPad = if (isSubRow) 7.dp else 9.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .width(labelColWidth)
                .then(
                    if (onLabelClick != null) Modifier.clickable(onClick = onLabelClick)
                    else Modifier
                )
                .padding(
                    start = if (isSubRow) 20.dp else 10.dp,
                    end = 6.dp,
                    top = vPad,
                    bottom = vPad
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (isSubRow) 6.dp else 8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = when {
                            isHeaderRow -> FontWeight.SemiBold
                            isSubRow -> FontWeight.Normal
                            else -> FontWeight.Medium
                        },
                        fontSize = if (isSubRow) 11.5.sp else 12.5.sp
                    ),
                    color = if (isSubRow) LedgerTextSecondary else LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (hasSubcategories) {
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "Collapse $label" else "Expand $label",
                    tint = LedgerTextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(if (isSubRow) 22.dp else 28.dp)
                .background(LedgerDivider.copy(alpha = 0.7f))
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically
        ) {
            buckets.forEach { bucket ->
                val amount = monthValues[bucket.key] ?: 0.0
                val isSel = bucket.key == selectedMonthKey
                val isZero = amount < 0.5
                val cellBg = if (isSel) accentColor.copy(alpha = 0.09f) else Color.Transparent

                Box(
                    modifier = Modifier
                        .width(monthColWidth)
                        .background(cellBg)
                        .padding(horizontal = 6.dp, vertical = vPad),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = if (isZero && !isHeaderRow) "—" else LedgerFormatters.formatLakhs(amount, symbol, includeSymbol = false),
                        style = TabularAmountStyle.copy(
                            fontSize = if (isSubRow) 11.sp else 11.5.sp,
                            fontWeight = when {
                                isHeaderRow -> FontWeight.Medium
                                isSel && !isZero -> FontWeight.Medium
                                else -> FontWeight.Normal
                            }
                        ),
                        color = when {
                            isZero && !isHeaderRow -> LedgerTextMuted
                            isHeaderRow -> accentColor
                            isSubRow -> LedgerTextSecondary
                            else -> LedgerTextPrimary
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Avg / Mo Cell
            Box(
                modifier = Modifier
                    .width(monthColWidth)
                    .padding(horizontal = 6.dp, vertical = vPad),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = if (avgValue < 0.5 && !isHeaderRow) "—" else LedgerFormatters.formatLakhs(avgValue, symbol, includeSymbol = false),
                    style = TabularAmountStyle.copy(
                        fontSize = if (isSubRow) 11.sp else 11.5.sp,
                        fontWeight = if (isHeaderRow) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Total Cell
            Box(
                modifier = Modifier
                    .width(totalColWidth)
                    .background(
                        LedgerSurfaceHighlight.copy(
                            alpha = when {
                                isHeaderRow -> 0.45f
                                isSubRow -> 0.16f
                                else -> 0.28f
                            }
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = vPad),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = LedgerFormatters.formatLakhs(rowTotal, symbol),
                    style = TabularAmountStyle.copy(
                        fontSize = if (isSubRow) 11.sp else 12.sp,
                        fontWeight = when {
                            isHeaderRow -> FontWeight.SemiBold
                            isSubRow -> FontWeight.Normal
                            else -> FontWeight.Medium
                        }
                    ),
                    color = if (isHeaderRow) accentColor else LedgerTextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SelectedMonthTransactionsHeaderCard(
    bucket: MonthlyAnalyticsBucket,
    entryCount: Int,
    accentColor: Color,
    symbol: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${bucket.fullLabel} Entries ($entryCount)",
                style = MaterialTheme.typography.titleSmall,
                color = LedgerTextPrimary
            )
            Text(
                text = LedgerFormatters.formatLakhs(bucket.totalAmount, symbol),
                style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = accentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun SelectedMonthTransactionItemRow(
    tx: LedgerTransaction,
    bundle: LedgerDataBundle,
    accentColor: Color,
    symbol: String,
    onClick: () -> Unit
) {
    val cat = bundle.categoryById(tx.categoryId)
    val title = when {
        tx.note.isNotBlank() -> tx.note
        tx.note2.isNotBlank() -> tx.note2
        !tx.subcategory.isNullOrBlank() -> tx.subcategory
        else -> cat?.name ?: "Entry"
    }
    val subText = buildString {
        append(LedgerFormatters.formatShortDate(tx.epochDay))
        append(" • ")
        append(bundle.accountName(tx.accountId))
        val catName = cat?.name
        if (!catName.isNullOrBlank() && !catName.equals(title, ignoreCase = true)) {
            append(" • ")
            append(catName)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = LedgerFormatters.formatLakhs(tx.amount, symbol),
            style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal),
            color = accentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun niceAnalyticsCeiling(value: Double): Double {
    if (value <= 0.0) return 1000.0
    val exp = floor(log10(value))
    val base = 10.0.pow(exp)
    val fraction = value / base
    val niceFraction = when {
        fraction <= 1.0 -> 1.0
        fraction <= 2.0 -> 2.0
        fraction <= 5.0 -> 5.0
        else -> 10.0
    }
    return ceil(niceFraction * base)
}
