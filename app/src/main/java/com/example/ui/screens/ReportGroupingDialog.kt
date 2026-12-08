package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary

/**
 * Lets the person choose the grouping order for the Transactions report:
 * reorder up to three levels, add or remove a level, or pick a quick pattern.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportGroupingDialog(
    currentOrder: List<ReportGroupLevel>,
    onDismiss: () -> Unit,
    onApply: (List<ReportGroupLevel>) -> Unit
) {
    var working by remember(currentOrder) {
        mutableStateOf(ReportGroupLevel.normalize(currentOrder).ifEmpty { ReportGroupLevel.DEFAULT_ORDER })
    }
    val unused = ReportGroupLevel.entries.filter { it !in working }
    val canAdd = working.size < ReportGroupLevel.MAX_LEVELS

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Grouping Order", color = LedgerTextPrimary, fontWeight = FontWeight.Medium)
                if (working != ReportGroupLevel.DEFAULT_ORDER) {
                    TextButton(
                        onClick = { working = ReportGroupLevel.DEFAULT_ORDER },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("report_grouping_default")
                    ) {
                        Text("Default", color = LedgerAmber, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Transactions are grouped by level 1 first, then level 2 inside it, and so on (up to ${ReportGroupLevel.MAX_LEVELS} levels).",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    working.forEachIndexed { index, level ->
                        val accent = when (index) {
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
                                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = accent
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
                                    onClick = { working = working.swapped(index, index - 1) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(34.dp).testTag("report_grouping_up_$index")
                                ) {
                                    Icon(
                                        Icons.Filled.KeyboardArrowUp,
                                        contentDescription = "Move ${level.label} up",
                                        tint = if (index > 0) LedgerTextPrimary else LedgerTextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { working = working.swapped(index, index + 1) },
                                    enabled = index < working.lastIndex,
                                    modifier = Modifier.size(34.dp).testTag("report_grouping_down_$index")
                                ) {
                                    Icon(
                                        Icons.Filled.KeyboardArrowDown,
                                        contentDescription = "Move ${level.label} down",
                                        tint = if (index < working.lastIndex) LedgerTextPrimary else LedgerTextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { working = working - level },
                                    enabled = working.size > 1,
                                    modifier = Modifier.size(34.dp).testTag("report_grouping_remove_$index")
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove ${level.label}",
                                        tint = if (working.size > 1) LedgerTextSecondary else LedgerTextMuted.copy(alpha = 0.35f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                SectionLabel(if (canAdd) "Add a level" else "Add a level (remove one first, max ${ReportGroupLevel.MAX_LEVELS})")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    unused.forEach { level ->
                        GroupingChip(
                            text = level.label,
                            selected = false,
                            enabled = canAdd,
                            showAddIcon = true,
                            onClick = { working = working + level },
                            modifier = Modifier.testTag("report_grouping_add_${level.name.lowercase()}")
                        )
                    }
                }

                SectionLabel("Quick patterns")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReportGroupLevel.PRESETS.forEach { preset ->
                        GroupingChip(
                            text = ReportGroupLevel.label(preset),
                            selected = preset == working,
                            enabled = true,
                            showAddIcon = false,
                            onClick = { working = preset }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(working) },
                colors = ButtonDefaults.buttonColors(containerColor = LedgerCoral),
                modifier = Modifier.testTag("report_grouping_apply")
            ) {
                Text("Apply", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )
}

private fun <T> List<T>.swapped(a: Int, b: Int): List<T> {
    if (a !in indices || b !in indices) return this
    val copy = toMutableList()
    val tmp = copy[a]
    copy[a] = copy[b]
    copy[b] = tmp
    return copy
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = LedgerTextMuted,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun GroupingChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    showAddIcon: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) LedgerCoral.copy(alpha = 0.14f) else LedgerSurfaceElevated,
        border = BorderStroke(1.dp, if (selected) LedgerCoral.copy(alpha = 0.6f) else LedgerBorder),
        modifier = modifier.heightIn(min = 32.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showAddIcon) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    tint = if (enabled) LedgerCoral else LedgerTextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    !enabled -> LedgerTextMuted.copy(alpha = 0.5f)
                    selected -> LedgerCoral
                    else -> LedgerTextPrimary
                },
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}
