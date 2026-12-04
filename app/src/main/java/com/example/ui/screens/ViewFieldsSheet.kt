package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.ShortText
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.MainTransactionField
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.ui.components.LedgerHaptics
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.util.TxRowDensity
import com.example.viewmodel.LedgerDataBundle
import kotlinx.coroutines.launch

private enum class FieldPreset(val label: String, val fields: Set<MainTransactionField>) {
    DEFAULT("Default", MainTransactionField.DEFAULT),
    MINIMAL("Minimal", MainTransactionField.MINIMAL),
    DETAILED("Everything", MainTransactionField.DETAILED)
}

private fun MainTransactionField.icon(): ImageVector = when (this) {
    MainTransactionField.TYPE -> Icons.Filled.SwapHoriz
    MainTransactionField.NOTE_1 -> Icons.Filled.ShortText
    MainTransactionField.NOTE_2 -> Icons.Filled.Notes
    MainTransactionField.ACCOUNT -> Icons.Filled.AccountBalanceWallet
    MainTransactionField.CATEGORY -> Icons.Filled.Category
    MainTransactionField.TAG -> Icons.Filled.LocalOffer
    MainTransactionField.DESCRIPTION -> Icons.Filled.Description
    MainTransactionField.AMOUNT -> Icons.Filled.AttachMoney
    MainTransactionField.FAVORITE -> Icons.Filled.Star
    MainTransactionField.FEE -> Icons.Filled.Payments
    MainTransactionField.REPEAT -> Icons.Filled.Repeat
}

/**
 * "View fields" bottom sheet for the main Transactions tab: pick which fields each row shows and
 * how dense rows are, with a live preview row. Choices are saved and restored on next launch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewFieldsSheet(
    bundle: LedgerDataBundle,
    symbol: String,
    sampleTransaction: LedgerTransaction?,
    selectedFields: Set<MainTransactionField>,
    density: TxRowDensity,
    onDismiss: () -> Unit,
    onApply: (Set<MainTransactionField>, TxRowDensity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var draftFields by remember(selectedFields) { mutableStateOf(selectedFields.ifEmpty { MainTransactionField.DEFAULT }) }
    var draftDensity by remember(density) { mutableStateOf(density) }

    // A rich sample so every field has something to show in the preview.
    val previewTx = remember(sampleTransaction) {
        val base = sampleTransaction ?: LedgerTransaction(
            id = "__preview__",
            type = TransactionType.EXPENSE.name,
            amount = 1250.0,
            accountId = bundle.accounts.firstOrNull()?.id.orEmpty(),
            categoryId = bundle.categories.firstOrNull()?.id
        )
        base.copy(
            id = "__preview__",
            note = base.note.ifBlank { "Dinner with family" },
            note2 = base.note2.ifBlank { "Weekend" },
            tagging = base.effectiveTagging() ?: "Personal",
            description = base.description?.takeIf { it.isNotBlank() } ?: "Paid with UPI",
            favorite = true,
            repeatFrequency = if (base.repeat() == RepeatFrequency.NONE) RepeatFrequency.MONTHLY.name else base.repeatFrequency
        )
    }

    fun close(after: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { after() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LedgerSurface,
        contentColor = LedgerTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .testTag("view_fields_sheet")
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "View fields",
                    style = MaterialTheme.typography.titleLarge,
                    color = LedgerTextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Choose what each transaction shows. Saved for next time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextMuted
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Live preview
                Text("PREVIEW", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = LedgerTextMuted)
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LedgerSurface,
                    border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AnimatedContent(
                        targetState = draftFields to draftDensity,
                        transitionSpec = { LedgerMotion.fastFadeTransform() },
                        label = "view_fields_preview"
                    ) { (fields, dens) ->
                        TransactionRowItem(
                            tx = previewTx,
                            bundle = bundle,
                            symbol = symbol,
                            selectedFields = fields,
                            compact = dens == TxRowDensity.COMPACT,
                            onClick = {}
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("QUICK PRESETS", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = LedgerTextMuted)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FieldPreset.entries.forEach { preset ->
                        SelectPill(
                            label = preset.label,
                            selected = draftFields == preset.fields,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("view_fields_preset_${preset.name.lowercase()}"),
                            onClick = {
                                LedgerHaptics.tick(haptics)
                                draftFields = preset.fields
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("ROW DENSITY", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = LedgerTextMuted)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TxRowDensity.entries.forEach { d ->
                        SelectPill(
                            label = d.label,
                            selected = draftDensity == d,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("view_fields_density_${d.name.lowercase()}"),
                            onClick = {
                                LedgerHaptics.tick(haptics)
                                draftDensity = d
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("FIELDS", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = LedgerTextMuted, modifier = Modifier.weight(1f))
                    Text(
                        "${draftFields.size} of ${MainTransactionField.entries.size} on",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                MainTransactionField.entries.forEach { field ->
                    val checked = field in draftFields
                    val isLastChecked = checked && draftFields.size == 1
                    val toggle = {
                        if (!isLastChecked) {
                            LedgerHaptics.toggle(haptics, !checked)
                            draftFields = if (checked) draftFields - field else draftFields + field
                        }
                    }
                    val iconTint by animateColorAsState(
                        targetValue = if (checked) LedgerGreen else LedgerTextMuted,
                        animationSpec = LedgerMotion.microTween(),
                        label = "field_icon_${field.name}"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isLastChecked, onClick = toggle)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("view_field_option_${field.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(iconTint.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(field.icon(), contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = field.label,
                                style = MaterialTheme.typography.bodyMedium,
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
                        Switch(
                            checked = checked,
                            enabled = !isLastChecked,
                            onCheckedChange = { toggle() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = LedgerGreen,
                                uncheckedThumbColor = LedgerTextSecondary,
                                uncheckedTrackColor = LedgerSurfaceElevated,
                                uncheckedBorderColor = LedgerBorder
                            )
                        )
                    }
                }
            }

            HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp, modifier = Modifier.padding(top = 6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { close(onDismiss) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, LedgerBorder),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Cancel", color = LedgerTextSecondary)
                }
                Button(
                    onClick = {
                        LedgerHaptics.confirm(haptics)
                        val fields = draftFields
                        val dens = draftDensity
                        close { onApply(fields, dens) }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LedgerGreen),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("view_fields_apply_button")
                ) {
                    Text("Apply", color = Color.White, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun SelectPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) LedgerGreen.copy(alpha = 0.16f) else LedgerSurfaceElevated,
        animationSpec = LedgerMotion.microTween(),
        label = "pill_bg_$label"
    )
    val border by animateColorAsState(
        targetValue = if (selected) LedgerGreen.copy(alpha = 0.7f) else LedgerBorder.copy(alpha = 0.7f),
        animationSpec = LedgerMotion.microTween(),
        label = "pill_border_$label"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier.heightIn(min = 38.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) LedgerGreen else LedgerTextPrimary,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}
