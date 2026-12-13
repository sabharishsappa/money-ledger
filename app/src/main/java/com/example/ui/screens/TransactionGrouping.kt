package com.example.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.theme.LedgerAccent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.theme.LedgerAmber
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
import com.example.viewmodel.TxGroupLevel
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToLong

@Immutable
data class TxGroupNode(
    val nodeKey: String,
    val level: TxGroupLevel,
    val depth: Int,
    val label: String,
    val epochDay: Long? = null,
    val isBlankNote: Boolean = false,
    val entryCount: Int,
    val totalIncome: Double,
    val totalExpense: Double,
    val totalTransfer: Double,
    val children: List<TxGroupNode> = emptyList(),
    val transactions: List<LedgerTransaction> = emptyList()
)

sealed interface TxTreeListItem {
    val itemKey: String
    val contentType: String

    data class Header(
        val node: TxGroupNode,
        val isExpanded: Boolean
    ) : TxTreeListItem {
        override val itemKey: String = "hdr_${node.nodeKey}"
        override val contentType: String = "grp_hdr_${node.depth}"
    }

    data class LeafTx(
        val parentKey: String,
        val tx: LedgerTransaction
    ) : TxTreeListItem {
        override val itemKey: String = "tx_${parentKey}_${tx.id}"
        override val contentType: String = "tx_leaf_row"
    }

    data class TopLevelGap(
        val nodeKey: String
    ) : TxTreeListItem {
        override val itemKey: String = "gap_$nodeKey"
        override val contentType: String = "grp_gap"
    }
}

fun buildTransactionGroupTree(
    transactions: List<LedgerTransaction>,
    order: List<TxGroupLevel>
): List<TxGroupNode> {
    if (transactions.isEmpty()) return emptyList()
    val effectiveOrder = if (order.size == TxGroupLevel.entries.size) order else TxGroupLevel.DEFAULT_ORDER
    return buildLevelNodes(
        transactions = transactions,
        order = effectiveOrder,
        depth = 0,
        parentKey = effectiveOrder.joinToString("_") { it.name }
    )
}

private data class GroupBucketMeta(
    val localKey: String,
    val label: String,
    val epochDay: Long? = null,
    val isBlankNote: Boolean = false,
    val numericSortDesc: Long = 0L,
    val textSortAsc: String = ""
)

private fun buildLevelNodes(
    transactions: List<LedgerTransaction>,
    order: List<TxGroupLevel>,
    depth: Int,
    parentKey: String
): List<TxGroupNode> {
    val level = order[depth]
    val buckets = LinkedHashMap<String, Pair<GroupBucketMeta, MutableList<LedgerTransaction>>>()

    transactions.forEach { tx ->
        val meta = when (level) {
            TxGroupLevel.MONTH -> {
                val y = LedgerFormatters.epochDayYear(tx.epochDay)
                val m = LedgerFormatters.epochDayMonth(tx.epochDay)
                val ymKey = y * 12L + m
                GroupBucketMeta(
                    localKey = "M_${y}_$m",
                    label = LedgerFormatters.formatMonthYear(y, m),
                    numericSortDesc = ymKey
                )
            }

            TxGroupLevel.DATE -> {
                GroupBucketMeta(
                    localKey = "D_${tx.epochDay}",
                    label = LedgerFormatters.formatShortDate(tx.epochDay),
                    epochDay = tx.epochDay,
                    numericSortDesc = tx.epochDay
                )
            }

            TxGroupLevel.NOTE_1 -> {
                val clean = tx.note.trim()
                if (clean.isEmpty()) {
                    GroupBucketMeta(
                        localKey = "N___blank__",
                        label = "No Note",
                        isBlankNote = true,
                        textSortAsc = "\uFFFF"
                    )
                } else {
                    val lower = clean.lowercase(Locale.US)
                    GroupBucketMeta(
                        localKey = "N_$lower",
                        label = clean,
                        isBlankNote = false,
                        textSortAsc = lower
                    )
                }
            }
        }
        val entry = buckets.getOrPut(meta.localKey) { meta to mutableListOf() }
        entry.second.add(tx)
    }

    val sortedBuckets = when (level) {
        TxGroupLevel.MONTH, TxGroupLevel.DATE ->
            buckets.values.sortedByDescending { it.first.numericSortDesc }
        TxGroupLevel.NOTE_1 ->
            buckets.values.sortedWith(
                compareBy<Pair<GroupBucketMeta, MutableList<LedgerTransaction>>> { it.first.isBlankNote }
                    .thenBy { it.first.textSortAsc }
            )
    }

    return sortedBuckets.map { (meta, groupTxs) ->
        var inc = 0.0
        var exp = 0.0
        var xfer = 0.0
        groupTxs.forEach { tx ->
            when (tx.txType()) {
                TransactionType.INCOME -> inc += tx.amount
                TransactionType.EXPENSE -> exp += tx.amount
                TransactionType.TRANSFER -> xfer += tx.amount
            }
        }

        val fullKey = "$parentKey/${meta.localKey}"
        val isLastLevel = depth == order.lastIndex
        TxGroupNode(
            nodeKey = fullKey,
            level = level,
            depth = depth,
            label = meta.label,
            epochDay = meta.epochDay,
            isBlankNote = meta.isBlankNote,
            entryCount = groupTxs.size,
            totalIncome = inc,
            totalExpense = exp,
            totalTransfer = xfer,
            children = if (isLastLevel) emptyList() else buildLevelNodes(groupTxs, order, depth + 1, fullKey),
            transactions = if (isLastLevel) groupTxs else emptyList()
        )
    }
}

