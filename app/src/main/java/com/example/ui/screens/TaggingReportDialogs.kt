package com.example.ui.screens

import com.example.ui.theme.LedgerAccent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MainTransactionField
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.util.LedgerFormatters
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToLong

internal const val UNTAGGED_KEY = "__UNTAGGED__"

internal enum class TransactionDetailField(
    val label: String,
    val description: String,
    val isLeftColumnField: Boolean
) {
    NOTE_1("Note 1", "Primary transaction note", true),
    NOTE_2("Note 2", "Secondary note", true),
    TYPE("Type", "Income, Expense, or Transfer", true),
    ACCOUNT("Account", "Account or transfer route", true),
    CATEGORY("Category", "Category and subcategory", true),
    TAG("Tag", "Account or category tag", true),
    DESCRIPTION("Description", "Additional description notes", true),
    VALUE("Value", "Full signed transaction amount", false),
    ACCUMULATED("Accumulated", "Running cumulative balance (in L)", false)
}

internal val DEFAULT_TRANSACTION_DETAIL_FIELDS: Set<TransactionDetailField> = setOf(
    TransactionDetailField.NOTE_1,
    TransactionDetailField.NOTE_2,
    TransactionDetailField.ACCOUNT,
    TransactionDetailField.CATEGORY,
    TransactionDetailField.TAG,
    TransactionDetailField.VALUE,
    TransactionDetailField.ACCUMULATED
)

internal enum class TagReportDatePreset(val label: String) {
    ALL("All Dates"),
    THIS_MONTH("This Month"),
    LAST_MONTH("Last Month"),
    LAST_30_DAYS("Last 30 Days"),
    THIS_YEAR("This Year"),
    CUSTOM("Custom")
}

internal fun resolveDatePresetBounds(
    preset: TagReportDatePreset,
    customStart: Long,
    customEnd: Long
): Pair<Long?, Long?> {
    val today = LedgerFormatters.todayEpochDay()
    val year = LedgerFormatters.epochDayYear(today)
    val month = LedgerFormatters.epochDayMonth(today)
    return when (preset) {
        TagReportDatePreset.ALL -> null to null
        TagReportDatePreset.THIS_MONTH -> {
            val s = LedgerFormatters.calendarToEpochDay(year, month, 1)
            val e = LedgerFormatters.calendarToEpochDay(year, month, LedgerFormatters.daysInMonth(year, month))
            s to e
        }
        TagReportDatePreset.LAST_MONTH -> {
            val (py, pm) = if (month <= Calendar.JANUARY) {
                (year - 1) to Calendar.DECEMBER
            } else {
                year to (month - 1)
            }
            val s = LedgerFormatters.calendarToEpochDay(py, pm, 1)
            val e = LedgerFormatters.calendarToEpochDay(py, pm, LedgerFormatters.daysInMonth(py, pm))
            s to e
        }
        TagReportDatePreset.LAST_30_DAYS -> (today - 29L) to today
        TagReportDatePreset.THIS_YEAR -> {
            val s = LedgerFormatters.calendarToEpochDay(year, Calendar.JANUARY, 1)
            val e = LedgerFormatters.calendarToEpochDay(year, Calendar.DECEMBER, 31)
            s to e
        }
        TagReportDatePreset.CUSTOM -> {
            val s = minOf(customStart, customEnd)
            val e = maxOf(customStart, customEnd)
            s to e
        }
    }
}

internal fun formatDateChipLabel(
    preset: TagReportDatePreset,
    customStart: Long,
    customEnd: Long
): String {
    return if (preset == TagReportDatePreset.CUSTOM) {
        val s = minOf(customStart, customEnd)
        val e = maxOf(customStart, customEnd)
        LedgerFormatters.weekRangeLabel(s, e)
    } else {
        preset.label
    }
}

internal fun formatSignedLedgerAmount(value: Double, symbol: String, showPlus: Boolean): String {
    val rounded = value.roundToLong()
    val base = LedgerFormatters.formatWholeAmount(abs(value), symbol)
    // Direction is shown by colour (red = negative, blue/green = positive), never by a +/- sign.
    return base
}

