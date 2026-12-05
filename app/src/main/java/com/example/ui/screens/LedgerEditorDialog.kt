package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CategoryType
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.components.ConfirmDestructiveDialog
import com.example.util.IndianNumberVisualTransformation
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerEditRequest
import com.example.viewmodel.LedgerEditSource
import com.example.viewmodel.LedgerMaster
import java.util.Locale
import kotlin.math.roundToLong

private val INCOME_EXPENSE_MAIN_GROUPS = listOf("Income", "Expenses")

private fun LedgerDataBundle.mainGroupSuggestions(master: LedgerMaster): List<String> = when (master) {
    LedgerMaster.ACCOUNTS -> effectiveMainGroups.filter { !it.archived }
        .sortedBy { it.sortOrder }
        .map { it.name }
        .distinctBy { it.lowercase(Locale.US) }
        .ifEmpty { listOf("Assets", "Liabilities") }
    LedgerMaster.INCOME_EXPENSE -> INCOME_EXPENSE_MAIN_GROUPS
}

private fun LedgerDataBundle.subGroupSuggestions(master: LedgerMaster, mainGroup: String): List<String> {
    val main = mainGroup.trim()
    return when (master) {
        LedgerMaster.ACCOUNTS -> activeGroups
            .filter { main.isEmpty() || mainGroupNameFor(it).equals(main, ignoreCase = true) }
            .sortedBy { it.sortOrder }
            .map { it.name }
        LedgerMaster.INCOME_EXPENSE -> {
            val type = if (main.equals("Income", ignoreCase = true)) CategoryType.INCOME else CategoryType.EXPENSE
            categories.filter { it.categoryType() == type }.sortedBy { it.sortOrder }.map { it.name }
        }
    }.distinctBy { it.lowercase(Locale.US) }
}

