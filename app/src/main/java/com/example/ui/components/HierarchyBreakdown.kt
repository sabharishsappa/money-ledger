package com.example.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.LedgerFormatters

/** One row of a Main group → Sub group → Ledger breakdown. */
@Immutable
data class HierarchyNode(
    val id: String,
    val name: String,
    val amount: Double,
    val amountColor: Color,
    val subtitle: String? = null,
    val accent: Color? = null,
    val children: List<HierarchyNode> = emptyList()
)

private val IdSetSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })

/**
 * A card that shows a three-level breakdown (Main group → Sub group → Ledger) where every level can be
 * expanded or collapsed, plus an Expand all / Collapse all switch. Main groups start expanded, sub groups
 * start collapsed. Amounts show no +/- sign: colour shows direction.
 */
@Composable
fun HierarchyBreakdownCard(
    title: String,
    roots: List<HierarchyNode>,
    symbol: String,
    modifier: Modifier = Modifier,
    onLedgerClick: ((HierarchyNode) -> Unit)? = null
) {
    val allParentIds = remember(roots) {
        buildList {
            roots.forEach { r ->
                if (r.children.isNotEmpty()) add(r.id)
                r.children.forEach { c -> if (c.children.isNotEmpty()) add(c.id) }
            }
        }.toSet()
    }
    var collapsedRoots by rememberSaveable(stateSaver = IdSetSaver) { mutableStateOf(setOf<String>()) }
    var expandedSubs by rememberSaveable(stateSaver = IdSetSaver) { mutableStateOf(setOf<String>()) }
    val subIds = remember(roots) { roots.flatMap { r -> r.children.filter { it.children.isNotEmpty() }.map { it.id } }.toSet() }
    val allExpanded = collapsedRoots.isEmpty() && expandedSubs.containsAll(subIds)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = LedgerTextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (allParentIds.isNotEmpty()) {
                    TextButton(onClick = {
                        if (allExpanded) {
                            expandedSubs = emptySet()
                        } else {
                            collapsedRoots = emptySet()
                            expandedSubs = subIds
                        }
                    }) {
                        Text(
                            text = if (allExpanded) "Collapse all" else "Expand all",
                            style = MaterialTheme.typography.labelMedium,
                            color = LedgerTextSecondary
                        )
                    }
                }
            }
            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.7f))
            roots.forEachIndexed { idx, root ->
                val rootOpen = root.id !in collapsedRoots
                HierarchyRow(
                    node = root,
                    depth = 0,
                    expanded = rootOpen,
                    symbol = symbol,
                    onClick = if (root.children.isNotEmpty()) {
                        { collapsedRoots = if (rootOpen) collapsedRoots + root.id else collapsedRoots - root.id }
                    } else null
                )
                AnimatedVisibility(
                    visible = rootOpen && root.children.isNotEmpty(),
                    enter = LedgerMotion.expandEnter(),
                    exit = LedgerMotion.shrinkExit()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        root.children.forEach { sub ->
                            val subOpen = sub.id in expandedSubs
                            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.45f), thickness = 0.5.dp)
                            HierarchyRow(
                                node = sub,
                                depth = 1,
                                expanded = subOpen,
                                symbol = symbol,
                                onClick = if (sub.children.isNotEmpty()) {
                                    { expandedSubs = if (subOpen) expandedSubs - sub.id else expandedSubs + sub.id }
                                } else onLedgerClick?.let { cb -> { cb(sub) } }
                            )
                            AnimatedVisibility(
                                visible = subOpen && sub.children.isNotEmpty(),
                                enter = LedgerMotion.expandEnter(),
                                exit = LedgerMotion.shrinkExit()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    sub.children.forEach { leaf ->
                                        HorizontalDivider(color = LedgerDivider.copy(alpha = 0.3f), thickness = 0.5.dp)
                                        HierarchyRow(
                                            node = leaf,
                                            depth = 2,
                                            expanded = false,
                                            symbol = symbol,
                                            onClick = onLedgerClick?.let { cb -> { cb(leaf) } }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (idx < roots.lastIndex) HorizontalDivider(color = LedgerDivider, thickness = 0.75.dp)
            }
        }
    }
}

@Composable
private fun HierarchyRow(
    node: HierarchyNode,
    depth: Int,
    expanded: Boolean,
    symbol: String,
    onClick: (() -> Unit)?
) {
    val hasChildren = node.children.isNotEmpty()
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = LedgerMotion.microTween(),
        label = "hier_chevron_${node.id}"
    )
    val bg = when (depth) {
        0 -> LedgerSurfaceElevated
        1 -> LedgerSurface
        else -> LedgerSurface.copy(alpha = 0.6f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (depth == 0) 50.dp else 44.dp)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = (10 + depth * 18).dp, end = 14.dp, top = 8.dp, bottom = 8.dp)
            .testTag("hierarchy_row_${node.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            depth == 0 -> Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(node.accent ?: node.amountColor)
            )
            depth == 2 -> Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background((node.accent ?: LedgerTextMuted).copy(alpha = 0.7f))
            )
            else -> Unit
        }
        if (hasChildren) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse ${node.name}" else "Expand ${node.name}",
                tint = LedgerTextSecondary,
                modifier = Modifier
                    .padding(start = if (depth == 0) 6.dp else 0.dp)
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevron }
            )
        } else if (depth < 2) {
            Spacer(modifier = Modifier.width(if (depth == 0) 26.dp else 20.dp))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 8.dp)
        ) {
            Text(
                text = node.name,
                style = when (depth) {
                    0 -> MaterialTheme.typography.titleSmall
                    1 -> MaterialTheme.typography.bodyMedium
                    else -> MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp)
                },
                fontWeight = if (depth == 0) FontWeight.Medium else FontWeight.Normal,
                color = if (depth == 2) LedgerTextSecondary else LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!node.subtitle.isNullOrBlank()) {
                Text(
                    text = node.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        com.example.ui.components.FitText(
            text = LedgerFormatters.formatWholeAmount(node.amount, symbol),
            style = TabularAmountStyle.copy(
                fontSize = if (depth == 0) 14.sp else 13.sp,
                fontWeight = if (depth == 0) FontWeight.Medium else FontWeight.Normal
            ),
            color = node.amountColor,
            textAlign = androidx.compose.ui.text.style.TextAlign.Start
        )
    }
}
