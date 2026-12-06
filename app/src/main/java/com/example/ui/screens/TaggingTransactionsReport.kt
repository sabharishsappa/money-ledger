package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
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
import com.example.ui.theme.LedgerGreen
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
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToLong

@Immutable
private data class RawDetailEntry(
    val tx: LedgerTransaction,
    val tagKeys: Set<String>,
    val fromTagKey: String,
    val toTagKey: String?,
    val tagDisplayName: String,
    val isUntagged: Boolean
)

@Immutable
private data class TransactionDetailRow(
    val rowKey: String,
    val tx: LedgerTransaction,
    val tagDisplayName: String,
    val isUntagged: Boolean,
    val signedDelta: Double,
    val isDirectionalTransfer: Boolean,
    val accumulatedBalance: Double
)

@Immutable
private data class DetailDateGroup(
    val epochDay: Long,
    val entries: List<TransactionDetailRow>,
    val dayNet: Double
)

@Immutable
private data class DetailMonthGroup(
    val monthKey: Int,
    val year: Int,
    val monthZeroBased: Int,
    val label: String,
    val dateGroups: List<DetailDateGroup>,
    val entryCount: Int,
    val monthNet: Double,
    val closingAccumulated: Double,
    val monthTransferVolume: Double = 0.0
)

