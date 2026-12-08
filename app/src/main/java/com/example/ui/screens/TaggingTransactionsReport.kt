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
import androidx.compose.material.icons.filled.AccountTree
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.components.CardSegment
import com.example.ui.components.ledgerCardSegment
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
import java.util.Locale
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
    val accumulatedBalance: Double,
    /** Position in true chronological order (0 = oldest), used for a group's closing cumulative. */
    val chronoIndex: Int = 0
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
                accumulatedBalance = running,
                chronoIndex = idx
            )
        }
    }

    // Grouping order (e.g. Month › Date, Month › Note 1 › Date). Persisted across launches.
    var groupOrder by com.example.ui.components.rememberPersistedState(
        key = "txdetails_group_order",
        default = ReportGroupLevel.DEFAULT_ORDER,
        encode = { order -> ReportGroupLevel.encode(order) },
        decode = { raw -> ReportGroupLevel.decode(raw) }
    )
    var showGroupingDialog by remember { mutableStateOf(false) }

    // Build the group tree from rows in display order (Latest -> Oldest by default).
    val groupTree = remember(chronologicalRows, newestFirst, groupOrder, bundle) {
        val ordered = if (newestFirst) chronologicalRows.asReversed() else chronologicalRows
        buildReportGroupTree(ordered, groupOrder, newestFirst) { row, level ->
            reportGroupKeyFor(row, level, bundle)
        }
    }

    // Top-level groups start collapsed; inner groups start open, so opening a month shows
    // everything beneath it straight away (same feel as before).
    var expandedTopKeys by remember { mutableStateOf(setOf<String>()) }
    var collapsedInnerKeys by remember { mutableStateOf(setOf<String>()) }
    fun isGroupExpanded(node: ReportGroupNode<TransactionDetailRow>): Boolean =
        if (node.depth == 0) node.key in expandedTopKeys else node.key !in collapsedInnerKeys

    // Auto-expand when only one top-level group is shown so entries are visible immediately.
    val singleTopKey = remember(groupTree) { groupTree.singleOrNull()?.key }
    LaunchedEffect(singleTopKey, datePreset) {
        if (singleTopKey != null) expandedTopKeys = setOf(singleTopKey)
    }

    val allGroupsExpanded = remember(groupTree, expandedTopKeys, collapsedInnerKeys) {
        groupTree.isNotEmpty() &&
            groupTree.all { it.key in expandedTopKeys } &&
            collapsedInnerKeys.isEmpty()
    }

    val visibleItems = remember(groupTree, expandedTopKeys, collapsedInnerKeys) {
        flattenReportGroupTree(groupTree) { isGroupExpanded(it) }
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
                        icon = Icons.Filled.AccountTree,
                        label = "Group: ${ReportGroupLevel.label(groupOrder)}",
                        active = groupOrder != ReportGroupLevel.DEFAULT_ORDER,
                        accentColor = LedgerCoral,
                        showDropdownChevron = true,
                        onClick = { showGroupingDialog = true },
                        modifier = Modifier.testTag("tx_details_grouping_chip")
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

                    if (groupTree.isNotEmpty()) {
                        ReportFilterPill(
                            icon = if (allGroupsExpanded) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore,
                            label = if (allGroupsExpanded) "Collapse All" else "Expand All",
                            active = allGroupsExpanded,
                            accentColor = LedgerBlue,
                            showDropdownChevron = false,
                            onClick = {
                                if (allGroupsExpanded) {
                                    expandedTopKeys = emptySet()
                                } else {
                                    expandedTopKeys = groupTree.map { it.key }.toSet()
                                    collapsedInnerKeys = emptySet()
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
                if (groupTree.isNotEmpty()) {
                    DetailDateColumnHeader(
                        entryCount = chronologicalRows.size,
                        selectedFields = selectedFields,
                        valueColWidth = valueColWidth,
                        accColWidth = accColWidth
                    )
                }
            }

            if (groupTree.isEmpty()) {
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
                    items(
                        items = visibleItems,
                        key = { it.itemKey },
                        contentType = { it.contentType }
                    ) { item ->
                        when (item) {
                            is ReportTreeItem.Gap -> Spacer(modifier = Modifier.height(item.height))
                            is ReportTreeItem.Header -> {
                                val node = item.node
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 760.dp)
                                        .fillMaxWidth()
                                        .animateItem()
                                        .padding(horizontal = REPORT_CARD_INSET)
                                        .ledgerCardSegment(item.segment, LedgerSurface, LedgerDivider)
                                ) {
                                    ReportGroupHeaderRow(
                                        node = node,
                                        symbol = symbol,
                                        selectedFields = selectedFields,
                                        valueColWidth = valueColWidth,
                                        accColWidth = accColWidth,
                                        expanded = item.isExpanded,
                                        showDivider = item.showDividerAfter,
                                        onToggle = {
                                            if (node.depth == 0) {
                                                expandedTopKeys = if (item.isExpanded) expandedTopKeys - node.key
                                                else expandedTopKeys + node.key
                                            } else {
                                                collapsedInnerKeys = if (item.isExpanded) collapsedInnerKeys + node.key
                                                else collapsedInnerKeys - node.key
                                            }
                                        }
                                    )
                                }
                            }
                            is ReportTreeItem.Leaf -> {
                                Column(
                                    modifier = Modifier
                                        .widthIn(max = 760.dp)
                                        .fillMaxWidth()
                                        .animateItem()
                                        .padding(horizontal = REPORT_CARD_INSET)
                                        .ledgerCardSegment(item.segment, LedgerSurface, LedgerDivider)
                                ) {
                                    DetailTransactionRow(
                                        row = item.row,
                                        bundle = bundle,
                                        symbol = symbol,
                                        selectedFields = selectedFields,
                                        valueColWidth = valueColWidth,
                                        accColWidth = accColWidth,
                                        treeDepth = item.depth,
                                        onClick = { onEditTransaction(item.row.tx) }
                                    )
                                    if (item.showDividerAfter) {
                                        HorizontalDivider(
                                            color = LedgerDivider.copy(alpha = 0.45f),
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(start = reportRowStartPadding(item.depth, isHeader = false))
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

    if (showGroupingDialog) {
        ReportGroupingDialog(
            currentOrder = groupOrder,
            onDismiss = { showGroupingDialog = false },
            onApply = { chosen ->
                groupOrder = ReportGroupLevel.normalize(chosen).ifEmpty { ReportGroupLevel.DEFAULT_ORDER }
                expandedTopKeys = emptySet()
                collapsedInnerKeys = emptySet()
                showGroupingDialog = false
            }
        )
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
                // Same inset as the cards below (card inset + row end padding), so the
                // Value / Cumulative headings sit exactly above their columns.
                .padding(horizontal = REPORT_CARD_INSET + REPORT_ROW_END_PADDING, vertical = 7.dp),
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

// ---------------------------------------------------------------------------------------------
// Grouped tree layout (same structure as the Accounts tab): each top-level group is one outlined
// card, nested groups are indented with tree guide lines, and every row keeps the Value and
// Cumulative amounts in the same fixed-width right-hand columns.
// ---------------------------------------------------------------------------------------------

internal val REPORT_CARD_INSET = 10.dp
internal val REPORT_ROW_END_PADDING = 12.dp
private const val REPORT_GUIDE_ALPHA = 0.28f
private const val REPORT_GUIDE_FIRST_X_DP = 22f
private const val REPORT_GUIDE_STEP_DP = 17f

private fun reportGuideX(level: Int): Float = REPORT_GUIDE_FIRST_X_DP + REPORT_GUIDE_STEP_DP * level

/**
 * Left padding for a row. Depth 0 headers start at the card edge (rail + chevron), deeper headers
 * start just right of their parent's guide line, and transaction rows start after the elbow.
 */
private fun reportRowStartPadding(depth: Int, isHeader: Boolean): Dp = when {
    depth <= 0 -> if (isHeader) 10.dp else 12.dp
    isHeader -> (reportGuideX(depth - 1) + 8f).dp
    else -> (reportGuideX(depth - 1) + 15f).dp
}

/** Draws one vertical guide per ancestor level, plus a short elbow into a transaction row. */
private fun DrawScope.drawReportTreeGuides(depth: Int, color: Color, withElbow: Boolean) {
    if (depth <= 0) return
    val stroke = 1.dp.toPx()
    for (i in 0 until depth) {
        val x = reportGuideX(i).dp.toPx()
        drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = stroke)
    }
    if (withElbow) {
        val x = reportGuideX(depth - 1).dp.toPx()
        drawLine(color, Offset(x, size.height / 2f), Offset(x + 9.dp.toPx(), size.height / 2f), strokeWidth = stroke)
    }
}

private sealed interface ReportTreeItem {
    val itemKey: String
    val contentType: String

    data class Gap(val key: String, val height: Dp) : ReportTreeItem {
        override val itemKey: String = "gap_$key"
        override val contentType: String = "report_gap"
    }

    data class Header(
        val node: ReportGroupNode<TransactionDetailRow>,
        val isExpanded: Boolean,
        val segment: CardSegment,
        val showDividerAfter: Boolean
    ) : ReportTreeItem {
        override val itemKey: String = "hdr_${node.key}"
        override val contentType: String = "report_hdr_${node.depth}"
    }

    data class Leaf(
        val row: TransactionDetailRow,
        val depth: Int,
        val parentKey: String,
        val segment: CardSegment,
        val showDividerAfter: Boolean
    ) : ReportTreeItem {
        override val itemKey: String = "tx_${parentKey}_${row.rowKey}"
        override val contentType: String = "report_tx_row"
    }
}

private fun flattenReportGroupTree(
    roots: List<ReportGroupNode<TransactionDetailRow>>,
    isExpanded: (ReportGroupNode<TransactionDetailRow>) -> Boolean
): List<ReportTreeItem> {
    val out = ArrayList<ReportTreeItem>(roots.size * 4)
    // Raw entries for one card before segments are known: (node or row, depth, parentKey, expanded)
    data class Raw(val node: ReportGroupNode<TransactionDetailRow>?, val row: TransactionDetailRow?, val depth: Int, val parentKey: String, val expanded: Boolean)

    roots.forEachIndexed { rootIndex, root ->
        out.add(ReportTreeItem.Gap(root.key, if (rootIndex == 0) 10.dp else 12.dp))
        val card = ArrayList<Raw>()
        fun walk(node: ReportGroupNode<TransactionDetailRow>) {
            val open = isExpanded(node)
            card.add(Raw(node, null, node.depth, "", open))
            if (!open) return
            if (node.isLeafGroup) {
                node.rows.forEach { row -> card.add(Raw(null, row, node.depth + 1, node.key, false)) }
            } else {
                node.children.forEach { walk(it) }
            }
        }
        walk(root)
        card.forEachIndexed { i, raw ->
            val seg = CardSegment.of(i, card.size)
            val divider = i != card.lastIndex
            out.add(
                if (raw.node != null) {
                    ReportTreeItem.Header(raw.node, raw.expanded, seg, divider)
                } else {
                    ReportTreeItem.Leaf(raw.row!!, raw.depth, raw.parentKey, seg, divider)
                }
            )
        }
    }
    return out
}

private fun reportGroupKeyFor(
    row: TransactionDetailRow,
    level: ReportGroupLevel,
    bundle: LedgerDataBundle
): ReportGroupKey {
    val tx = row.tx
    fun textKey(prefix: String, raw: String?, blankLabel: String): ReportGroupKey {
        val clean = raw?.trim().orEmpty()
        return if (clean.isEmpty()) {
            ReportGroupKey(id = "${prefix}__blank__", label = blankLabel, isBlank = true)
        } else {
            val lower = clean.lowercase(Locale.US)
            ReportGroupKey(id = "${prefix}_$lower", label = clean, sortText = lower)
        }
    }
    return when (level) {
        ReportGroupLevel.MONTH -> {
            val y = LedgerFormatters.epochDayYear(tx.epochDay)
            val m = LedgerFormatters.epochDayMonth(tx.epochDay)
            ReportGroupKey(
                id = "M_${y}_$m",
                label = LedgerFormatters.formatMonthYear(y, m),
                sortLong = y * 12L + m
            )
        }
        ReportGroupLevel.DATE -> ReportGroupKey(
            id = "D_${tx.epochDay}",
            label = LedgerFormatters.formatShortDate(tx.epochDay),
            sortLong = tx.epochDay,
            epochDay = tx.epochDay
        )
        ReportGroupLevel.NOTE_1 -> textKey("N1", tx.note, "No Note 1")
        ReportGroupLevel.NOTE_2 -> textKey("N2", tx.note2, "No Note 2")
        ReportGroupLevel.TAG ->
            if (row.isUntagged) ReportGroupKey(id = "T__blank__", label = "Untagged", isBlank = true)
            else textKey("T", row.tagDisplayName, "Untagged")
        ReportGroupLevel.ACCOUNT -> {
            val text = if (tx.txType() == TransactionType.TRANSFER) {
                "${bundle.accountName(tx.accountId)} → ${bundle.accountName(tx.toAccountId)}"
            } else {
                bundle.accountName(tx.accountId)
            }
            textKey("A", text, "No Account")
        }
        ReportGroupLevel.CATEGORY -> {
            val cat = bundle.categoryById(tx.categoryId)?.name?.trim().orEmpty()
            textKey("C", cat, "No Category")
        }
        ReportGroupLevel.TYPE -> {
            val type = tx.txType()
            val label = when (type) {
                TransactionType.INCOME -> "Income"
                TransactionType.EXPENSE -> "Expense"
                TransactionType.TRANSFER -> "Transfer"
            }
            ReportGroupKey(id = "Y_${type.name}", label = label, sortLong = type.ordinal.toLong())
        }
    }
}

@Composable
private fun ReportGroupHeaderRow(
    node: ReportGroupNode<TransactionDetailRow>,
    symbol: String,
    selectedFields: Set<TransactionDetailField>,
    valueColWidth: Dp,
    accColWidth: Dp,
    expanded: Boolean,
    showDivider: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = LedgerMotion.microTween(),
        label = "report_grp_chevron_${node.key}"
    )
    val accent = LedgerCoral
    val guideColor = accent.copy(alpha = REPORT_GUIDE_ALPHA)
    val isTop = node.depth == 0

    val stats = remember(node) {
        var net = 0.0
        var xfer = 0.0
        var latest: TransactionDetailRow? = null
        node.rows.forEach { r ->
            net += r.signedDelta
            if (r.tx.txType() == TransactionType.TRANSFER && !r.isDirectionalTransfer) xfer += r.tx.amount
            if (latest == null || r.chronoIndex > latest!!.chronoIndex) latest = r
        }
        Triple(net, xfer, latest?.accumulatedBalance ?: 0.0)
    }
    val (net, transferVolume, closingAcc) = stats
    val showValue = TransactionDetailField.VALUE in selectedFields
    val showAcc = TransactionDetailField.ACCUMULATED in selectedFields

    val netRounded = net.roundToLong()
    val netColor = when {
        netRounded > 0L -> LedgerBlue
        netRounded < 0L -> LedgerCoral
        else -> LedgerTextSecondary
    }
    val accRounded = closingAcc.roundToLong()
    val accColor = when {
        accRounded < 0L -> LedgerCoral
        accRounded > 0L -> LedgerGreen
        else -> LedgerTextPrimary
    }
    val entryWord = if (node.rows.size == 1) "entry" else "entries"
    val levelTag = node.level.name.lowercase(Locale.US)

    val rowBg = when {
        isTop && expanded -> accent.copy(alpha = 0.08f)
        expanded -> LedgerSurfaceElevated.copy(alpha = 0.6f)
        else -> Color.Transparent
    }

    Column(modifier = modifier.fillMaxWidth().background(rowBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (isTop) 54.dp else 48.dp)
                .clickable(onClick = onToggle)
                .drawBehind { drawReportTreeGuides(node.depth, guideColor, withElbow = false) }
                .padding(
                    start = reportRowStartPadding(node.depth, isHeader = true),
                    end = REPORT_ROW_END_PADDING,
                    top = 9.dp,
                    bottom = 9.dp
                )
                .testTag("report_group_header_${node.depth}_$levelTag"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isTop) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(24.dp)
                        .background(if (expanded) accent else LedgerBorder, RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse ${node.label}" else "Expand ${node.label}",
                tint = if (expanded) accent else LedgerTextSecondary,
                modifier = Modifier
                    .size(if (isTop) 20.dp else 18.dp)
                    .rotate(chevronRotation)
            )
            Spacer(modifier = Modifier.width(if (isTop) 6.dp else 8.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showValue || showAcc) 8.dp else 0.dp)
            ) {
                if (node.level == ReportGroupLevel.DATE && node.epochDay != null) {
                    ReportDateTitle(epochDay = node.epochDay, large = isTop)
                } else {
                    Text(
                        text = node.label,
                        style = when (node.depth) {
                            0 -> MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            1 -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            else -> MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                        },
                        color = if (node.isBlank) LedgerTextMuted else LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${node.rows.size} $entryWord",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (showValue) {
                val totalText = formatSignedLedgerAmount(net, symbol, showPlus = true)
                Column(
                    modifier = Modifier
                        .width(valueColWidth)
                        .testTag("report_group_total_${levelTag}"),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = totalText,
                        style = TabularAmountStyle.copy(
                            fontSize = if (totalText.length > 11) 11.5.sp else 12.5.sp,
                            fontWeight = if (isTop) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = netColor,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (netRounded == 0L && transferVolume.roundToLong() > 0L) {
                        Text(
                            text = "Xfer ${LedgerFormatters.formatWholeAmount(transferVolume, symbol)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = LedgerTextMuted,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (showValue && showAcc) {
                Spacer(modifier = Modifier.width(6.dp))
            }

            if (showAcc) {
                if (node.isContiguousTimeSpan) {
                    val accText = LedgerFormatters.formatSignedLakhs(closingAcc, symbol, showPlus = false)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (expanded) LedgerSurfaceHighlight else LedgerSurfaceElevated,
                        border = BorderStroke(0.75.dp, LedgerBorder.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .width(accColWidth)
                            .testTag("report_group_cumulative_${levelTag}")
                    ) {
                        Text(
                            text = accText,
                            style = TabularAmountStyle.copy(
                                fontSize = if (accText.length > 10) 11.5.sp else 12.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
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
                } else {
                    // A running balance only makes sense for an unbroken time span (Month / Date);
                    // keep the column empty so the amounts stay lined up.
                    Spacer(modifier = Modifier.width(accColWidth))
                }
            }
        }
        if (showDivider) {
            if (isTop && expanded) {
                HorizontalDivider(color = accent.copy(alpha = 0.25f), thickness = 1.dp)
            } else {
                HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun ReportDateTitle(epochDay: Long, large: Boolean) {
    val dayNum = remember(epochDay) { LedgerFormatters.dayOfMonthPadded(epochDay) }
    val weekday = remember(epochDay) { LedgerFormatters.weekdayShort(epochDay) }
    val monthYear = remember(epochDay) { LedgerFormatters.monthYearDot(epochDay) }
    val dow = remember(epochDay) { LedgerFormatters.dayOfWeekIndex(epochDay) }
    val badgeBg = when (dow) {
        Calendar.SATURDAY -> LedgerBlue
        Calendar.SUNDAY -> LedgerCoral
        else -> LedgerSurfaceHighlight
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = dayNum,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = if (large) 15.sp else 14.sp,
                fontWeight = FontWeight.SemiBold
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
                .padding(horizontal = 5.dp, vertical = 1.5.dp)
        ) {
            Text(
                text = weekday,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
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
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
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
    treeDepth: Int = 0,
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

    val guideColor = LedgerCoral.copy(alpha = REPORT_GUIDE_ALPHA)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .drawBehind { drawReportTreeGuides(treeDepth, guideColor, withElbow = treeDepth > 0) }
            .padding(
                start = reportRowStartPadding(treeDepth, isHeader = false),
                end = REPORT_ROW_END_PADDING,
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
