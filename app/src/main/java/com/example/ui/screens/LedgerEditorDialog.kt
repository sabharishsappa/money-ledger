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
import com.example.data.AccountNature
import com.example.data.Category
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
import com.example.util.LedgerWorkbookUtil.LedgerCategory
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerEditRequest
import com.example.viewmodel.LedgerEditSource
import java.util.Locale
import kotlin.math.roundToLong

private fun LedgerDataBundle.mainGroupSuggestions(category: LedgerCategory): List<String> = when (category) {
    LedgerCategory.ASSETS, LedgerCategory.LIABILITIES -> {
        val nature = if (category == LedgerCategory.LIABILITIES) AccountNature.LIABILITY else AccountNature.ASSET
        effectiveMainGroups.filter { !it.archived && it.accountNature() == nature }
            .sortedBy { it.sortOrder }
            .map { it.name }
            .ifEmpty { listOf(if (nature == AccountNature.LIABILITY) "Liabilities" else "Assets") }
    }
    LedgerCategory.EXPENSES, LedgerCategory.INCOME -> {
        val type = if (category == LedgerCategory.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        categories.filter { it.categoryType() == type }
            .map { it.mainGroupName() }
            .distinct()
            .sortedBy { it.lowercase(Locale.US) }
            .ifEmpty { listOf(Category.DEFAULT_MAIN_GROUP) }
    }
}.distinctBy { it.lowercase(Locale.US) }

private fun LedgerDataBundle.subGroupSuggestions(category: LedgerCategory, mainGroup: String): List<String> {
    val main = mainGroup.trim()
    return when (category) {
        LedgerCategory.ASSETS, LedgerCategory.LIABILITIES -> {
            val nature = if (category == LedgerCategory.LIABILITIES) AccountNature.LIABILITY else AccountNature.ASSET
            activeGroups.filter { (groupNatureById[it.id] ?: it.nature()) == nature }
                .filter { main.isEmpty() || mainGroupNameFor(it).equals(main, ignoreCase = true) }
                .sortedBy { it.sortOrder }
                .map { it.name }
        }
        LedgerCategory.EXPENSES, LedgerCategory.INCOME -> {
            val type = if (category == LedgerCategory.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            categories.filter { it.categoryType() == type }
                .filter { main.isEmpty() || it.mainGroupName().equals(main, ignoreCase = true) }
                .sortedBy { it.sortOrder }
                .map { it.name }
        }
    }.distinctBy { it.lowercase(Locale.US) }
}

/**
 * One editor for every ledger: asks the top 3 levels (Category, Main Group, Sub Group) and the ledger
 * name. Choosing another Category moves the ledger, e.g. from Expenses to Assets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LedgerEditorDialog(
    bundle: LedgerDataBundle,
    source: LedgerEditSource?,
    onDismiss: () -> Unit,
    onSave: (LedgerEditRequest) -> Unit,
    initialCategory: LedgerCategory = LedgerCategory.ASSETS,
    initialMainGroup: String? = null,
    initialSubGroup: String? = null,
    onDelete: (() -> Unit)? = null
) {
    data class Initial(
        val category: LedgerCategory,
        val main: String,
        val sub: String,
        val name: String,
        val balance: Double,
        val netWorth: Boolean
    )

    val initial = remember(source) {
        when (source) {
            is LedgerEditSource.AccountLedger -> {
                val acc = source.account
                val grp = bundle.accountGroups.firstOrNull { it.id == acc.groupId }
                val nature = grp?.let { bundle.groupNatureById[it.id] ?: it.nature() } ?: acc.nature()
                Initial(
                    category = if (nature == AccountNature.LIABILITY) LedgerCategory.LIABILITIES else LedgerCategory.ASSETS,
                    main = grp?.let { bundle.mainGroupNameFor(it) }.orEmpty(),
                    sub = grp?.name.orEmpty(),
                    name = acc.name,
                    balance = acc.initialBalance,
                    netWorth = acc.includeInNetWorth
                )
            }
            is LedgerEditSource.CategoryLedger -> {
                val cat = bundle.categories.firstOrNull { it.id == source.categoryId }
                Initial(
                    category = if (cat?.categoryType() == CategoryType.INCOME) LedgerCategory.INCOME else LedgerCategory.EXPENSES,
                    main = cat?.mainGroupName().orEmpty(),
                    sub = cat?.name.orEmpty(),
                    name = source.ledgerName,
                    balance = 0.0,
                    netWorth = true
                )
            }
            null -> {
                val main = initialMainGroup ?: bundle.mainGroupSuggestions(initialCategory).firstOrNull().orEmpty()
                Initial(
                    category = initialCategory,
                    main = main,
                    sub = initialSubGroup ?: bundle.subGroupSuggestions(initialCategory, main).firstOrNull().orEmpty(),
                    name = "",
                    balance = 0.0,
                    netWorth = true
                )
            }
        }
    }

    var category by remember(initial) { mutableStateOf(initial.category) }
    var mainGroup by remember(initial) { mutableStateOf(initial.main) }
    var subGroup by remember(initial) { mutableStateOf(initial.sub) }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var balanceText by remember(initial) {
        mutableStateOf(if (initial.balance == 0.0) "0" else initial.balance.roundToLong().toString())
    }
    var includeInNetWorth by remember(initial) { mutableStateOf(initial.netWorth) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val mainSuggestions = remember(bundle, category) { bundle.mainGroupSuggestions(category) }
    val subSuggestions = remember(bundle, category, mainGroup) { bundle.subGroupSuggestions(category, mainGroup) }
    val accent = when (category) {
        LedgerCategory.ASSETS, LedgerCategory.INCOME -> LedgerBlue
        LedgerCategory.LIABILITIES, LedgerCategory.EXPENSES -> LedgerCoral
    }
    val movesKind = source != null && initial.category.isAccount != category.isAccount
    val canSave = name.isNotBlank() && subGroup.isNotBlank()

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
                // 1. Category
                FieldLabel("1. Category")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LedgerCategory.entries.forEach { opt ->
                        SuggestionChip(
                            label = opt.label,
                            selected = opt == category,
                            accent = accent,
                            modifier = Modifier.testTag("ledger_category_${opt.name.lowercase(Locale.US)}")
                        ) {
                            if (opt != category) {
                                category = opt
                                val mains = bundle.mainGroupSuggestions(opt)
                                mainGroup = mains.firstOrNull { it.equals(mainGroup, ignoreCase = true) } ?: mains.firstOrNull().orEmpty()
                                val subs = bundle.subGroupSuggestions(opt, mainGroup)
                                subGroup = subs.firstOrNull { it.equals(subGroup, ignoreCase = true) } ?: subs.firstOrNull().orEmpty()
                            }
                        }
                    }
                }

                // 2. Main Group
                OutlinedTextField(
                    value = mainGroup,
                    onValueChange = { mainGroup = it.take(60) },
                    label = { Text("2. Main Group") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ledger_main_group_input")
                )
                if (mainSuggestions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        mainSuggestions.forEach { mg ->
                            SuggestionChip(mg, mg.equals(mainGroup.trim(), ignoreCase = true), accent) {
                                mainGroup = mg
                                val subs = bundle.subGroupSuggestions(category, mg)
                                if (subs.none { it.equals(subGroup, ignoreCase = true) }) subGroup = subs.firstOrNull().orEmpty()
                            }
                        }
                    }
                }

                // 3. Sub Group
                OutlinedTextField(
                    value = subGroup,
                    onValueChange = { subGroup = it.take(60) },
                    label = { Text("3. Sub Group") },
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
                    text = "Type a new name to create a Main Group or Sub Group.",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted
                )

                // 4. Ledger
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("4. Ledger Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_name_input")
                )

                if (category.isAccount) {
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

                if (movesKind) {
                    Text(
                        text = if (category.isAccount) {
                            "Moving to ${category.label}: its entries become transfers to or from this ledger, so balances stay right."
                        } else {
                            "Moving to ${category.label}: transfers into or out of this ledger become ${category.label.lowercase(Locale.US)} entries. Its opening balance is not kept."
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
                        onSave(
                            LedgerEditRequest(
                                category = category,
                                mainGroup = mainGroup.trim(),
                                subGroup = subGroup.trim(),
                                name = name.trim(),
                                openingBalance = if (category.isAccount) balanceText.trim().toDoubleOrNull() ?: 0.0 else 0.0,
                                includeInNetWorth = includeInNetWorth
                            )
                        )
                    }
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.testTag("account_dialog_save_button")
            ) {
                Text(if (movesKind) "Move & Save" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )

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