fun collectAllGroupKeys(nodes: List<TxGroupNode>): Set<String> {
    val keys = HashSet<String>()
    fun walk(list: List<TxGroupNode>) {
        list.forEach { node ->
            keys.add(node.nodeKey)
            if (node.children.isNotEmpty()) walk(node.children)
        }
    }
    walk(nodes)
    return keys
}

fun flattenVisibleGroupTree(
    roots: List<TxGroupNode>,
    collapsedKeys: Set<String>
): List<TxTreeListItem> {
    val out = ArrayList<TxTreeListItem>(roots.size * 6)
    fun walk(node: TxGroupNode) {
        val isExpanded = node.nodeKey !in collapsedKeys
        out.add(TxTreeListItem.Header(node = node, isExpanded = isExpanded))
        if (isExpanded) {
            if (node.children.isNotEmpty()) {
                node.children.forEach { child -> walk(child) }
            } else {
                node.transactions.forEach { tx ->
                    out.add(TxTreeListItem.LeafTx(parentKey = node.nodeKey, tx = tx))
                }
            }
        }
    }
    roots.forEach { root ->
        walk(root)
        out.add(TxTreeListItem.TopLevelGap(root.nodeKey))
    }
    return out
}

@Composable
fun TransactionGroupingBar(
    groupOrder: List<TxGroupLevel>,
    hasEntries: Boolean,
    allCollapsed: Boolean,
    onOpenPatternDialog: () -> Unit,
    onShuffle: () -> Unit,
    onToggleExpandCollapseAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCustomOrder = groupOrder != TxGroupLevel.DEFAULT_ORDER
    val patternText = remember(groupOrder) {
        groupOrder.joinToString(" › ") { it.label }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(LedgerSurface),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pattern Pill: shows current 3-step order; tap to reorder
            Surface(
                onClick = onOpenPatternDialog,
                shape = RoundedCornerShape(10.dp),
                color = if (isCustomOrder) LedgerBlue.copy(alpha = 0.12f) else LedgerSurfaceElevated,
                border = BorderStroke(
                    1.dp,
                    if (isCustomOrder) LedgerBlue.copy(alpha = 0.45f) else LedgerBorder.copy(alpha = 0.72f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp)
                    .testTag("tx_group_pattern_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountTree,
                        contentDescription = "Grouping order",
                        tint = if (isCustomOrder) LedgerBlue else LedgerTextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Group: $patternText",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                        fontWeight = if (isCustomOrder) FontWeight.Medium else FontWeight.Normal,
                        color = if (isCustomOrder) LedgerBlue else LedgerTextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 1-Tap Shuffle Pattern Button
            Surface(
                onClick = onShuffle,
                shape = RoundedCornerShape(10.dp),
                color = LedgerSurfaceElevated,
                border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.72f)),
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .testTag("tx_group_shuffle_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Shuffle grouping pattern",
                        tint = LedgerCoral,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Shuffle",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Expand / Collapse All Toggle
            if (hasEntries) {
                Surface(
                    onClick = onToggleExpandCollapseAll,
                    shape = RoundedCornerShape(10.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("tx_group_expand_collapse_all_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (allCollapsed) Icons.Filled.UnfoldMore else Icons.Filled.UnfoldLess,
                            contentDescription = if (allCollapsed) "Expand all groups" else "Collapse all groups",
                            tint = LedgerTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionGroupingHeaderRow(
    node: TxGroupNode,
    symbol: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = LedgerMotion.microTween(),
        label = "tx_grp_chevron_${node.nodeKey}"
    )

    val rowBg = when (node.depth) {
        0 -> if (expanded) LedgerSurface else LedgerSurface
        1 -> LedgerSurfaceElevated.copy(alpha = 0.65f)
        else -> LedgerSurfaceElevated.copy(alpha = 0.34f)
    }
    val startPad = when (node.depth) {
        0 -> 12.dp
        1 -> 22.dp
        else -> 32.dp
    }
    val railWidth = if (node.depth == 0) 3.dp else 2.dp
    val railHeight = when (node.depth) {
        0 -> 26.dp
        1 -> 20.dp
        else -> 16.dp
    }
    val railColor = when (node.depth) {
        0 -> if (expanded) LedgerCoral else LedgerBorder
        1 -> if (expanded) LedgerBlue.copy(alpha = 0.75f) else LedgerBorder.copy(alpha = 0.7f)
        else -> if (expanded) LedgerAmber.copy(alpha = 0.8f) else LedgerBorder.copy(alpha = 0.6f)
    }
    val chevronTint = when (node.depth) {
        0 -> if (expanded) LedgerCoral else LedgerTextSecondary
        1 -> if (expanded) LedgerBlue else LedgerTextMuted
        else -> if (expanded) LedgerAmber else LedgerTextMuted
    }
    val minHeight = when (node.depth) {
        0 -> 52.dp
        1 -> 46.dp
        else -> 42.dp
    }
    val verticalPad = when (node.depth) {
        0 -> 9.dp
        1 -> 7.dp
        else -> 6.dp
    }

    val hasIncome = node.totalIncome.roundToLong() > 0L
    val hasExpense = node.totalExpense.roundToLong() > 0L
    val hasTransfer = node.totalTransfer.roundToLong() > 0L
    val entryWord = if (node.entryCount == 1) "entry" else "entries"

    Column(modifier = modifier.background(rowBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clickable(onClick = onToggle)
                .padding(start = startPad, end = 12.dp, top = verticalPad, bottom = verticalPad)
                .testTag("tx_group_header_${node.depth}_${node.level.name.lowercase()}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(railWidth)
                    .height(railHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(railColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse ${node.label}" else "Expand ${node.label}",
                tint = chevronTint,
                modifier = Modifier
                    .size(if (node.depth == 0) 20.dp else 18.dp)
                    .graphicsLayer { rotationZ = chevronRotation }
            )
            Spacer(modifier = Modifier.width(5.dp))

            // Dimension-specific title
            if (node.level == TxGroupLevel.DATE && node.epochDay != null) {
                val dayNum = remember(node.epochDay) { LedgerFormatters.dayOfMonthPadded(node.epochDay) }
                val weekday = remember(node.epochDay) { LedgerFormatters.weekdayShort(node.epochDay) }
                val monthYear = remember(node.epochDay) { LedgerFormatters.monthYearDot(node.epochDay) }
                val dow = remember(node.epochDay) { LedgerFormatters.dayOfWeekIndex(node.epochDay) }
                val badgeBg = when (dow) {
                    Calendar.SATURDAY -> LedgerBlue
                    Calendar.SUNDAY -> LedgerCoral
                    else -> LedgerSurfaceHighlight
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dayNum,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (node.depth == 0) 16.sp else 14.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.width(5.dp))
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
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "$monthYear • ${node.entryCount}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = node.label,
                        style = when (node.depth) {
                            0 -> MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp)
                            1 -> MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp)
                            else -> MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp)
                        },
                        fontWeight = FontWeight.Medium,
                        color = if (node.isBlankNote) LedgerTextMuted else LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${node.entryCount} $entryWord",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Right-aligned group totals (tabular whole currency amounts)
            if (hasIncome || hasExpense) {
                val amountSize = if (node.depth == 0) 12.sp else 11.5.sp
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    if (hasIncome) {
                        com.example.ui.components.FitText(
                            text = LedgerFormatters.formatWholeAmount(node.totalIncome, symbol),
                            style = TabularAmountStyle.copy(fontSize = amountSize, fontWeight = FontWeight.Medium),
                            color = LedgerBlue,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Start
                        )
                    }
                    if (hasExpense) {
                        com.example.ui.components.FitText(
                            text = LedgerFormatters.formatWholeAmount(node.totalExpense, symbol),
                            style = TabularAmountStyle.copy(fontSize = amountSize, fontWeight = FontWeight.Medium),
                            color = LedgerCoral,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Start
                        )
                    }
                }
            } else if (hasTransfer) {
                com.example.ui.components.FitText(
                    text = LedgerFormatters.formatWholeAmount(node.totalTransfer, symbol),
                    style = TabularAmountStyle.copy(
                        fontSize = if (node.depth == 0) 12.sp else 11.5.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = LedgerTextSecondary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start
                )
            }
        }
        HorizontalDivider(
            color = LedgerDivider.copy(alpha = if (node.depth == 0) 0.8f else 0.55f),
            thickness = if (node.depth == 0) 0.75.dp else 0.5.dp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupingPatternDialog(
    currentOrder: List<TxGroupLevel>,
    onDismiss: () -> Unit,
    onApply: (List<TxGroupLevel>) -> Unit
) {
    var workingOrder by remember(currentOrder) {
        mutableStateOf(
            if (currentOrder.size == TxGroupLevel.entries.size) currentOrder else TxGroupLevel.DEFAULT_ORDER
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = "3-Step Grouping Pattern",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Arrange the 3 grouping steps or tap Shuffle to switch the hierarchy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary
                )

                // Reorderable 3-step cards (Step 1, Step 2, Step 3)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    workingOrder.forEachIndexed { index, level ->
                        val stepAccent = when (index) {
                            0 -> LedgerCoral
                            1 -> LedgerBlue
                            else -> LedgerAmber
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = LedgerSurfaceElevated,
                            border = BorderStroke(1.dp, LedgerBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(stepAccent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = stepAccent
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = level.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = LedgerTextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val copy = workingOrder.toMutableList()
                                            val tmp = copy[index - 1]
                                            copy[index - 1] = copy[index]
                                            copy[index] = tmp
                                            workingOrder = copy
                                        }
                                    },
                                    enabled = index > 0,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("tx_group_move_up_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowUp,
                                        contentDescription = "Move ${level.label} up",
                                        tint = if (index > 0) LedgerTextPrimary else LedgerTextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (index < workingOrder.lastIndex) {
                                            val copy = workingOrder.toMutableList()
                                            val tmp = copy[index + 1]
                                            copy[index + 1] = copy[index]
                                            copy[index] = tmp
                                            workingOrder = copy
                                        }
                                    },
                                    enabled = index < workingOrder.lastIndex,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("tx_group_move_down_$index")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowDown,
                                        contentDescription = "Move ${level.label} down",
                                        tint = if (index < workingOrder.lastIndex) LedgerTextPrimary else LedgerTextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Shuffle & Reset row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { workingOrder = TxGroupLevel.nextShuffledOrder(workingOrder) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, LedgerCoral.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerCoral),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("tx_group_dialog_shuffle_button")
                    ) {
                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Shuffle", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { workingOrder = TxGroupLevel.DEFAULT_ORDER },
                        enabled = workingOrder != TxGroupLevel.DEFAULT_ORDER,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, LedgerBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerTextSecondary),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("tx_group_dialog_reset_button")
                    ) {
                        Text("Default", style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Quick Pick All 6 Patterns
                Text(
                    text = "Quick patterns",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TxGroupLevel.ALL_PATTERNS.forEach { pattern ->
                        val selected = pattern == workingOrder
                        Surface(
                            onClick = { workingOrder = pattern },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) LedgerCoral.copy(alpha = 0.14f) else LedgerSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) LedgerCoral.copy(alpha = 0.65f) else LedgerBorder.copy(alpha = 0.65f)
                            )
                        ) {
                            Text(
                                text = pattern.joinToString(" › ") { it.label },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) LedgerCoral else LedgerTextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(workingOrder) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = LedgerAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("tx_group_dialog_apply_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextMuted)
            }
        }
    )
}