@Composable
internal fun ReportFilterPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accentColor: Color,
    showDropdownChevron: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (active) accentColor.copy(alpha = 0.13f) else LedgerSurfaceElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) accentColor.copy(alpha = 0.48f) else LedgerBorder.copy(alpha = 0.65f)
        ),
        modifier = modifier.heightIn(min = 38.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) accentColor else LedgerTextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                color = if (active) accentColor else LedgerTextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (showDropdownChevron) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (active) accentColor else LedgerTextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DateRangeFilterDialog(
    currentPreset: TagReportDatePreset,
    currentCustomStart: Long,
    currentCustomEnd: Long,
    onDismiss: () -> Unit,
    onApply: (TagReportDatePreset, Long, Long) -> Unit,
    resetLabel: String? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    var draftPreset by remember(currentPreset) { mutableStateOf(currentPreset) }
    var draftStart by remember(currentCustomStart) { mutableStateOf(currentCustomStart) }
    var draftEnd by remember(currentCustomEnd) { mutableStateOf(currentCustomEnd) }
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = "Filter by Date",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TagReportDatePreset.entries.forEach { preset ->
                        val active = draftPreset == preset
                        Surface(
                            onClick = { draftPreset = preset },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) LedgerAccent.copy(alpha = 0.16f) else LedgerSurfaceElevated,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (active) LedgerAccent else LedgerBorder
                            ),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("date_preset_${preset.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                    color = if (active) LedgerAccent else LedgerTextPrimary
                                )
                            }
                        }
                    }
                }

                if (draftPreset == TagReportDatePreset.CUSTOM) {
                    HorizontalDivider(color = LedgerDivider)
                    DatePickerFieldRow(
                        label = "From Date",
                        value = LedgerFormatters.formatShortDate(draftStart),
                        onClick = { pickingStartDate = true },
                        modifier = Modifier.testTag("date_filter_from_button")
                    )
                    DatePickerFieldRow(
                        label = "To Date",
                        value = LedgerFormatters.formatShortDate(draftEnd),
                        onClick = { pickingEndDate = true },
                        modifier = Modifier.testTag("date_filter_to_button")
                    )
                }

                if (resetLabel != null && onResetToDefault != null) {
                    HorizontalDivider(color = LedgerDivider)
                    TextButton(
                        onClick = onResetToDefault,
                        modifier = Modifier
                            .align(Alignment.Start)
                            .testTag("date_filter_reset_default_button")
                    ) {
                        Text(resetLabel, color = LedgerAccent, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(draftPreset, draftStart, draftEnd) },
                colors = ButtonDefaults.buttonColors(containerColor = LedgerAccent),
                modifier = Modifier.testTag("tag_report_date_apply_button")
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

    if (pickingStartDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LedgerFormatters.epochDayToMillis(draftStart)
        )
        DatePickerDialog(
            onDismissRequest = { pickingStartDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            draftStart = millis / 86_400_000L
                            if (draftStart > draftEnd) draftEnd = draftStart
                        }
                        pickingStartDate = false
                    }
                ) { Text("OK", color = LedgerAccent) }
            },
            dismissButton = {
                TextButton(onClick = { pickingStartDate = false }) {
                    Text("Cancel", color = LedgerTextSecondary)
                }
            }
        ) {
            DatePicker(state = state)
        }
    }

    if (pickingEndDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LedgerFormatters.epochDayToMillis(draftEnd)
        )
        DatePickerDialog(
            onDismissRequest = { pickingEndDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            draftEnd = millis / 86_400_000L
                            if (draftEnd < draftStart) draftStart = draftEnd
                        }
                        pickingEndDate = false
                    }
                ) { Text("OK", color = LedgerAccent) }
            },
            dismissButton = {
                TextButton(onClick = { pickingEndDate = false }) {
                    Text("Cancel", color = LedgerTextSecondary)
                }
            }
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun DatePickerFieldRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = LedgerTextSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = LedgerTextPrimary
                )
                Icon(
                    imageVector = Icons.Filled.DateRange,
                    contentDescription = "Pick $label",
                    tint = LedgerAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun TagMultiSelectFilterDialog(
    availableTags: List<String>,
    hasUntaggedEntries: Boolean,
    entryCountsByKey: Map<String, Int>,
    initialSelectedKeys: Set<String>,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit
) {
    var draftKeys by remember(initialSelectedKeys) { mutableStateOf(initialSelectedKeys) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Filter by Tag",
                    color = LedgerTextPrimary,
                    fontWeight = FontWeight.Medium
                )
                if (draftKeys.isNotEmpty()) {
                    TextButton(
                        onClick = { draftKeys = emptySet() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Show All", color = LedgerBlue, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        text = {
            if (availableTags.isEmpty() && !hasUntaggedEntries) {
                Text(
                    text = "No tags found yet. Add a tag while recording transactions to filter by tag.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LedgerTextSecondary
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = if (draftKeys.isEmpty()) {
                            "Showing all entries (tick tags below to filter)"
                        } else {
                            "${draftKeys.size} ${if (draftKeys.size == 1) "tag" else "tags"} selected"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    availableTags.forEach { tag ->
                        val key = tag.lowercase()
                        val checked = key in draftKeys
                        val count = entryCountsByKey[key] ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    draftKeys = if (checked) draftKeys - key else draftKeys + key
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag("tag_filter_option_$key"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    draftKeys = if (isChecked) draftKeys + key else draftKeys - key
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = LedgerBlue,
                                    uncheckedColor = LedgerTextMuted
                                )
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                                color = LedgerTextPrimary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                    }
                    if (hasUntaggedEntries) {
                        HorizontalDivider(
                            color = LedgerDivider,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        val checked = UNTAGGED_KEY in draftKeys
                        val count = entryCountsByKey[UNTAGGED_KEY] ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    draftKeys = if (checked) draftKeys - UNTAGGED_KEY else draftKeys + UNTAGGED_KEY
                                }
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag("tag_filter_option_untagged"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    draftKeys = if (isChecked) draftKeys + UNTAGGED_KEY else draftKeys - UNTAGGED_KEY
                                },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = LedgerBlue,
                                    uncheckedColor = LedgerTextMuted
                                )
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Untagged",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LedgerTextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(draftKeys) },
                colors = ButtonDefaults.buttonColors(containerColor = LedgerBlue),
                modifier = Modifier.testTag("tag_report_tag_apply_button")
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

@Composable
internal fun FieldSelectionDialog(
    selectedFields: Set<TransactionDetailField>,
    onDismiss: () -> Unit,
    onApply: (Set<TransactionDetailField>) -> Unit
) {
    var draftFields by remember(selectedFields) {
        mutableStateOf(
            selectedFields.ifEmpty { DEFAULT_TRANSACTION_DETAIL_FIELDS }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Fields to Show",
                    color = LedgerTextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (draftFields.size < TransactionDetailField.entries.size) {
                        TextButton(
                            onClick = { draftFields = TransactionDetailField.entries.toSet() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("tx_details_fields_select_all")
                        ) {
                            Text("All", color = LedgerGreen, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (draftFields != DEFAULT_TRANSACTION_DETAIL_FIELDS) {
                        TextButton(
                            onClick = { draftFields = DEFAULT_TRANSACTION_DETAIL_FIELDS },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("tx_details_fields_reset")
                        ) {
                            Text("Default", color = LedgerAmber, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "${draftFields.size} of ${TransactionDetailField.entries.size} fields ticked (only ticked fields appear)",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                TransactionDetailField.entries.forEach { field ->
                    val checked = field in draftFields
                    val isLastChecked = checked && draftFields.size == 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isLastChecked) {
                                draftFields = if (checked) {
                                    if (draftFields.size > 1) draftFields - field else draftFields
                                } else {
                                    draftFields + field
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("tx_details_field_option_${field.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !isLastChecked,
                            onCheckedChange = { isChecked ->
                                draftFields = if (isChecked) {
                                    draftFields + field
                                } else if (draftFields.size > 1) {
                                    draftFields - field
                                } else {
                                    draftFields
                                }
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = LedgerGreen,
                                uncheckedColor = LedgerTextMuted,
                                disabledCheckedColor = LedgerGreen.copy(alpha = 0.6f)
                            )
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                                color = LedgerTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = field.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(draftFields) },
                colors = ButtonDefaults.buttonColors(containerColor = LedgerGreen),
                modifier = Modifier.testTag("tx_details_fields_apply_button")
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

@Composable
internal fun MainTransactionFieldsDialog(
    selectedFields: Set<MainTransactionField>,
    onDismiss: () -> Unit,
    onApply: (Set<MainTransactionField>) -> Unit
) {
    var draftFields by remember(selectedFields) {
        mutableStateOf(
            selectedFields.ifEmpty { MainTransactionField.DEFAULT }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Fields to View",
                    color = LedgerTextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (draftFields.size < MainTransactionField.entries.size) {
                        TextButton(
                            onClick = { draftFields = MainTransactionField.entries.toSet() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("main_tx_fields_select_all")
                        ) {
                            Text("All", color = LedgerGreen, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (draftFields != MainTransactionField.DEFAULT) {
                        TextButton(
                            onClick = { draftFields = MainTransactionField.DEFAULT },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("main_tx_fields_reset")
                        ) {
                            Text("Default", color = LedgerAmber, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "${draftFields.size} of ${MainTransactionField.entries.size} fields ticked (only ticked fields appear)",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                MainTransactionField.entries.forEach { field ->
                    val checked = field in draftFields
                    val isLastChecked = checked && draftFields.size == 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !isLastChecked) {
                                draftFields = if (checked) {
                                    if (draftFields.size > 1) draftFields - field else draftFields
                                } else {
                                    draftFields + field
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("main_tx_field_option_${field.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !isLastChecked,
                            onCheckedChange = { isChecked ->
                                draftFields = if (isChecked) {
                                    draftFields + field
                                } else if (draftFields.size > 1) {
                                    draftFields - field
                                } else {
                                    draftFields
                                }
                            },
                            colors = CheckboxDefaults.colors(
                                checkedColor = LedgerGreen,
                                uncheckedColor = LedgerTextMuted,
                                disabledCheckedColor = LedgerGreen.copy(alpha = 0.6f)
                            )
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                                color = LedgerTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = field.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(draftFields) },
                colors = ButtonDefaults.buttonColors(containerColor = LedgerGreen),
                modifier = Modifier.testTag("main_tx_fields_apply_button")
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
