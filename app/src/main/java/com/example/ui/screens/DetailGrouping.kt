package com.example.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.example.ui.components.FitText
import com.example.ui.components.ListGeometry
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.theme.LedgerAccent
import com.example.ui.theme.LedgerAmber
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
import java.util.Locale
import kotlin.math.roundToLong

/**
 * A level the Transactions Details report can group by. [field] is the row field the level
 * already shows, so it is hidden from the rows under that level (no repeated values).
 */
internal enum class DetailGroupLevel(val label: String, val field: TransactionDetailField?) {
    MONTH("Month", null),
    DATE("Date", null),
    NOTE_1("Note 1", TransactionDetailField.NOTE_1),
    NOTE_2("Note 2", TransactionDetailField.NOTE_2),
    ACCOUNT("Account", TransactionDetailField.ACCOUNT),
    CATEGORY("Category", TransactionDetailField.CATEGORY),
    TAG("Tag", TransactionDetailField.TAG),
    TYPE("Type", TransactionDetailField.TYPE);

    val isTimeLevel: Boolean get() = this == MONTH || this == DATE

    companion object {
        const val MAX_LEVELS = 3
        val DEFAULT: List<DetailGroupLevel> = listOf(MONTH, DATE)

        val QUICK_PATTERNS: List<List<DetailGroupLevel>> = listOf(
            listOf(MONTH, DATE),
            listOf(MONTH, DATE, NOTE_1),
            listOf(MONTH, NOTE_1, DATE),
            listOf(MONTH, NOTE_1),
            listOf(NOTE_1, MONTH),
            listOf(MONTH, CATEGORY, NOTE_1),
            listOf(CATEGORY, NOTE_1),
            listOf(TAG, MONTH),
            listOf(ACCOUNT, MONTH),
            listOf(TYPE, CATEGORY)
        )

        fun encode(levels: List<DetailGroupLevel>): String =
            if (levels.isEmpty()) "NONE" else levels.joinToString(",") { it.name }

        fun decode(raw: String): List<DetailGroupLevel>? {
            if (raw == "NONE") return emptyList()
            val parsed = raw.split(',').mapNotNull { n -> entries.firstOrNull { it.name == n } }.distinct()
            return parsed.take(MAX_LEVELS).takeIf { it.isNotEmpty() }
        }

        fun patternLabel(levels: List<DetailGroupLevel>): String =
            if (levels.isEmpty()) "No grouping" else levels.joinToString(" › ") { it.label }
    }
}

/** Fields shown on the rows under a grouping: anything a group level already shows is dropped. */
internal fun fieldsUnderGrouping(
    selected: Set<TransactionDetailField>,
    levels: List<DetailGroupLevel>
): Set<TransactionDetailField> {
    val hidden = levels.mapNotNull { it.field }.toSet()
    return if (hidden.isEmpty()) selected else selected - hidden
}

@Immutable
internal data class DetailGroupNode<R>(
    val key: String,
    val level: DetailGroupLevel,
    val depth: Int,
    val label: String,
    val isBlank: Boolean,
    val entryCount: Int,
    val net: Double,
    val transferVolume: Double,
    /** Running balance after the group's chronologically latest entry (time levels only). */
    val closingAccumulated: Double?,
    val children: List<DetailGroupNode<R>>,
    val rows: List<R>
)

/** Everything the grouping needs to know about one report row. */
internal class GroupableRow<R>(
    val row: R,
    val tx: LedgerTransaction,
    val tagDisplayName: String,
    val signedDelta: Double,
    val isNonDirectionalTransfer: Boolean,
    val accumulated: Double,
    /** Position in chronological order, used to find each group's closing balance. */
    val chronoIndex: Int,
    /** The account this row moves money in or out of (one side of a transfer). */
    val accountName: String? = null
)

private class Bucket<R>(val label: String, val isBlank: Boolean, val sortText: String, val firstSeen: Int) {
    val items = ArrayList<GroupableRow<R>>()
}