/**
 * One editor for every ledger: Master (Accounts or Income & Expenses), Main Group, Sub-Group and
 * Ledger Name. Changing the place or name of a ledger that has entries asks whether the change should
 * apply to the existing entries too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LedgerEditorDialog(
    bundle: LedgerDataBundle,
    source: LedgerEditSource?,
    onDismiss: () -> Unit,
    onSave: (LedgerEditRequest) -> Unit,
    initialMaster: LedgerMaster = LedgerMaster.ACCOUNTS,
    initialMainGroup: String? = null,
    initialSubGroup: String? = null,
    onDelete: (() -> Unit)? = null
) {
    data class Initial(
        val master: LedgerMaster,
        val main: String,
        val sub: String,
        val name: String,
        val balance: Double,
        val netWorth: Boolean,
        val entryCount: Int
    )

    val initial = remember(source) {
        when (source) {
            is LedgerEditSource.AccountLedger -> {
                val acc = source.account
                val grp = bundle.accountGroups.firstOrNull { it.id == acc.groupId }
                Initial(
                    master = LedgerMaster.ACCOUNTS,
                    main = grp?.let { bundle.mainGroupNameFor(it) }.orEmpty(),
                    sub = grp?.name.orEmpty(),
                    name = acc.name,
                    balance = acc.initialBalance,
                    netWorth = acc.includeInNetWorth,
                    entryCount = bundle.transactions.count { it.accountId == acc.id || it.toAccountId == acc.id }
                )
            }
            is LedgerEditSource.CategoryLedger -> {
                val cat = bundle.categories.firstOrNull { it.id == source.categoryId }
                Initial(
                    master = LedgerMaster.INCOME_EXPENSE,
                    main = if (cat?.categoryType() == CategoryType.INCOME) "Income" else "Expenses",
                    sub = cat?.name.orEmpty(),
                    name = source.ledgerName,
                    balance = 0.0,
                    netWorth = true,
                    entryCount = bundle.transactions.count {
                        it.categoryId == source.categoryId &&
                            it.subcategory?.trim()?.equals(source.ledgerName.trim(), ignoreCase = true) == true
                    }
                )
            }
            null -> {
                val main = initialMainGroup ?: bundle.mainGroupSuggestions(initialMaster).firstOrNull().orEmpty()
                Initial(
                    master = initialMaster,
                    main = main,
                    sub = initialSubGroup ?: bundle.subGroupSuggestions(initialMaster, main).firstOrNull().orEmpty(),
                    name = "",
                    balance = 0.0,
                    netWorth = true,
                    entryCount = 0
                )
            }
        }
    }

    var master by remember(initial) { mutableStateOf(initial.master) }
    var mainGroup by remember(initial) { mutableStateOf(initial.main) }
    var subGroup by remember(initial) { mutableStateOf(initial.sub) }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var balanceText by remember(initial) {
        mutableStateOf(if (initial.balance == 0.0) "0" else initial.balance.roundToLong().toString())
    }
    var includeInNetWorth by remember(initial) { mutableStateOf(initial.netWorth) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingRequest by remember { mutableStateOf<LedgerEditRequest?>(null) }

    val mainSuggestions = remember(bundle, master) { bundle.mainGroupSuggestions(master) }
    val subSuggestions = remember(bundle, master, mainGroup) { bundle.subGroupSuggestions(master, mainGroup) }
    val isIncomeExpense = master == LedgerMaster.INCOME_EXPENSE
    val accent = when {
        isIncomeExpense && mainGroup.equals("Income", ignoreCase = true) -> LedgerBlue
        isIncomeExpense -> LedgerCoral
        else -> LedgerBlue
    }
    val movesMaster = source != null && initial.master != master
    val mainValid = !isIncomeExpense || INCOME_EXPENSE_MAIN_GROUPS.any { it.equals(mainGroup.trim(), ignoreCase = true) }
    val canSave = name.isNotBlank() && subGroup.isNotBlank() && mainGroup.isNotBlank() && mainValid
    val classificationChanged = source != null && (
        master != initial.master ||
            !mainGroup.trim().equals(initial.main, ignoreCase = true) ||
            !subGroup.trim().equals(initial.sub, ignoreCase = true) ||
            name.trim() != initial.name.trim()
        )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Text(
                text = if (source == null) "New Ledger" else "Edit Ledger",
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                FieldLabel("Master")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LedgerMaster.entries.forEach { opt ->
                        SuggestionChip(
                            label = opt.label,
                            selected = opt == master,
                            accent = accent,
                            modifier = Modifier.testTag("ledger_master_${opt.name.lowercase(Locale.US)}")
                        ) {
                            if (opt != master) {
                                master = opt
                                val mains = bundle.mainGroupSuggestions(opt)
                                mainGroup = mains.firstOrNull { it.equals(mainGroup, ignoreCase = true) } ?: mains.firstOrNull().orEmpty()
                                val subs = bundle.subGroupSuggestions(opt, mainGroup)
                                subGroup = subs.firstOrNull { it.equals(subGroup, ignoreCase = true) } ?: subs.firstOrNull().orEmpty()
                            }
                        }
                    }
                }

                // 1. Main Group
                if (isIncomeExpense) {
                    FieldLabel("Main Group")
                } else {
                    OutlinedTextField(
                        value = mainGroup,
                        onValueChange = { mainGroup = it.take(60) },
                        label = { Text("Main Group") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ledger_main_group_input")
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    mainSuggestions.forEach { mg ->
                        SuggestionChip(mg, mg.equals(mainGroup.trim(), ignoreCase = true), accent) {
                            mainGroup = mg
                            val subs = bundle.subGroupSuggestions(master, mg)
                            if (subs.none { it.equals(subGroup, ignoreCase = true) }) subGroup = subs.firstOrNull().orEmpty()
                        }
                    }
                }

                // 2. Sub-Group
                OutlinedTextField(
                    value = subGroup,
                    onValueChange = { subGroup = it.take(60) },
                    label = { Text("Sub-Group") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ledger_sub_group_input")
                )
                if (subSuggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        subSuggestions.forEach { sg ->
                            SuggestionChip(sg, sg.equals(subGroup.trim(), ignoreCase = true), accent) { subGroup = sg }
                        }
                    }
                }
                Text(
                    text = if (isIncomeExpense) "Type a new name to create a Sub-Group." else "Type a new name to create a Main Group or Sub-Group.",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted
                )

                // 3. Ledger
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Ledger Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_name_input")
                )

                if (!isIncomeExpense) {
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { raw ->
                            balanceText = raw.filter { it.isDigit() || it == '.' || it == '-' }.take(15)
                        },
                        label = { Text("Opening Balance") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        visualTransformation = IndianNumberVisualTransformation,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("account_opening_balance_input")
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.72f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeInNetWorth = !includeInNetWorth }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Include in Net Worth",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LedgerTextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = includeInNetWorth,
                                onCheckedChange = { includeInNetWorth = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = LedgerBlue,
                                    uncheckedThumbColor = LedgerTextSecondary,
                                    uncheckedTrackColor = LedgerBackground
                                ),
                                modifier = Modifier.testTag("account_include_net_worth_switch")
                            )
                        }
                    }
                }

                if (movesMaster) {
                    Text(
                        text = if (isIncomeExpense) {
                            "Moving to Income & Expenses: transfers into or out of this ledger become income or expense entries. Its opening balance is not kept."
                        } else {
                            "Moving to Accounts: its income and expense entries become transfers to or from this ledger."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = accent
                    )
                }

                if (source != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LedgerCoral.copy(alpha = 0.52f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerCoral),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("account_edit_delete_button")
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete Ledger", fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canSave) {
                        val request = LedgerEditRequest(
                            master = master,
                            mainGroup = mainGroup.trim(),
                            subGroup = subGroup.trim(),
                            name = name.trim(),
                            openingBalance = if (!isIncomeExpense) balanceText.trim().toDoubleOrNull() ?: 0.0 else 0.0,
                            includeInNetWorth = includeInNetWorth
                        )
                        if (classificationChanged && initial.entryCount > 0) {
                            pendingRequest = request
                        } else {
                            onSave(request)
                        }
                    }
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.testTag("account_dialog_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )

    pendingRequest?.let { request ->
        val n = initial.entryCount
        AlertDialog(
            onDismissRequest = { pendingRequest = null },
            containerColor = LedgerSurface,
            title = { Text("Apply to existing entries?", color = LedgerTextPrimary) },
            text = {
                Text(
                    text = "\"${initial.name}\" has $n ${if (n == 1) "entry" else "entries"}. Apply this change to them as well, " +
                        "or keep them on the old ledger and use the new one only for future entries?",
                    color = LedgerTextSecondary
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Button(
                        onClick = {
                            pendingRequest = null
                            onSave(request.copy(applyToExisting = true))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier.testTag("apply_to_existing_entries_button")
                    ) { Text("Apply to existing entries") }
                    TextButton(
                        onClick = {
                            pendingRequest = null
                            onSave(request.copy(applyToExisting = false))
                        },
                        modifier = Modifier.testTag("only_new_entries_button")
                    ) { Text("Only new entries", color = accent) }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRequest = null }) {
                    Text("Cancel", color = LedgerTextSecondary)
                }
            }
        )
    }

    if (showDeleteConfirm && source != null && onDelete != null) {
        ConfirmDestructiveDialog(
            title = "Delete Ledger?",
            message = "Delete \"${initial.name}\"? Past entries stay in the app.",
            confirmLabel = "Delete",
            confirmTestTag = "confirm_delete_account_button",
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = LedgerTextSecondary)
}

@Composable
private fun SuggestionChip(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) accent.copy(alpha = 0.2f) else LedgerSurfaceElevated,
        border = BorderStroke(1.dp, if (selected) accent else LedgerDivider),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else LedgerTextSecondary,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