@Composable
fun TaggingTransactionsReportContent(
    bundle: LedgerDataBundle,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val symbol = bundle.settings.mainCurrencySymbol
    val today = remember { LedgerFormatters.todayEpochDay() }
    val defaultMonthStart = remember(today) {
        LedgerFormatters.calendarToEpochDay(
            LedgerFormatters.epochDayYear(today),
            LedgerFormatters.epochDayMonth(today),
            1
        )
    }

    var datePreset by com.example.ui.components.rememberPersistedEnum("txdetails_preset", TagReportDatePreset.ALL)
    var customStartEpochDay by com.example.ui.components.rememberPersistedLong("txdetails_start", defaultMonthStart)
    var customEndEpochDay by com.example.ui.components.rememberPersistedLong("txdetails_end", today)

    // Empty set means "All" (shows all transactions in the active date range).
    var selectedTagKeys by com.example.ui.components.rememberPersistedStringSet("txdetails_tags")
    // Selectable fields: only ticked fields appear in the report rows and column headers.
    var selectedFields by com.example.ui.components.rememberPersistedEnumSet("txdetails_fields", DEFAULT_TRANSACTION_DETAIL_FIELDS)
    // Default to Latest -> Oldest display order, while running accumulation stays chronological.
    var newestFirst by com.example.ui.components.rememberPersistedBoolean("txdetails_newest_first", true)
    // Track expanded monthly rows when period range is wide.
    var expandedMonthKeys by remember { mutableStateOf(setOf<Int>()) }

    var showDateFilterDialog by remember { mutableStateOf(false) }
    var showTagFilterDialog by remember { mutableStateOf(false) }
    var showFieldsDialog by remember { mutableStateOf(false) }

    val availableTags = bundle.allTaggings
    val (startBound, endBound) = remember(datePreset, customStartEpochDay, customEndEpochDay) {
        resolveDatePresetBounds(datePreset, customStartEpochDay, customEndEpochDay)
    }

    // Prepare chronological entries (oldest -> newest) using pre-sorted bundle transactions
    val allChronologicalEntries = remember(bundle.transactionsSortedChronological, startBound, endBound, availableTags) {
        val canonicalNameByKey = HashMap<String, String>(availableTags.size)
        availableTags.forEach { tag ->
            canonicalNameByKey[tag.lowercase()] = tag
        }
        fun canonical(raw: String): String =
            canonicalNameByKey.getOrPut(raw.lowercase()) { raw }

        val out = ArrayList<RawDetailEntry>(bundle.transactionsSortedChronological.size)
        bundle.transactionsSortedChronological.forEach { tx ->
            val afterStart = startBound == null || tx.epochDay >= startBound
            val beforeEnd = endBound == null || tx.epochDay <= endBound
            if (!afterStart || !beforeEnd) return@forEach

            if (tx.txType() == TransactionType.TRANSFER) {
                val rawFrom = tx.effectiveTagging()
                val rawTo = tx.effectiveToTagging()
                val fromKey = rawFrom?.lowercase() ?: UNTAGGED_KEY
                val toKey = rawTo?.lowercase() ?: UNTAGGED_KEY
                val isUntagged = rawFrom == null && rawTo == null
                val display = when {
                    isUntagged -> "Untagged"
                    rawFrom != null && rawTo == null -> "${canonical(rawFrom)} → —"
                    rawFrom == null && rawTo != null -> "— → ${canonical(rawTo)}"
                    else -> "${canonical(rawFrom!!)} → ${canonical(rawTo!!)}"
                }
                out.add(
                    RawDetailEntry(
                        tx = tx,
                        tagKeys = setOf(fromKey, toKey),
                        fromTagKey = fromKey,
                        toTagKey = toKey,
                        tagDisplayName = display,
                        isUntagged = isUntagged
                    )
                )
            } else {
                val rawTags = tx.allEffectivePrimaryTaggings()
                val fromKey = tx.effectiveTagging()?.lowercase() ?: UNTAGGED_KEY
                val keys = if (rawTags.isEmpty()) {
                    setOf(UNTAGGED_KEY)
                } else {
                    rawTags.map { it.lowercase() }.toSet()
                }
                val display = if (rawTags.isEmpty()) {
                    "Untagged"
                } else {
                    rawTags.joinToString(", ") { canonical(it) }
                }
                out.add(
                    RawDetailEntry(
                        tx = tx,
                        tagKeys = keys,
                        fromTagKey = fromKey,
                        toTagKey = null,
                        tagDisplayName = display,
                        isUntagged = rawTags.isEmpty()
                    )
                )
            }
        }
        out
    }

    val tagEntryCounts = remember(allChronologicalEntries) {
        val counts = mutableMapOf<String, Int>()
        allChronologicalEntries.forEach { entry ->
            entry.tagKeys.forEach { key ->
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        counts
    }
    val hasUntaggedInRange = (tagEntryCounts[UNTAGGED_KEY] ?: 0) > 0

    // Compute chronological running accumulated balance for the active filters
    val chronologicalRows = remember(allChronologicalEntries, selectedTagKeys) {
        val filtered = if (selectedTagKeys.isEmpty()) {
            allChronologicalEntries
        } else {
            allChronologicalEntries.filter { entry ->
                entry.tagKeys.any { it in selectedTagKeys }
            }
        }

        var running = 0.0
        filtered.mapIndexed { idx, entry ->
            val tx = entry.tx
            var isDirectionalTransfer = false
            val signedDelta = when (tx.txType()) {
                TransactionType.INCOME -> tx.amount
                TransactionType.EXPENSE -> -tx.amount
                TransactionType.TRANSFER -> {
                    if (selectedTagKeys.isEmpty()) {
                        val fromHasTag = entry.fromTagKey != UNTAGGED_KEY
                        val toHasTag = (entry.toTagKey ?: UNTAGGED_KEY) != UNTAGGED_KEY
                        when {
                            toHasTag && !fromHasTag -> {
                                isDirectionalTransfer = true
                                tx.amount
                            }
                            fromHasTag && !toHasTag -> {
                                isDirectionalTransfer = true
                                -(tx.amount + tx.feeAmount)
                            }
                            else -> -tx.feeAmount
                        }
                    } else {
                        val fromMatches = entry.fromTagKey in selectedTagKeys
                        val toMatches = (entry.toTagKey ?: UNTAGGED_KEY) in selectedTagKeys
                        when {
                            toMatches && !fromMatches -> {
                                isDirectionalTransfer = true
                                tx.amount
                            }
                            fromMatches && !toMatches -> {
                                isDirectionalTransfer = true
                                -(tx.amount + tx.feeAmount)
                            }
                            else -> -tx.feeAmount
                        }
                    }
                }
            }
            running += signedDelta
            TransactionDetailRow(
                rowKey = "${tx.id}_$idx",
                tx = tx,
                tagDisplayName = entry.tagDisplayName,
                isUntagged = entry.isUntagged,
                signedDelta = signedDelta,
                isDirectionalTransfer = isDirectionalTransfer,
                accumulatedBalance = running
            )
        }
    }

    // Group rows by date in the chosen display order (Latest -> Oldest by default)
    val dateGroups = remember(chronologicalRows, newestFirst) {
        val ordered = if (newestFirst) chronologicalRows.asReversed() else chronologicalRows
        val grouped = LinkedHashMap<Long, MutableList<TransactionDetailRow>>()
        ordered.forEach { row ->
            grouped.getOrPut(row.tx.epochDay) { mutableListOf() }.add(row)
        }
        grouped.entries.map { (epochDay, rows) ->
            DetailDateGroup(
                epochDay = epochDay,
                entries = rows,
                dayNet = rows.sumOf { it.signedDelta }
            )
        }
    }

    // Group into Monthly -> Date hierarchy (preserving true chronological month-end cumulative balance)
    val monthGroups = remember(chronologicalRows, dateGroups) {
        if (dateGroups.isEmpty()) return@remember emptyList<DetailMonthGroup>()

        // True month-end closing accumulated balance comes from the latest chronological row in each month.
        val closingAccByMonth = HashMap<Int, Double>()
        chronologicalRows.forEach { row ->
            val y = LedgerFormatters.epochDayYear(row.tx.epochDay)
            val m = LedgerFormatters.epochDayMonth(row.tx.epochDay)
            closingAccByMonth[y * 12 + m] = row.accumulatedBalance
        }

        val byMonth = LinkedHashMap<Int, MutableList<DetailDateGroup>>()
        dateGroups.forEach { dayGroup ->
            val y = LedgerFormatters.epochDayYear(dayGroup.epochDay)
            val m = LedgerFormatters.epochDayMonth(dayGroup.epochDay)
            byMonth.getOrPut(y * 12 + m) { mutableListOf() }.add(dayGroup)
        }

        byMonth.entries.map { (monthKey, days) ->
            val year = monthKey / 12
            val monthZeroBased = monthKey % 12
            val transferVol = days.sumOf { day ->
                day.entries.sumOf { row ->
                    if (row.tx.txType() == TransactionType.TRANSFER && !row.isDirectionalTransfer) {
                        row.tx.amount
                    } else {
                        0.0
                    }
                }
            }
            DetailMonthGroup(
                monthKey = monthKey,
                year = year,
                monthZeroBased = monthZeroBased,
                label = LedgerFormatters.formatMonthYear(year, monthZeroBased),
                dateGroups = days,
                entryCount = days.sumOf { it.entries.size },
                monthNet = days.sumOf { it.dayNet },
                closingAccumulated = closingAccByMonth[monthKey] ?: 0.0,
                monthTransferVolume = transferVol
            )
        }
    }

    // Always group Monthly -> Date so monthly totals & cumulative values appear across all date presets.
    // Auto-expand when only a single month is shown so entries are immediately visible beneath the month total.
    val singleMonthKey = remember(monthGroups) {
        if (monthGroups.size == 1) monthGroups.first().monthKey else null
    }
    LaunchedEffect(singleMonthKey, datePreset) {
        if (singleMonthKey != null) {
            expandedMonthKeys = setOf(singleMonthKey)
        }
    }

    val allMonthsExpanded = remember(monthGroups, expandedMonthKeys) {
        monthGroups.isNotEmpty() && monthGroups.all { it.monthKey in expandedMonthKeys }
    }

    val totalInflow = remember(chronologicalRows) {
        chronologicalRows.filter { it.signedDelta > 0.0 }.sumOf { it.signedDelta }
    }
    val totalOutflow = remember(chronologicalRows) {
        chronologicalRows.filter { it.signedDelta < 0.0 }.sumOf { abs(it.signedDelta) }
    }
    val totalAccumulated = remember(chronologicalRows) {
        chronologicalRows.lastOrNull()?.accumulatedBalance ?: 0.0
    }

    val hasActiveFilter = datePreset != TagReportDatePreset.ALL ||
        selectedTagKeys.isNotEmpty() ||
        selectedFields != DEFAULT_TRANSACTION_DETAIL_FIELDS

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

    val fieldsChipLabel = remember(selectedFields) {
        "Fields (${selectedFields.size})"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
    ) {
        val contentWidth = maxWidth.coerceAtMost(760.dp)
        val valueColWidth = (contentWidth * 0.28f).coerceIn(98.dp, 132.dp)
        val accColWidth = (contentWidth * 0.25f).coerceIn(88.dp, 116.dp)

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
            ) {
                // Interactive Filter Bar: Fields + Date Filter + Tag Filter + Sort Order + Expand All + Reset
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LedgerSurface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReportFilterPill(
                        icon = Icons.Filled.Checklist,
                        label = fieldsChipLabel,
                        active = selectedFields != DEFAULT_TRANSACTION_DETAIL_FIELDS,
                        accentColor = LedgerGreen,
                        showDropdownChevron = true,
                        onClick = { showFieldsDialog = true },
                        modifier = Modifier.testTag("tx_details_fields_filter_chip")
                    )

                    ReportFilterPill(
                        icon = Icons.Filled.DateRange,
                        label = formatDateChipLabel(datePreset, customStartEpochDay, customEndEpochDay),
                        active = datePreset != TagReportDatePreset.ALL,
                        accentColor = LedgerCoral,
                        showDropdownChevron = true,
                        onClick = { showDateFilterDialog = true },
                        modifier = Modifier.testTag("tag_report_date_filter_chip")
                    )

                    ReportFilterPill(
                        icon = Icons.Filled.Label,
                        label = tagChipLabel,
                        active = selectedTagKeys.isNotEmpty(),
                        accentColor = LedgerBlue,
                        showDropdownChevron = true,
                        onClick = { showTagFilterDialog = true },
                        modifier = Modifier.testTag("tag_report_tag_filter_chip")
                    )

                    ReportFilterPill(
                        icon = Icons.Filled.SwapVert,
                        label = if (newestFirst) "Latest" else "Oldest",
                        active = !newestFirst,
                        accentColor = LedgerAmber,
                        showDropdownChevron = false,
                        onClick = { newestFirst = !newestFirst },
                        modifier = Modifier.testTag("tag_report_sort_toggle")
                    )

                    if (monthGroups.isNotEmpty()) {
                        ReportFilterPill(
                            icon = if (allMonthsExpanded) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore,
                            label = if (allMonthsExpanded) "Collapse All" else "Expand All",
                            active = allMonthsExpanded,
                            accentColor = LedgerBlue,
                            showDropdownChevron = false,
                            onClick = {
                                expandedMonthKeys = if (allMonthsExpanded) {
                                    emptySet()
                                } else {
                                    monthGroups.map { it.monthKey }.toSet()
                                }
                            },
                            modifier = Modifier.testTag("tx_details_expand_all_months_chip")
                        )
                    }

                    if (hasActiveFilter) {
                        Surface(
                            onClick = {
                                datePreset = TagReportDatePreset.ALL
                                selectedTagKeys = emptySet()
                                selectedFields = DEFAULT_TRANSACTION_DETAIL_FIELDS
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = LedgerSurfaceElevated,
                            border = BorderStroke(1.dp, LedgerBorder),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("tag_report_clear_filters")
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

                // 3-Column Summary Strip: Inflow | Outflow | Accumulated (in L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LedgerSurface)
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SummaryMetricColumn(
                        label = "Inflow",
                        value = LedgerFormatters.formatLakhs(totalInflow, symbol),
                        valueColor = LedgerBlue,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricColumn(
                        label = "Outflow",
                        value = LedgerFormatters.formatLakhs(totalOutflow, symbol),
                        valueColor = LedgerCoral,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricColumn(
                        label = "Cumulative",
                        value = LedgerFormatters.formatSignedLakhs(totalAccumulated, symbol, showPlus = false),
                        valueColor = when {
                            totalAccumulated.roundToLong() < 0L -> LedgerCoral
                            totalAccumulated.roundToLong() > 0L -> LedgerGreen
                            else -> LedgerTextPrimary
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = LedgerDivider)

                // Column Header Strip aligned with the currently ticked fields
                if (dateGroups.isNotEmpty()) {
                    DetailDateColumnHeader(
                        entryCount = chronologicalRows.size,
                        selectedFields = selectedFields,
                        valueColWidth = valueColWidth,
                        accColWidth = accColWidth
                    )
                }
            }

            if (dateGroups.isEmpty()) {
                val hasDataFilter = datePreset != TagReportDatePreset.ALL || selectedTagKeys.isNotEmpty()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.ReceiptLong,
                            contentDescription = null,
                            tint = LedgerAmber.copy(alpha = 0.7f),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (hasDataFilter) "No transactions match these filters" else "No transactions recorded yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = LedgerTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (hasDataFilter) {
                                "Try expanding the date range or adjusting the tag filter."
                            } else {
                                "Record Income, Expense, or Transfer entries in Trans. to inspect transaction details here."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = LedgerTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        if (hasDataFilter) {
                            Spacer(modifier = Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = {
                                    datePreset = TagReportDatePreset.ALL
                                    selectedTagKeys = emptySet()
                                },
                                border = BorderStroke(1.dp, LedgerCoral),
                                modifier = Modifier.testTag("tag_report_empty_reset_button")
                            ) {
                                Text("Reset Filters", color = LedgerCoral)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    monthGroups.forEach { monthGroup ->
                        val isExpanded = monthGroup.monthKey in expandedMonthKeys
                        item(
                            key = "month_hdr_${monthGroup.monthKey}",
                            contentType = "detail_month_hdr"
                        ) {
                            DetailMonthGroupRow(
                                group = monthGroup,
                                symbol = symbol,
                                valueColWidth = valueColWidth,
                                accColWidth = accColWidth,
                                expanded = isExpanded,
                                onToggle = {
                                    expandedMonthKeys = if (isExpanded) {
                                        expandedMonthKeys - monthGroup.monthKey
                                    } else {
                                        expandedMonthKeys + monthGroup.monthKey
                                    }
                                },
                                modifier = Modifier
                                    .widthIn(max = 760.dp)
                                    .fillMaxWidth()
                                    .animateItem()
                            )
                        }

                        if (isExpanded) {
                            monthGroup.dateGroups.forEach { dayGroup ->
                                item(
                                    key = "month_${monthGroup.monthKey}_date_hdr_${dayGroup.epochDay}",
                                    contentType = "detail_date_hdr"
                                ) {
                                    DetailDateGroupHeader(
                                        group = dayGroup,
                                        isNestedUnderMonth = true,
                                        modifier = Modifier
                                            .widthIn(max = 760.dp)
                                            .fillMaxWidth()
                                            .animateItem()
                                    )
                                }

                                items(
                                    items = dayGroup.entries,
                                    key = { it.rowKey },
                                    contentType = { "detail_tx_row" }
                                ) { row ->
                                    Column(
                                        modifier = Modifier
                                            .widthIn(max = 760.dp)
                                            .fillMaxWidth()
                                            .animateItem()
                                    ) {
                                        DetailTransactionRow(
                                            row = row,
                                            bundle = bundle,
                                            symbol = symbol,
                                            selectedFields = selectedFields,
                                            valueColWidth = valueColWidth,
                                            accColWidth = accColWidth,
                                            isNestedUnderMonth = true,
                                            onClick = { onEditTransaction(row.tx) }
                                        )
                                        HorizontalDivider(
                                            color = LedgerDivider.copy(alpha = 0.55f),
                                            thickness = 0.5.dp
                                        )
                                    }
                                }
                            }

                            item(
                                key = "month_gap_${monthGroup.monthKey}",
                                contentType = "date_gap"
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 760.dp)
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(LedgerBackground)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFieldsDialog) {
        FieldSelectionDialog(
            selectedFields = selectedFields,
            onDismiss = { showFieldsDialog = false },
            onApply = { chosen ->
                selectedFields = chosen.ifEmpty { DEFAULT_TRANSACTION_DETAIL_FIELDS }
                showFieldsDialog = false
            }
        )
    }

    if (showDateFilterDialog) {
        DateRangeFilterDialog(
            currentPreset = datePreset,
            currentCustomStart = customStartEpochDay,
            currentCustomEnd = customEndEpochDay,
            onDismiss = { showDateFilterDialog = false },
            onApply = { preset, startDay, endDay ->
                datePreset = preset
                customStartEpochDay = startDay
                customEndEpochDay = endDay
                showDateFilterDialog = false
            }
        )
    }

    if (showTagFilterDialog) {
        TagMultiSelectFilterDialog(
            availableTags = availableTags,
            hasUntaggedEntries = hasUntaggedInRange,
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
private fun DetailDateColumnHeader(
    entryCount: Int,
    selectedFields: Set<TransactionDetailField>,
    valueColWidth: Dp,
    accColWidth: Dp,
    modifier: Modifier = Modifier
) {
    val leftFields = remember(selectedFields) {
        TransactionDetailField.entries.filter { it.isLeftColumnField && it in selectedFields }
    }
    val leftHeaderLabel = remember(leftFields, entryCount) {
        when (leftFields.size) {
            0 -> "$entryCount ${if (entryCount == 1) "entry" else "entries"}"
            1 -> "${leftFields.first().label} ($entryCount)"
            else -> "Details ($entryCount)"
        }
    }
    val showValue = TransactionDetailField.VALUE in selectedFields
    val showAcc = TransactionDetailField.ACCUMULATED in selectedFields

    Column(modifier = modifier.fillMaxWidth().background(LedgerSurfaceElevated)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = leftHeaderLabel,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextSecondary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showValue || showAcc) 6.dp else 0.dp)
            )
            if (showValue) {
                Text(
                    text = "Value",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(valueColWidth)
                )
            }
            if (showValue && showAcc) {
                Spacer(modifier = Modifier.width(6.dp))
            }
            if (showAcc) {
                Text(
                    text = "Cumulative (L)",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(accColWidth)
                )
            }
        }
        HorizontalDivider(color = LedgerDivider, thickness = 1.dp)
    }
}

@Composable
private fun DetailMonthGroupRow(
    group: DetailMonthGroup,
    symbol: String,
    valueColWidth: Dp,
    accColWidth: Dp,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = LedgerMotion.microTween(),
        label = "detail_month_chevron_${group.monthKey}"
    )

    val netRounded = group.monthNet.roundToLong()
    val netColor = when {
        netRounded > 0L -> LedgerBlue
        netRounded < 0L -> LedgerCoral
        else -> LedgerTextSecondary
    }
    val accRounded = group.closingAccumulated.roundToLong()
    val accColor = when {
        accRounded < 0L -> LedgerCoral
        accRounded > 0L -> LedgerGreen
        else -> LedgerTextPrimary
    }

    val entryWord = if (group.entryCount == 1) "entry" else "entries"
    val monthTotalText = formatSignedLedgerAmount(group.monthNet, symbol, showPlus = true)
    val monthTotalFontSize = if (monthTotalText.length > 11) 11.5.sp else 12.5.sp
    val monthCumulativeText = LedgerFormatters.formatSignedLakhs(group.closingAccumulated, symbol, showPlus = false)
    val monthCumulativeFontSize = if (monthCumulativeText.length > 10) 11.5.sp else 12.5.sp

    Column(
        modifier = modifier
            .background(if (expanded) LedgerSurfaceElevated else LedgerSurface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .testTag("detail_month_row_${group.year}_${group.monthZeroBased + 1}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (expanded) LedgerCoral else LedgerBorder)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse ${group.label}" else "Expand ${group.label}",
                tint = if (expanded) LedgerCoral else LedgerTextSecondary,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(chevronRotation)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
            ) {
                Text(
                    text = group.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${group.entryCount} $entryWord",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Month Total (Full value)
            Column(
                modifier = Modifier
                    .width(valueColWidth)
                    .testTag("detail_month_total_${group.year}_${group.monthZeroBased + 1}"),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = "Total",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = LedgerTextMuted,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = monthTotalText,
                    style = TabularAmountStyle.copy(fontSize = monthTotalFontSize, fontWeight = FontWeight.Medium),
                    color = netColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (netRounded == 0L && group.monthTransferVolume.roundToLong() > 0L) {
                    Text(
                        text = "Xfer ${LedgerFormatters.formatWholeAmount(group.monthTransferVolume, symbol)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = LedgerTextMuted,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Cumulative for that month (in Lakhs)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (expanded) LedgerSurfaceHighlight else LedgerSurfaceElevated,
                border = BorderStroke(0.75.dp, LedgerBorder.copy(alpha = 0.6f)),
                modifier = Modifier
                    .width(accColWidth)
                    .testTag("detail_month_cumulative_${group.year}_${group.monthZeroBased + 1}")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "Cumulative",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = monthCumulativeText,
                        style = TabularAmountStyle.copy(fontSize = monthCumulativeFontSize, fontWeight = FontWeight.Medium),
                        color = accColor,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(
            color = LedgerDivider,
            thickness = 0.75.dp
        )
    }
}

@Composable
private fun DetailDateGroupHeader(
    group: DetailDateGroup,
    isNestedUnderMonth: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dayNum = remember(group.epochDay) { LedgerFormatters.dayOfMonthPadded(group.epochDay) }
    val weekday = remember(group.epochDay) { LedgerFormatters.weekdayShort(group.epochDay) }
    val monthYear = remember(group.epochDay) { LedgerFormatters.monthYearDot(group.epochDay) }
    val dow = remember(group.epochDay) { LedgerFormatters.dayOfWeekIndex(group.epochDay) }
    val badgeBg = when (dow) {
        Calendar.SATURDAY -> LedgerBlue
        Calendar.SUNDAY -> LedgerCoral
        else -> LedgerSurfaceHighlight
    }

    Column(
        modifier = modifier.background(
            if (isNestedUnderMonth) LedgerSurfaceElevated.copy(alpha = 0.55f) else LedgerSurface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isNestedUnderMonth) 22.dp else 12.dp,
                    end = 12.dp,
                    top = 7.dp,
                    bottom = 7.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isNestedUnderMonth) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(LedgerBorder)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = dayNum,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = if (isNestedUnderMonth) 15.5.sp else 17.sp
                ),
                color = LedgerTextPrimary,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeBg)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = weekday,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = monthYear,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted,
                maxLines = 1,
                softWrap = false
            )
        }
        HorizontalDivider(color = LedgerDivider, thickness = 0.75.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailTransactionRow(
    row: TransactionDetailRow,
    bundle: LedgerDataBundle,
    symbol: String,
    selectedFields: Set<TransactionDetailField>,
    valueColWidth: Dp,
    accColWidth: Dp,
    isNestedUnderMonth: Boolean = false,
    onClick: () -> Unit
) {
    val tx = row.tx
    val txType = tx.txType()
    val category = bundle.categoryById(tx.categoryId)

    val showNote1 = TransactionDetailField.NOTE_1 in selectedFields && tx.note.isNotBlank()
    val showNote2 = TransactionDetailField.NOTE_2 in selectedFields && tx.note2.isNotBlank()
    val showType = TransactionDetailField.TYPE in selectedFields
    val showTag = TransactionDetailField.TAG in selectedFields
    val showAccount = TransactionDetailField.ACCOUNT in selectedFields
    val showCategory = TransactionDetailField.CATEGORY in selectedFields && !category?.name.isNullOrBlank()
    val showDescription = TransactionDetailField.DESCRIPTION in selectedFields && !tx.description.isNullOrBlank()

    val hasAnyLeftSelected = remember(selectedFields) {
        selectedFields.any { it.isLeftColumnField }
    }
    val showValueCol = TransactionDetailField.VALUE in selectedFields
    val showAccCol = TransactionDetailField.ACCUMULATED in selectedFields

    val accountText = remember(tx.id, txType, tx.accountId, tx.toAccountId, bundle.accounts) {
        when (txType) {
            TransactionType.TRANSFER ->
                "${bundle.accountName(tx.accountId)} → ${bundle.accountName(tx.toAccountId)}"
            else -> bundle.accountName(tx.accountId)
        }
    }

    val categoryText = remember(category?.name, tx.subcategory) {
        val catName = category?.name?.trim().orEmpty()
        val sub = tx.subcategory?.trim().orEmpty()
        when {
            catName.isNotEmpty() && sub.isNotEmpty() -> "$catName / $sub"
            catName.isNotEmpty() -> catName
            else -> ""
        }
    }

    val typeLabel = when (txType) {
        TransactionType.INCOME -> "Income"
        TransactionType.EXPENSE -> "Expense"
        TransactionType.TRANSFER -> "Transfer"
    }
    val typeAccent = when (txType) {
        TransactionType.INCOME -> LedgerBlue
        TransactionType.EXPENSE -> LedgerCoral
        TransactionType.TRANSFER -> LedgerTextSecondary
    }

    val hasAnyLeftContent = showNote1 || showNote2 || showType || showTag ||
        showAccount || showCategory || showDescription

    val deltaRounded = row.signedDelta.roundToLong()
    val deltaColor = when {
        txType == TransactionType.TRANSFER && !row.isDirectionalTransfer -> LedgerTextPrimary
        deltaRounded > 0L -> LedgerBlue
        deltaRounded < 0L -> LedgerCoral
        else -> LedgerTextSecondary
    }
    val accRounded = row.accumulatedBalance.roundToLong()
    val accColor = when {
        accRounded < 0L -> LedgerCoral
        accRounded > 0L -> LedgerGreen
        else -> LedgerTextPrimary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(LedgerSurface)
            .clickable(onClick = onClick)
            .padding(
                start = if (isNestedUnderMonth) 22.dp else 12.dp,
                end = 12.dp,
                top = 10.dp,
                bottom = 10.dp
            )
            .testTag("tag_report_row_${row.rowKey}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasAnyLeftSelected) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showValueCol || showAccCol) 8.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (showNote1) {
                    Text(
                        text = tx.note.trim(),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 19.sp
                        ),
                        color = LedgerTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showNote2) {
                    Text(
                        text = tx.note2.trim(),
                        style = if (showNote1) {
                            MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                        } else {
                            MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal,
                                lineHeight = 18.sp
                            )
                        },
                        color = if (showNote1) LedgerTextSecondary else LedgerTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showType || showTag || showAccount || showCategory) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showType) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (txType == TransactionType.TRANSFER) LedgerSurfaceHighlight
                                        else typeAccent.copy(alpha = 0.13f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Normal,
                                    color = typeAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (showTag) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (row.isUntagged) LedgerSurfaceHighlight
                                        else LedgerAmber.copy(alpha = 0.15f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = row.tagDisplayName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = if (row.isUntagged) LedgerTextSecondary else LedgerAmber,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (showAccount) {
                            Text(
                                text = accountText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = LedgerTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }

                        if (showCategory && categoryText.isNotEmpty()) {
                            Text(
                                text = if (showAccount) "• $categoryText" else categoryText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = LedgerTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }

                if (showDescription) {
                    Text(
                        text = tx.description!!.trim(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = LedgerTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!hasAnyLeftContent) {
                    Text(
                        text = "—",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextMuted
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        if (showValueCol) {
            val valueText = if (txType == TransactionType.TRANSFER && !row.isDirectionalTransfer) {
                LedgerFormatters.formatWholeAmount(tx.amount, symbol)
            } else {
                formatSignedLedgerAmount(row.signedDelta, symbol, showPlus = true)
            }
            val valueFontSize = if (valueText.length > 11) 11.5.sp else 12.5.sp
            Column(
                modifier = Modifier.width(valueColWidth),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = valueText,
                    style = TabularAmountStyle.copy(fontSize = valueFontSize, fontWeight = FontWeight.Normal),
                    color = deltaColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (txType == TransactionType.TRANSFER && tx.feeAmount > 0.0 && row.signedDelta <= 0.0) {
                    Text(
                        text = "Fee ${LedgerFormatters.formatWholeAmount(tx.feeAmount, symbol)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (showValueCol && showAccCol) {
            Spacer(modifier = Modifier.width(6.dp))
        }

        if (showAccCol) {
            val accText = LedgerFormatters.formatSignedLakhs(row.accumulatedBalance, symbol, showPlus = false)
            val accFontSize = if (accText.length > 10) 11.5.sp else 12.5.sp
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = LedgerSurfaceElevated,
                border = BorderStroke(0.75.dp, LedgerBorder.copy(alpha = 0.55f)),
                modifier = Modifier.width(accColWidth)
            ) {
                Text(
                    text = accText,
                    style = TabularAmountStyle.copy(fontSize = accFontSize, fontWeight = FontWeight.Medium),
                    color = accColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
}