/**
 * Builds the group tree. [orderedRows] must already be in display order (latest or oldest first);
 * Month and Date groups keep that order, text groups are sorted A–Z with blanks last.
 */
internal fun <R> buildDetailGroupTree(
    orderedRows: List<GroupableRow<R>>,
    levels: List<DetailGroupLevel>,
    bundle: LedgerDataBundle,
    depth: Int = 0,
    parentKey: String = "g"
): List<DetailGroupNode<R>> {
    if (depth >= levels.size || orderedRows.isEmpty()) return emptyList()
    val level = levels[depth]
    val buckets = LinkedHashMap<String, Bucket<R>>()
    orderedRows.forEachIndexed { idx, item ->
        val tx = item.tx
        val (key, label, blank) = when (level) {
            DetailGroupLevel.MONTH -> {
                val y = LedgerFormatters.epochDayYear(tx.epochDay)
                val m = LedgerFormatters.epochDayMonth(tx.epochDay)
                Triple("M${y * 12 + m}", LedgerFormatters.formatMonthYear(y, m), false)
            }
            DetailGroupLevel.DATE -> Triple(
                "D${tx.epochDay}",
                "${LedgerFormatters.formatShortDate(tx.epochDay)} · ${LedgerFormatters.weekdayShort(tx.epochDay)}",
                false
            )
            DetailGroupLevel.NOTE_1 -> textBucket(tx.note, "No Note 1")
            DetailGroupLevel.NOTE_2 -> textBucket(tx.note2, "No Note 2")
            DetailGroupLevel.ACCOUNT -> {
                val name = item.accountName ?: if (tx.txType() == TransactionType.TRANSFER) {
                    "${bundle.accountName(tx.accountId)} → ${bundle.accountName(tx.toAccountId)}"
                } else {
                    bundle.accountName(tx.accountId)
                }
                textBucket(name, "No Account")
            }
            DetailGroupLevel.CATEGORY -> {
                val text = if (tx.txType() == TransactionType.TRANSFER) {
                    "Transfers"
                } else {
                    val cat = bundle.categoryById(tx.categoryId)?.name?.trim().orEmpty()
                    val sub = tx.subcategory?.trim().orEmpty()
                    sub.ifEmpty { cat }
                }
                textBucket(text, "No Category")
            }
            DetailGroupLevel.TAG -> {
                val isUntagged = item.tagDisplayName == "Untagged"
                Triple("T_${item.tagDisplayName.lowercase(Locale.US)}", item.tagDisplayName, isUntagged)
            }
            DetailGroupLevel.TYPE -> when (tx.txType()) {
                TransactionType.INCOME -> Triple("Y0", "Income", false)
                TransactionType.EXPENSE -> Triple("Y1", "Expense", false)
                TransactionType.TRANSFER -> Triple("Y2", "Transfer", false)
            }
        }
        val bucket = buckets.getOrPut(key) {
            Bucket(label = label, isBlank = blank, sortText = if (level == DetailGroupLevel.TYPE) key else label.lowercase(Locale.US), firstSeen = idx)
        }
        bucket.items.add(item)
    }

    val sorted: List<Map.Entry<String, Bucket<R>>> = when (level) {
        DetailGroupLevel.MONTH, DetailGroupLevel.DATE -> buckets.entries.sortedBy { it.value.firstSeen }
        else -> buckets.entries.sortedWith(
            compareBy<Map.Entry<String, Bucket<R>>> { it.value.isBlank }.thenBy { it.value.sortText }
        )
    }
    val isLast = depth == levels.lastIndex
    return sorted.map { (localKey, bucket) ->
        val fullKey = "$parentKey/$localKey"
        var net = 0.0
        var xfer = 0.0
        var latest: GroupableRow<R>? = null
        bucket.items.forEach { item ->
            net += item.signedDelta
            if (item.isNonDirectionalTransfer) xfer += item.tx.amount
            if (latest == null || item.chronoIndex > latest!!.chronoIndex) latest = item
        }
        DetailGroupNode(
            key = fullKey,
            level = level,
            depth = depth,
            label = bucket.label,
            isBlank = bucket.isBlank,
            entryCount = bucket.items.size,
            net = net,
            transferVolume = xfer,
            closingAccumulated = if (level.isTimeLevel) latest?.accumulated else null,
            children = if (isLast) emptyList() else buildDetailGroupTree(bucket.items, levels, bundle, depth + 1, fullKey),
            rows = if (isLast) bucket.items.map { it.row } else emptyList()
        )
    }
}

