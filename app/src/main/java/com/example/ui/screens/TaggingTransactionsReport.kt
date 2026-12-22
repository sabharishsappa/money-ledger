package com.example.ui.screens

import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.border
import com.example.ui.theme.LedgerAccent
import androidx.compose.material.icons.filled.AccountTree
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
import com.example.ui.components.ListGeometry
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
/**
 * One account movement. Income and expense are one line each; a transfer is two lines, one for the
 * source account (money out, with the fee) and one for the destination account (money in). Each line
 * carries its own side's tagging, so filtering by a tagging or an account gives that side's running
 * balance: a transfer out of the tagging lowers the cumulative, a transfer in raises it.
 */
private data class RawDetailEntry(
    val tx: LedgerTransaction,
    val legKey: String,
    val accountId: String?,
    val counterpartAccountId: String?,
    val signedDelta: Double,
    val tagKeys: Set<String>,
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
    /** The account this line moves money in or out of. */
    val accountId: String? = null,
    /** For a transfer line: "Transfer to X" / "Transfer from X". */
    val accountLabel: String? = null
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
    // Empty set means all accounts. Picking accounts shows only their lines, so the cumulative is
    // that account's running balance.
    var selectedAccountIds by com.example.ui.components.rememberPersistedStringSet("txdetails_accounts")
    var accountMenuOpen by remember { mutableStateOf(false) }
    // Selectable fields: only ticked fields appear in the report rows and column headers.
    var selectedFields by com.example.ui.components.rememberPersistedEnumSet("txdetails_fields", DEFAULT_TRANSACTION_DETAIL_FIELDS)
    // Default to Latest -> Oldest display order, while running accumulation stays chronological.
    var newestFirst by com.example.ui.components.rememberPersistedBoolean("txdetails_newest_first", true)
    // Grouping chosen by the person (up to 3 levels); default is Month › Date.
    var groupLevels by com.example.ui.components.rememberPersistedState(
        key = "txdetails_grouping",
        default = DetailGroupLevel.DEFAULT,
        encode = { DetailGroupLevel.encode(it) },
        decode = { DetailGroupLevel.decode(it) }
    )
    // Top-level groups start closed (unless there is only one); inner groups start open.
    var expandedTopKeys by remember { mutableStateOf(setOf<String>()) }
    var collapsedInnerKeys by remember { mutableStateOf(setOf<String>()) }
    var showGroupingDialog by remember { mutableStateOf(false) }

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
                // Source account: money (and the fee) goes out, under the source side's tagging.
                out.add(
                    RawDetailEntry(
                        tx = tx,
                        legKey = "out",
                        accountId = tx.accountId,
                        counterpartAccountId = tx.toAccountId,
                        signedDelta = -(tx.amount + tx.feeAmount),
                        tagKeys = setOf(rawFrom?.lowercase() ?: UNTAGGED_KEY),
                        tagDisplayName = rawFrom?.let { canonical(it) } ?: "Untagged",
                        isUntagged = rawFrom == null
                    )
                )
                // Destination account: money comes in, under the destination side's tagging.
                out.add(
                    RawDetailEntry(
                        tx = tx,
                        legKey = "in",
                        accountId = tx.toAccountId,
                        counterpartAccountId = tx.accountId,
                        signedDelta = tx.amount,
                        tagKeys = setOf(rawTo?.lowercase() ?: UNTAGGED_KEY),
                        tagDisplayName = rawTo?.let { canonical(it) } ?: "Untagged",
                        isUntagged = rawTo == null
                    )
                )
            } else {
                val rawTags = tx.allEffectivePrimaryTaggings()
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
                        legKey = "",
                        accountId = tx.accountId,
                        counterpartAccountId = null,
                        signedDelta = if (tx.txType() == TransactionType.INCOME) tx.amount else -tx.amount,
                        tagKeys = keys,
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
    val chronologicalRows = remember(allChronologicalEntries, selectedTagKeys, selectedAccountIds, bundle.accounts) {
        val filtered = allChronologicalEntries.filter { entry ->
            (selectedTagKeys.isEmpty() || entry.tagKeys.any { it in selectedTagKeys }) &&
                (selectedAccountIds.isEmpty() || entry.accountId in selectedAccountIds)
        }

        // Running balance over the lines shown, oldest to newest.
        var running = 0.0
        filtered.map { entry ->
            val tx = entry.tx
            running += entry.signedDelta
            TransactionDetailRow(
                rowKey = if (entry.legKey.isEmpty()) tx.id else "${tx.id}_${entry.legKey}",
                tx = tx,
                tagDisplayName = entry.tagDisplayName,
                isUntagged = entry.isUntagged,
                signedDelta = entry.signedDelta,
                isDirectionalTransfer = true,
                accumulatedBalance = running,
                accountId = entry.accountId,
                accountLabel = when (entry.legKey) {
                    "out" -> "${bundle.accountName(entry.accountId)} · to ${bundle.accountName(entry.counterpartAccountId)}"
                    "in" -> "${bundle.accountName(entry.accountId)} · from ${bundle.accountName(entry.counterpartAccountId)}"
                    else -> null
                }
            )
        }
    }

    // Group rows by the chosen levels, in the chosen display order (Latest -> Oldest by default).
    val groupTree = remember(chronologicalRows, newestFirst, groupLevels, bundle.accounts, bundle.categories) {
        val groupable = chronologicalRows.mapIndexed { idx, row ->
            GroupableRow(
                row = row,
                tx = row.tx,
                tagDisplayName = row.tagDisplayName,
                signedDelta = row.signedDelta,
                isNonDirectionalTransfer = row.tx.txType() == TransactionType.TRANSFER && !row.isDirectionalTransfer,
                accumulated = row.accumulatedBalance,
                chronoIndex = idx,
                accountName = row.accountId?.let { bundle.accountName(it) }
            )
        }
        val ordered = if (newestFirst) groupable.asReversed() else groupable
        buildDetailGroupTree(ordered, groupLevels, bundle)
    }
    val displayRows = remember(chronologicalRows, newestFirst) {
        if (newestFirst) chronologicalRows.asReversed() else chronologicalRows
    }
    val topGroupKeys = remember(groupTree) { groupTree.map { it.key } }

    // Open the only group straight away so its entries are visible.
    LaunchedEffect(topGroupKeys, datePreset) {
        if (topGroupKeys.size == 1) expandedTopKeys = setOf(topGroupKeys.first())
    }

    val listItems = remember(groupTree, expandedTopKeys, collapsedInnerKeys) {
        flattenDetailTree(groupTree, expandedTopKeys, collapsedInnerKeys) { it.rowKey }
    }

    val allMonthsExpanded = topGroupKeys.isNotEmpty() && topGroupKeys.all { it in expandedTopKeys }
    val rowFields = remember(selectedFields, groupLevels) { fieldsUnderGrouping(selectedFields, groupLevels) }
    val showRowDate = DetailGroupLevel.DATE !in groupLevels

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
        selectedAccountIds.isNotEmpty() ||
        selectedFields != DEFAULT_TRANSACTION_DETAIL_FIELDS ||
        groupLevels != DetailGroupLevel.DEFAULT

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
        // Shared by group headings and entry rows so their Total / amount and Cumulative columns line up.
        val valueColWidth = (contentWidth * 0.24f).coerceIn(88.dp, 124.dp)
        val accColWidth = (contentWidth * 0.20f).coerceIn(74.dp, 104.dp)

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
                        icon = Icons.Filled.AccountTree,
                        label = "Group: " + DetailGroupLevel.patternLabel(groupLevels),
                        active = groupLevels != DetailGroupLevel.DEFAULT,
                        accentColor = LedgerAccent,
                        showDropdownChevron = true,
                        onClick = { showGroupingDialog = true },
                        modifier = Modifier.testTag("tx_details_grouping_chip")
                    )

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

                    // Account drop-down: pick one or more accounts to see their running balance.
                    Box {
                        val accountChipLabel = when (selectedAccountIds.size) {
                            0 -> "Account: All"
                            1 -> "Account: " + bundle.accountName(selectedAccountIds.first())
                            else -> "Accounts (${selectedAccountIds.size})"
                        }
                        ReportFilterPill(
                            icon = Icons.Filled.AccountBalanceWallet,
                            label = accountChipLabel,
                            active = selectedAccountIds.isNotEmpty(),
                            accentColor = LedgerAccent,
                            showDropdownChevron = true,
                            onClick = { accountMenuOpen = true },
                            modifier = Modifier.testTag("tx_details_account_filter_chip")
                        )
                        DropdownMenu(
                            expanded = accountMenuOpen,
                            onDismissRequest = { accountMenuOpen = false },
                            containerColor = LedgerSurfaceElevated
                        ) {
                            DropdownMenuItem(
                                text = { Text("All accounts", color = LedgerTextPrimary) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (selectedAccountIds.isEmpty()) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                        contentDescription = null,
                                        tint = if (selectedAccountIds.isEmpty()) LedgerAccent else LedgerTextMuted
                                    )
                                },
                                onClick = {
                                    selectedAccountIds = emptySet()
                                    accountMenuOpen = false
                                }
                            )
                            HorizontalDivider(color = LedgerDivider)
                            bundle.activeAccounts.forEach { acc ->
                                val checked = acc.id in selectedAccountIds
                                DropdownMenuItem(
                                    text = { Text(acc.name, color = LedgerTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                            contentDescription = null,
                                            tint = if (checked) LedgerAccent else LedgerTextMuted
                                        )
                                    },
                                    onClick = {
                                        selectedAccountIds = if (checked) selectedAccountIds - acc.id else selectedAccountIds + acc.id
                                    }
                                )
                            }
                        }
                    }

                    ReportFilterPill(
                        icon = Icons.Filled.SwapVert,
                        label = if (newestFirst) "Latest" else "Oldest",
                        active = !newestFirst,
                        accentColor = LedgerAmber,
                        showDropdownChevron = false,
                        onClick = { newestFirst = !newestFirst },
                        modifier = Modifier.testTag("tag_report_sort_toggle")
                    )

                    if (topGroupKeys.isNotEmpty()) {
                        ReportFilterPill(
                            icon = if (allMonthsExpanded) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore,
                            label = if (allMonthsExpanded) "Collapse All" else "Expand All",
                            active = allMonthsExpanded,
                            accentColor = LedgerBlue,
                            showDropdownChevron = false,
                            onClick = {
                                if (allMonthsExpanded) {
                                    expandedTopKeys = emptySet()
                                } else {
                                    expandedTopKeys = topGroupKeys.toSet()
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
                                selectedAccountIds = emptySet()
                                selectedFields = DEFAULT_TRANSACTION_DETAIL_FIELDS
                                groupLevels = DetailGroupLevel.DEFAULT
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

                // 3-Column Summary card: Inflow | Outflow | Accumulated (in L)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(LedgerAccent.copy(alpha = 0.16f), LedgerSurface)
                            )
                        )
                        .border(1.dp, LedgerBorder.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(vertical = 14.dp, horizontal = 8.dp),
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

                // Column Header Strip aligned with the currently ticked fields
                if (false && chronologicalRows.isNotEmpty()) {
                    DetailDateColumnHeader(
                        entryCount = chronologicalRows.size,
                        selectedFields = rowFields,
                        valueColWidth = valueColWidth,
                        accColWidth = accColWidth
                    )
                }
            }

            if (chronologicalRows.isEmpty()) {
                val hasDataFilter = datePreset != TagReportDatePreset.ALL || selectedTagKeys.isNotEmpty() || selectedAccountIds.isNotEmpty()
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
                                    selectedAccountIds = emptySet()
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
                    if (groupLevels.isEmpty()) {
                        items(
                            items = displayRows,
                            key = { it.rowKey },
                            contentType = { "detail_tx_row" }
                        ) { row ->
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 760.dp)
                                    .fillMaxWidth()
                                    .animateItem()
                            ) {
                                DetailMainStyleRow(
                                    row = row,
                                    bundle = bundle,
                                    symbol = symbol,
                                    selectedFields = rowFields,
                                    showCumulative = TransactionDetailField.ACCUMULATED in selectedFields,
                                    valueColWidth = valueColWidth,
                                    accColWidth = accColWidth,
                                    onClick = { onEditTransaction(row.tx) }
                                )
                                HorizontalDivider(
                                    color = LedgerDivider.copy(alpha = 0.55f),
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = ListGeometry.ContentEdge)
                                )
                            }
                        }
                    } else {
                        items(
                            items = listItems,
                            key = { it.key },
                            contentType = { item ->
                                when (item) {
                                    is DetailListItem.Header -> "grp_hdr_${item.node.depth}"
                                    is DetailListItem.Leaf -> "detail_tx_row"
                                    is DetailListItem.Gap -> "grp_gap"
                                }
                            }
                        ) { item ->
                            when (item) {
                                is DetailListItem.Header -> {
                                    val node = item.node
                                    DetailGroupHeaderRow(
                                        node = node,
                                        expanded = item.expanded,
                                        showTotal = TransactionDetailField.VALUE in selectedFields,
                                        showCumulative = TransactionDetailField.ACCUMULATED in selectedFields,
                                        valueColWidth = valueColWidth,
                                        accColWidth = accColWidth,
                                        onToggle = {
                                            if (node.depth == 0) {
                                                expandedTopKeys = if (item.expanded) expandedTopKeys - node.key else expandedTopKeys + node.key
                                            } else {
                                                collapsedInnerKeys = if (item.expanded) collapsedInnerKeys + node.key else collapsedInnerKeys - node.key
                                            }
                                        },
                                        modifier = Modifier
                                            .widthIn(max = 760.dp)
                                            .fillMaxWidth()
                                            .animateItem()
                                    )
                                }
                                is DetailListItem.Leaf -> {
                                    val row = item.row
                                    val indent = detailRowIndent(item.parentDepth)
                                    Column(
                                        modifier = Modifier
                                            .widthIn(max = 760.dp)
                                            .fillMaxWidth()
                                            .animateItem()
                                    ) {
                                        DetailMainStyleRow(
                                            row = row,
                                            bundle = bundle,
                                            symbol = symbol,
                                            selectedFields = rowFields,
                                            showCumulative = TransactionDetailField.ACCUMULATED in selectedFields,
                                            valueColWidth = valueColWidth,
                                            accColWidth = accColWidth,
                                            indent = indent,
                                            onClick = { onEditTransaction(row.tx) }
                                        )
                                        HorizontalDivider(
                                            color = LedgerDivider.copy(alpha = 0.55f),
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(start = ListGeometry.ContentEdge + indent, end = ListGeometry.ContentEdge)
                                        )
                                    }
                                }
                                is DetailListItem.Gap -> {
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
    }

    if (showGroupingDialog) {
        DetailGroupingDialog(
            current = groupLevels,
            onDismiss = { showGroupingDialog = false },
            onApply = { chosen ->
                groupLevels = chosen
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

/**
 * The same row the main Transactions tab uses, plus the running cumulative value in Lakhs on the right.
 */
@Composable
private fun DetailMainStyleRow(
    row: TransactionDetailRow,
    bundle: LedgerDataBundle,
    symbol: String,
    selectedFields: Set<TransactionDetailField>,
    showCumulative: Boolean,
    valueColWidth: Dp,
    accColWidth: Dp,
    /** Extra start space so the row's text starts under its heading's name. */
    indent: Dp = 0.dp,
    onClick: () -> Unit
) {
    val mainFields = remember(selectedFields) {
        buildSet {
            selectedFields.forEach { f ->
                when (f) {
                    TransactionDetailField.VALUE -> add(com.example.data.MainTransactionField.AMOUNT)
                    TransactionDetailField.ACCUMULATED -> Unit
                    else -> runCatching { com.example.data.MainTransactionField.valueOf(f.name) }.getOrNull()?.let { add(it) }
                }
            }
            add(com.example.data.MainTransactionField.FAVORITE)
            add(com.example.data.MainTransactionField.FEE)
        }
    }
    // Same gutter, inset and column widths as the group headings above.
    TransactionRowItem(
        tx = row.tx,
        bundle = bundle,
        symbol = symbol,
        selectedFields = mainFields,
        compact = true,
        horizontalPadding = ListGeometry.Inset,
        shape = RoundedCornerShape(12.dp),
        amountColumnWidth = valueColWidth,
        showSign = false,
        tagLast = true,
        signedAmount = row.signedDelta,
        accountText = row.accountLabel ?: row.accountId?.let { bundle.accountName(it) },
        tagText = if (row.isUntagged) "" else row.tagDisplayName,
        trailing = if (showCumulative) {
            {
                Spacer(modifier = Modifier.width(DetailColumnGap))
                CumulativePill(label = "", value = row.accumulatedBalance, width = accColWidth, plain = true)
            }
        } else null,
        onClick = onClick,
        modifier = Modifier.padding(start = ListGeometry.Gutter + indent, end = ListGeometry.Gutter)
    )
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
    extraIndent: Dp = 0.dp,
    showDate: Boolean = false,
    onClick: () -> Unit
) {
    val tx = row.tx
    val dateText = remember(tx.epochDay, showDate) {
        if (showDate) "${LedgerFormatters.formatShortDate(tx.epochDay)} · ${LedgerFormatters.weekdayShort(tx.epochDay)}" else ""
    }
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
        sub.ifEmpty { catName }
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
                start = (if (isNestedUnderMonth) 22.dp else 12.dp) + extraIndent,
                end = 12.dp,
                top = 10.dp,
                bottom = 10.dp
            )
            .testTag("tag_report_row_${row.rowKey}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasAnyLeftSelected || showDate) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showValueCol || showAccCol) 8.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (showDate) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontWeight = FontWeight.Medium,
                        color = LedgerAccent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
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

                if (!hasAnyLeftContent && !showDate) {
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
            val valueText = LedgerFormatters.formatAmount(
                if (txType == TransactionType.TRANSFER && !row.isDirectionalTransfer) tx.amount else row.signedDelta
            )
            val valueFontSize = if (valueText.length > 11) 11.5.sp else 12.5.sp
            Column(
                modifier = Modifier.width(valueColWidth),
                horizontalAlignment = Alignment.End
            ) {
                com.example.ui.components.FitText(
                    text = valueText,
                    style = TabularAmountStyle.copy(fontSize = valueFontSize, fontWeight = FontWeight.Normal),
                    color = deltaColor,
                    textAlign = TextAlign.End
                )
                if (txType == TransactionType.TRANSFER && tx.feeAmount > 0.0 && row.signedDelta <= 0.0) {
                    Text(
                        text = "Fee ${LedgerFormatters.formatAmount(tx.feeAmount)}",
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
                com.example.ui.components.FitText(
                    text = accText,
                    style = TabularAmountStyle.copy(fontSize = accFontSize, fontWeight = FontWeight.Medium),
                    color = accColor,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
}
