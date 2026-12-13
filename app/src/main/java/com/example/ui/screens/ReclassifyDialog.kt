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
import com.example.data.CategoryType
import com.example.ui.components.ConfirmDestructiveDialog
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.util.IndianNumberVisualTransformation
import com.example.viewmodel.ClassLevel
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.ReclassSource
import com.example.viewmodel.ReclassTarget
import java.util.Locale
import kotlin.math.roundToLong

private val IE_MAINS = listOf("Income", "Expenses")

private fun isIeMain(name: String) = IE_MAINS.any { it.equals(name.trim(), ignoreCase = true) }

/**
 * One editor for any main group, sub-group or ledger in either master.
 * 1. Classification: Main Group / Sub-Group / Ledger.
 * 2. Main Group (mandatory): any Accounts main group, Income or Expenses.
 * 3. Sub-Group (ledgers only, optional: blank = the ledger is its own sub-group).
 * 4. Name.
 * Saving moves the item to the right tab and converts its entries.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReclassifyDialog(
    bundle: LedgerDataBundle,
    source: ReclassSource,
    onDismiss: () -> Unit,
    onSave: (ReclassTarget) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    data class Initial(
        val main: String,
        val sub: String,
        val name: String,
        val nature: AccountNature,
        val balance: Double?,
        val netWorth: Boolean,
        val ledgers: Int,
        val entries: Int
    )

    val initial = remember(source) {
        when (source) {
            is ReclassSource.AccountMainGroup -> {
                val grpIds = bundle.accountGroups.filter { it.resolvedMainGroupId() == source.group.id }.map { it.id }.toSet()
                val accIds = bundle.accounts.filter { it.groupId in grpIds }.map { it.id }.toSet()
                Initial(
                    main = source.group.name, sub = "", name = source.group.name, nature = source.group.accountNature(),
                    balance = null, netWorth = true, ledgers = accIds.size,
                    entries = bundle.transactions.count { it.accountId in accIds || it.toAccountId in accIds }
                )
            }
            is ReclassSource.AccountSubGroup -> {
                val accIds = bundle.accounts.filter { it.groupId == source.group.id }.map { it.id }.toSet()
                Initial(
                    main = bundle.mainGroupNameFor(source.group), sub = "", name = source.group.name,
                    nature = source.group.nature(), balance = null, netWorth = true, ledgers = accIds.size,
                    entries = bundle.transactions.count { it.accountId in accIds || it.toAccountId in accIds }
                )
            }
            is ReclassSource.AccountLedger -> {
                val acc = source.account
                val grp = bundle.accountGroups.firstOrNull { it.id == acc.groupId }
                Initial(
                    main = grp?.let { bundle.mainGroupNameFor(it) }.orEmpty(), sub = grp?.name.orEmpty(), name = acc.name,
                    nature = acc.nature(), balance = acc.initialBalance, netWorth = acc.includeInNetWorth, ledgers = 1,
                    entries = bundle.transactions.count { it.accountId == acc.id || it.toAccountId == acc.id }
                )
            }
            is ReclassSource.IncomeExpenseSubGroup -> {
                val cat = source.category
                Initial(
                    main = if (cat.categoryType() == CategoryType.INCOME) "Income" else "Expenses", sub = "", name = cat.name,
                    nature = AccountNature.ASSET, balance = null, netWorth = true, ledgers = cat.subcategories.size,
                    entries = bundle.transactions.count { it.categoryId == cat.id }
                )
            }
            is ReclassSource.IncomeExpenseLedger -> {
                val cat = bundle.categories.firstOrNull { it.id == source.categoryId }
                Initial(
                    main = if (cat?.categoryType() == CategoryType.INCOME) "Income" else "Expenses", sub = cat?.name.orEmpty(),
                    name = source.ledgerName, nature = AccountNature.ASSET, balance = null, netWorth = true, ledgers = 1,
                    entries = bundle.transactions.count {
                        it.categoryId == source.categoryId &&
                            it.subcategory?.trim()?.equals(source.ledgerName.trim(), ignoreCase = true) == true
                    }
                )
            }
        }
    }

    var level by remember(initial) { mutableStateOf(source.level) }
    var mainGroup by remember(initial) { mutableStateOf(if (source.level == ClassLevel.MAIN_GROUP) "" else initial.main) }
    var subGroup by remember(initial) { mutableStateOf(initial.sub) }
    var name by remember(initial) { mutableStateOf(initial.name) }
    var nature by remember(initial) { mutableStateOf(initial.nature) }
    var balanceText by remember(initial) {
        mutableStateOf(initial.balance?.let { if (it == 0.0) "0" else it.roundToLong().toString() } ?: "0")
    }
    var includeInNetWorth by remember(initial) { mutableStateOf(initial.netWorth) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var confirmTarget by remember { mutableStateOf<ReclassTarget?>(null) }

    val accountMains = remember(bundle) {
        bundle.effectiveMainGroups.filter { !it.archived }.sortedBy { it.sortOrder }.map { it.name }
            .distinctBy { it.lowercase(Locale.US) }
    }
    val toIe = level != ClassLevel.MAIN_GROUP && isIeMain(mainGroup)
    val accent = when {
        level == ClassLevel.MAIN_GROUP -> if (nature == AccountNature.LIABILITY) LedgerCoral else LedgerBlue
        mainGroup.equals("Expenses", ignoreCase = true) -> LedgerCoral
        !toIe && accountMains.firstOrNull { it.equals(mainGroup, true) }
            ?.let { m -> bundle.effectiveMainGroups.first { it.name == m }.accountNature() } == AccountNature.LIABILITY -> LedgerCoral
        else -> LedgerBlue
    }
    val subSuggestions = remember(bundle, mainGroup, level) {
        if (level != ClassLevel.LEDGER) emptyList()
        else if (isIeMain(mainGroup)) {
            val type = if (mainGroup.equals("Income", true)) CategoryType.INCOME else CategoryType.EXPENSE
            bundle.categories.filter { it.categoryType() == type }.sortedBy { it.sortOrder }.map { it.name }
        } else {
            bundle.activeGroups.filter { bundle.mainGroupNameFor(it).equals(mainGroup.trim(), true) }
                .sortedBy { it.sortOrder }.map { it.name }
        }.distinctBy { it.lowercase(Locale.US) }
    }
    val canSave = name.isNotBlank() && (level == ClassLevel.MAIN_GROUP || mainGroup.isNotBlank()) &&
        !(level == ClassLevel.MAIN_GROUP && isIeMain(name))
    val sourceIsAccount = source is ReclassSource.AccountMainGroup || source is ReclassSource.AccountSubGroup ||
        source is ReclassSource.AccountLedger
    val crossesMaster = when (level) {
        ClassLevel.MAIN_GROUP -> !sourceIsAccount
        else -> sourceIsAccount == toIe
    }
    val mergesMany = level == ClassLevel.LEDGER && source.level != ClassLevel.LEDGER && initial.ledgers > 1

    fun buildTarget() = ReclassTarget(
        level = level,
        mainGroup = if (level == ClassLevel.MAIN_GROUP) "" else mainGroup.trim(),
        name = name.trim(),
        subGroup = if (level == ClassLevel.LEDGER) subGroup.trim() else "",
        nature = if (level == ClassLevel.MAIN_GROUP) nature else null,
        openingBalance = if (source is ReclassSource.AccountLedger || source is ReclassSource.IncomeExpenseLedger) {
            if (level == ClassLevel.LEDGER && !toIe) balanceText.trim().toDoubleOrNull() ?: 0.0 else null
        } else null,
        includeInNetWorth = if (level == ClassLevel.LEDGER && !toIe) includeInNetWorth else null
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = { Text("Edit ${source.level.label}", color = LedgerTextPrimary, fontWeight = FontWeight.Medium) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                // 1. Classification
                Label("Classification")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClassLevel.entries.forEach { lv ->
                        Chip(
                            label = lv.label,
                            selected = level == lv,
                            accent = LedgerBlue,
                            modifier = Modifier.weight(1f).testTag("reclass_level_${lv.name.lowercase(Locale.US)}")
                        ) {
                            level = lv
                            if (lv == ClassLevel.LEDGER && subGroup.isBlank() && source.level == ClassLevel.SUB_GROUP) subGroup = initial.name
                        }
                    }
                }

                if (level == ClassLevel.MAIN_GROUP) {
                    // A main group lives in Accounts; choose what kind it is.
                    Label("Type")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(AccountNature.ASSET to "Asset", AccountNature.LIABILITY to "Liability").forEach { (n, l) ->
                            Chip(l, nature == n, if (n == AccountNature.LIABILITY) LedgerCoral else LedgerBlue, Modifier.weight(1f)) {
                                nature = n
                            }
                        }
                    }
                } else {
                    // 2. Main Group (mandatory), across both masters.
                    Label("Main Group")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (accountMains + IE_MAINS).forEach { mg ->
                            val liability = !isIeMain(mg) &&
                                bundle.effectiveMainGroups.firstOrNull { it.name == mg }?.accountNature() == AccountNature.LIABILITY
                            val chipAccent = if (mg == "Expenses" || liability) LedgerCoral else LedgerBlue
                            Chip(
                                mg, mg.equals(mainGroup.trim(), true), chipAccent,
                                Modifier.testTag("reclass_main_${mg.lowercase(Locale.US).replace(' ', '_')}")
                            ) { mainGroup = mg }
                        }
                    }
                    if (!toIe) {
                        OutlinedTextField(
                            value = mainGroup,
                            onValueChange = { mainGroup = it.take(60) },
                            label = { Text("Main Group (type to create new)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("reclass_main_input")
                        )
                    }
                }

                // 3. Sub-Group (ledgers only)
                if (level == ClassLevel.LEDGER) {
                    OutlinedTextField(
                        value = subGroup,
                        onValueChange = { subGroup = it.take(60) },
                        label = { Text("Sub-Group (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("reclass_sub_input")
                    )
                    if (subSuggestions.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            subSuggestions.take(18).forEach { sg -> Chip(sg, sg.equals(subGroup.trim(), true), accent) { subGroup = sg } }
                        }
                    }
                    Text(
                        "Leave blank to use the ledger itself as its Sub-Group.",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted
                    )
                }

                // 4. Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("${level.label} Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("reclass_name_input")
                )

                if (level == ClassLevel.LEDGER && !toIe && source.level == ClassLevel.LEDGER) {
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { raw -> balanceText = raw.filter { it.isDigit() || it == '.' || it == '-' }.take(15) },
                        label = { Text("Opening Balance") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        visualTransformation = IndianNumberVisualTransformation,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.72f)),
                        modifier = Modifier.fillMaxWidth().clickable { includeInNetWorth = !includeInNetWorth }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Include in Net Worth", style = MaterialTheme.typography.bodyMedium, color = LedgerTextPrimary, modifier = Modifier.weight(1f))
                            Switch(
                                checked = includeInNetWorth,
                                onCheckedChange = { includeInNetWorth = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = LedgerBlue,
                                    uncheckedThumbColor = LedgerTextSecondary,
                                    uncheckedTrackColor = LedgerBackground
                                )
                            )
                        }
                    }
                }

                // What will happen
                val notes = buildList {
                    if (level != source.level) add("Moves from ${source.level.label} to ${level.label}.")
                    if (crossesMaster) {
                        add(
                            if (toIe) "Moves to Income & Expenses: transfers into or out of it become ${mainGroup.trim()} entries."
                            else "Moves to Accounts: its income and expense entries become transfers."
                        )
                    }
                    if (mergesMany) add("Its ${initial.ledgers} ledgers are combined into one ledger.")
                    if (initial.entries > 0) add("${initial.entries} ${if (initial.entries == 1) "entry follows" else "entries follow"} it.")
                }
                if (notes.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accent.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
                    ) {
                        Text(
                            notes.joinToString(" "),
                            style = MaterialTheme.typography.bodySmall,
                            color = accent,
                            modifier = Modifier.padding(10.dp).testTag("reclass_impact_note")
                        )
                    }
                }

                if (onDelete != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, LedgerCoral.copy(alpha = 0.52f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerCoral),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete", fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val t = buildTarget()
                    if (crossesMaster || mergesMany || level != source.level) confirmTarget = t else onSave(t)
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.testTag("reclass_save_button")
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = LedgerTextSecondary) }
        }
    )

    confirmTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            containerColor = LedgerSurface,
            title = { Text("Move \"${initial.name}\"?", color = LedgerTextPrimary) },
            text = {
                val where = if (t.level == ClassLevel.MAIN_GROUP) "a Main Group" else "${t.level.label} under ${t.mainGroup}"
                Text(
                    "It becomes $where" +
                        (if (initial.entries > 0) " and its ${initial.entries} ${if (initial.entries == 1) "entry is" else "entries are"} updated to match." else ".") +
                        " Take a backup first if you're unsure.",
                    color = LedgerTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { confirmTarget = null; onSave(t) },
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    modifier = Modifier.testTag("reclass_confirm_button")
                ) { Text("Move") }
            },
            dismissButton = {
                TextButton(onClick = { confirmTarget = null }) { Text("Cancel", color = LedgerTextSecondary) }
            }
        )
    }

    if (showDeleteConfirm && onDelete != null) {
        ConfirmDestructiveDialog(
            title = "Delete ${source.level.label}?",
            message = "Delete \"${initial.name}\"?",
            confirmLabel = "Delete",
            confirmTestTag = "reclass_confirm_delete",
            onConfirm = { showDeleteConfirm = false; onDelete() },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = LedgerTextSecondary)
}

@Composable
private fun Chip(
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
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