private fun textBucket(raw: String?, blankLabel: String): Triple<String, String, Boolean> {
    val clean = raw?.trim().orEmpty()
    return if (clean.isEmpty()) {
        Triple("_blank_", blankLabel, true)
    } else {
        Triple("V_${clean.lowercase(Locale.US)}", clean, false)
    }
}

internal sealed interface DetailListItem<R> {
    val key: String

    class Header<R>(val node: DetailGroupNode<R>, val expanded: Boolean) : DetailListItem<R> {
        override val key: String = "h_${node.key}"
    }

    class Leaf<R>(
        val parentKey: String,
        val row: R,
        val rowKey: String,
        val isLastInGroup: Boolean,
        /** Depth of the heading this row sits under, so the row can start where that heading's name starts. */
        val parentDepth: Int = 0
    ) : DetailListItem<R> {
        override val key: String = "r_${parentKey}_$rowKey"
    }

    class Gap<R>(val rootKey: String) : DetailListItem<R> {
        override val key: String = "gap_$rootKey"
    }
}

/**
 * Flattens the tree into list items. Top-level groups are open when their key is in
 * [expandedTopKeys]; deeper groups are open unless their key is in [collapsedInnerKeys].
 */
internal fun <R> flattenDetailTree(
    roots: List<DetailGroupNode<R>>,
    expandedTopKeys: Set<String>,
    collapsedInnerKeys: Set<String>,
    rowKeyOf: (R) -> String
): List<DetailListItem<R>> {
    val out = ArrayList<DetailListItem<R>>()
    fun walk(node: DetailGroupNode<R>) {
        val expanded = if (node.depth == 0) node.key in expandedTopKeys else node.key !in collapsedInnerKeys
        out.add(DetailListItem.Header(node, expanded))
        if (!expanded) return
        if (node.children.isNotEmpty()) {
            node.children.forEach { walk(it) }
        } else {
            node.rows.forEachIndexed { i, r ->
                out.add(DetailListItem.Leaf(node.key, r, rowKeyOf(r), i == node.rows.lastIndex, node.depth))
            }
        }
    }
    roots.forEach { root ->
        walk(root)
        out.add(DetailListItem.Gap(root.key))
    }
    return out
}

/** Header row for one group in the Transactions Details report. */
@Composable
internal fun DetailGroupHeaderRow(
    node: DetailGroupNode<*>,
    expanded: Boolean,
    showTotal: Boolean,
    showCumulative: Boolean,
    valueColWidth: Dp,
    accColWidth: Dp,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = LedgerMotion.microTween(),
        label = "detail_group_chevron"
    )
    val depthAccent = when (node.depth) {
        0 -> LedgerAccent
        1 -> LedgerBlue
        else -> LedgerAmber
    }
    // Group headings carry the highlight (like the date strips on the Transactions tab).
    val bg = when (node.depth) {
        0 -> LedgerAccent.copy(alpha = if (expanded) 0.16f else 0.10f)
        1 -> LedgerAccent.copy(alpha = 0.07f)
        else -> LedgerSurface
    }
    val netRounded = node.net.roundToLong()
    val netColor = when {
        netRounded > 0L -> LedgerBlue
        netRounded < 0L -> LedgerCoral
        else -> LedgerTextSecondary
    }
    val entryWord = if (node.entryCount == 1) "entry" else "entries"

    // Same gutter and inset as the entry rows below, so the heading's text starts where the rows'
    // text starts and its Total / Cumulative columns sit exactly above the rows' amount / pill columns.
    Column(
        modifier = modifier
            .padding(horizontal = ListGeometry.Gutter, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (node.depth == 0) 52.dp else 44.dp)
                .clickable(onClick = onToggle)
                .padding(
                    start = ListGeometry.Inset + DetailDepthStep * node.depth,
                    end = ListGeometry.Inset,
                    top = 7.dp,
                    bottom = 7.dp
                )
                .testTag("detail_group_${node.depth}_${node.level.name.lowercase()}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse ${node.label}" else "Expand ${node.label}",
                tint = if (expanded) depthAccent else LedgerTextMuted,
                modifier = Modifier
                    .size(DetailChevronSize)
                    .graphicsLayer { rotationZ = rotation }
            )
            Spacer(modifier = Modifier.width(DetailChevronGap))
            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = depthAccent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = node.level.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, letterSpacing = 0.6.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = depthAccent,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${node.entryCount} $entryWord",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = node.label,
                    style = when (node.depth) {
                        0 -> MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp)
                        1 -> MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp)
                        else -> MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp)
                    },
                    fontWeight = if (node.depth == 0) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (node.isBlank) LedgerTextMuted else LedgerTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showTotal) {
                Column(modifier = Modifier.width(valueColWidth), horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Total",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = LedgerTextMuted,
                        maxLines = 1
                    )
                    val showXfer = netRounded == 0L && node.transferVolume.roundToLong() != 0L
                    FitText(
                        text = if (showXfer) LedgerFormatters.entryAmount(node.transferVolume) else LedgerFormatters.formatAmount(node.net),
                        style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = if (showXfer) LedgerTextSecondary else netColor
                    )
                }
            }
            if (showCumulative) {
                Spacer(modifier = Modifier.width(DetailColumnGap))
                val acc = node.closingAccumulated
                if (acc != null) {
                    CumulativePill(label = "Cumulative", value = acc, width = accColWidth, emphasised = true)
                } else {
                    Spacer(modifier = Modifier.width(accColWidth))
                }
            }
        }
        HorizontalDivider(
            color = LedgerDivider.copy(alpha = if (node.depth == 0) 0.9f else 0.55f),
            thickness = if (node.depth == 0) 0.75.dp else 0.5.dp
        )
    }
}

/** Space between the amount column and the cumulative column, in headings and rows alike. */
internal val DetailColumnGap = 6.dp

/** How much each heading level steps in. */
internal val DetailDepthStep = 12.dp
internal val DetailChevronSize = 18.dp
internal val DetailChevronGap = 6.dp

/**
 * How far an entry row's text starts in from a plain row, when it sits under a heading of [parentDepth]:
 * exactly where that heading's name starts (after its step-in and chevron), so rows read as nested.
 */
internal fun detailRowIndent(parentDepth: Int): Dp =
    DetailDepthStep * parentDepth + DetailChevronSize + DetailChevronGap

/** The running cumulative value (in Lakhs) shown at the right of Transactions Details headings and rows. */
@Composable
internal fun CumulativePill(
    label: String,
    value: Double,
    width: Dp,
    emphasised: Boolean = false,
    /** Entry rows: just the figure, no box and no label, lined up with the heading pills' figures. */
    plain: Boolean = false
) {
    val rounded = value.roundToLong()
    if (plain) {
        Box(
            modifier = Modifier.width(width).padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            FitText(
                text = LedgerFormatters.formatSignedLakhs(value),
                style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = when {
                    rounded < 0L -> LedgerCoral
                    rounded > 0L -> LedgerGreen.copy(alpha = 0.85f)
                    else -> LedgerTextSecondary
                },
                textAlign = TextAlign.End
            )
        }
        return
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (emphasised) LedgerSurfaceHighlight else LedgerSurfaceElevated,
        border = if (emphasised) BorderStroke(0.75.dp, LedgerBorder.copy(alpha = 0.6f)) else null,
        modifier = Modifier.width(width)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.End
        ) {
            if (label.isNotEmpty()) Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = LedgerTextMuted,
                maxLines = 1,
                softWrap = false
            )
            FitText(
                text = LedgerFormatters.formatSignedLakhs(value),
                style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = when {
                    rounded < 0L -> LedgerCoral
                    rounded > 0L -> LedgerGreen
                    else -> LedgerTextPrimary
                }
            )
        }
    }
}

/** Lets the person build a grouping of up to three levels, or pick a ready-made pattern. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailGroupingDialog(
    current: List<DetailGroupLevel>,
    onDismiss: () -> Unit,
    onApply: (List<DetailGroupLevel>) -> Unit
) {
    var working by remember(current) { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = { Text("Group transactions", color = LedgerTextPrimary, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Tap up to ${DetailGroupLevel.MAX_LEVELS} levels in the order you want. " +
                        "A value used for grouping is not repeated on the rows inside it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary
                )
                // Current pattern as numbered steps.
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (working.isEmpty()) {
                            Text(
                                text = "No grouping: a flat list by date",
                                style = MaterialTheme.typography.bodySmall,
                                color = LedgerTextMuted,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                working.forEachIndexed { i, level ->
                                    val accent = when (i) {
                                        0 -> LedgerAccent
                                        1 -> LedgerBlue
                                        else -> LedgerAmber
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = accent.copy(alpha = 0.15f),
                                        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = "${i + 1}  ${level.label}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = accent,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear grouping",
                                tint = LedgerTextSecondary,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { working = emptyList() }
                                    .padding(5.dp)
                            )
                        }
                    }
                }

                Text("Levels", style = MaterialTheme.typography.labelSmall, color = LedgerTextMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DetailGroupLevel.entries.forEach { level ->
                        val position = working.indexOf(level)
                        val chosen = position >= 0
                        val full = working.size >= DetailGroupLevel.MAX_LEVELS
                        Surface(
                            onClick = {
                                working = when {
                                    chosen -> working - level
                                    !full -> working + level
                                    else -> working
                                }
                            },
                            enabled = chosen || !full,
                            shape = RoundedCornerShape(10.dp),
                            color = if (chosen) LedgerAccent.copy(alpha = 0.16f) else LedgerSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (chosen) LedgerAccent.copy(alpha = 0.6f) else LedgerBorder.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.testTag("detail_group_level_${level.name.lowercase()}")
                        ) {
                            Text(
                                text = if (chosen) "${position + 1}. ${level.label}" else level.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    chosen -> LedgerAccent
                                    full -> LedgerTextMuted.copy(alpha = 0.5f)
                                    else -> LedgerTextPrimary
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Text("Quick patterns", style = MaterialTheme.typography.labelSmall, color = LedgerTextMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DetailGroupLevel.QUICK_PATTERNS.forEach { pattern ->
                        val selected = pattern == working
                        Surface(
                            onClick = { working = pattern },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) LedgerAccent.copy(alpha = 0.14f) else LedgerSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) LedgerAccent.copy(alpha = 0.6f) else LedgerBorder.copy(alpha = 0.6f)
                            )
                        ) {
                            Text(
                                text = DetailGroupLevel.patternLabel(pattern),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                color = if (selected) LedgerAccent else LedgerTextSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(working) },
                colors = ButtonDefaults.buttonColors(containerColor = LedgerAccent, contentColor = Color.White),
                modifier = Modifier.testTag("detail_group_apply")
            ) { Text("Apply") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { working = DetailGroupLevel.DEFAULT }) {
                    Text("Default", color = LedgerTextSecondary)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = LedgerTextMuted)
                }
            }
        }
    )
}
