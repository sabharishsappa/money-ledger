package com.example.ui.screens

import com.example.ui.components.countLabel
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.MainAccountGroup
import com.example.ui.components.ConfirmDestructiveDialog
import com.example.ui.theme.ChartColorHexes
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerEditSource
import com.example.viewmodel.LedgerMaster
import com.example.viewmodel.LedgerViewModel
import com.example.viewmodel.ReclassSource
import java.util.Locale

private sealed interface ClassDialog {
    data class MainGroupEdit(val existing: MainAccountGroup?) : ClassDialog
    data class AccountSubGroupEdit(val existing: AccountGroup?, val mainGroupId: String) : ClassDialog
    data class IncomeExpenseSubGroupEdit(val existing: Category?, val type: CategoryType) : ClassDialog
    data class ApplyIncomeExpenseChange(val category: Category, val newName: String, val newType: CategoryType, val entries: Int) : ClassDialog
    data class LedgerEdit(
        val source: LedgerEditSource?,
        val master: LedgerMaster,
        val mainGroup: String?,
        val subGroup: String?
    ) : ClassDialog
    data class Delete(val title: String, val message: String, val onConfirm: () -> Unit) : ClassDialog
    data class Reclass(val source: ReclassSource) : ClassDialog
}

/**
 * Settings › Classification Configuration: the two separate masters, each as
 * Main Group → Sub-Group → Ledger. View, add, rename, move and delete unused entries.
 */
@Composable
fun ClassificationConfigScreen(
    bundle: LedgerDataBundle,
    viewModel: LedgerViewModel,
    onBack: () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    var query by rememberSaveable { mutableStateOf("") }
    val needle = query.trim().lowercase(Locale.US)
    val searching = needle.isNotEmpty()
    fun hit(name: String) = name.lowercase(Locale.US).contains(needle)
    var dialog by remember { mutableStateOf<ClassDialog?>(null) }

    val accountEntries = remember(bundle.transactions) {
        val m = HashMap<String, Int>()
        bundle.transactions.forEach { tx ->
            m[tx.accountId] = (m[tx.accountId] ?: 0) + 1
            tx.toAccountId?.let { if (it != tx.accountId) m[it] = (m[it] ?: 0) + 1 }
        }
        m
    }
    val categoryEntries = remember(bundle.transactions) {
        bundle.transactions.mapNotNull { it.categoryId }.groupingBy { it }.eachCount()
    }
    val ledgerEntries = remember(bundle.transactions) {
        bundle.transactions.mapNotNull { tx ->
            val cat = tx.categoryId ?: return@mapNotNull null
            val sub = tx.subcategory?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            cat to sub
        }.groupingBy { it }.eachCount()
    }
    fun toggle(id: String) {
        collapsed = if (id in collapsed) collapsed - id else collapsed + id
    }
    // Everything that can fold on the current tab, for Collapse all / Expand all.
    val foldKeys: Set<String> = if (tab == 0) {
        bundle.effectiveMainGroups.filter { !it.archived }.map { "mg_${it.id}" }.toSet() +
            bundle.activeGroups.map { "grp_${it.id}" }
    } else {
        CategoryType.entries.map { "type_${it.name}" }.toSet() + bundle.categories.map { "cat_${it.id}" }
    }
    val allFolded = foldKeys.isNotEmpty() && foldKeys.all { it in collapsed }
    // While searching, every match is shown open.
    fun isOpen(key: String) = searching || key !in collapsed
    fun entriesLabel(n: Int) = if (n == 0) "No entries" else "$n ${if (n == 1) "entry" else "entries"}"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LedgerBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        ConfigTopBar(title = "Classification Configuration", onBack = onBack)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Accounts", "Income & Expenses").forEachIndexed { i, label ->
                val selected = tab == i
                Surface(
                    onClick = { tab = i },
                    shape = RoundedCornerShape(50),
                    color = if (selected) LedgerBlue.copy(alpha = 0.2f) else LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) LedgerBlue else LedgerDivider),
                    modifier = Modifier.weight(1f).testTag("classification_tab_$i")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) LedgerBlue else LedgerTextSecondary,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
        HorizontalDivider(color = LedgerDivider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search ledgers or groups", color = LedgerTextMuted) },
                trailingIcon = if (query.isNotEmpty()) {
                    { TextButton(onClick = { query = "" }) { Text("Clear") } }
                } else null,
                modifier = Modifier.weight(1f).testTag("classification_search")
            )
            TextButton(
                onClick = { collapsed = if (allFolded) emptySet() else foldKeys },
                enabled = !searching,
                modifier = Modifier.testTag("classification_fold_all")
            ) { Text(if (allFolded) "Expand all" else "Collapse all") }
        }
        Text(
            text = "Tap ✎ on any group, sub-group or ledger to change its level or Main Group. It moves to the right tab and its entries follow.",
            style = MaterialTheme.typography.labelSmall,
            color = LedgerTextMuted,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )

        LazyColumn(modifier = Modifier.fillMaxSize().testTag("classification_list"), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (tab == 0) {
                if (!searching) item(key = "add_main_group") {
                    AddRow("Add Main Group", LedgerBlue, Modifier.testTag("add_main_group_row")) {
                        dialog = ClassDialog.MainGroupEdit(null)
                    }
                }
                val mains = bundle.effectiveMainGroups.filter { !it.archived }.sortedBy { it.sortOrder }
                mains.forEach { mg ->
                    val allGroups = bundle.activeGroups.filter { it.resolvedMainGroupId() == mg.id }.sortedBy { it.sortOrder }
                    val mgHit = searching && hit(mg.name)
                    // A group shows when it, its main group or one of its ledgers matches the search.
                    val shownLedgers = allGroups.associate { grp ->
                        val all = bundle.activeAccounts.filter { it.groupId == grp.id }.sortedBy { it.sortOrder }
                        grp.id to if (!searching || mgHit || hit(grp.name)) all else all.filter { hit(it.name) }
                    }
                    val groups = if (!searching || mgHit) allGroups else allGroups.filter { hit(it.name) || shownLedgers[it.id].orEmpty().isNotEmpty() }
                    if (searching && groups.isEmpty() && !mgHit) return@forEach
                    val mgKey = "mg_${mg.id}"
                    item(key = mgKey) {
                        ClassRow(
                            level = 0,
                            title = mg.name,
                            subtitle = "${if (mg.accountNature() == AccountNature.LIABILITY) "Liability" else "Asset"} type • ${countLabel(groups.size, "sub-group")}",
                            accent = if (mg.accountNature() == AccountNature.LIABILITY) LedgerCoral else LedgerBlue,
                            expanded = isOpen(mgKey),
                            onToggle = { toggle(mgKey) },
                            onEdit = { dialog = ClassDialog.Reclass(ReclassSource.AccountMainGroup(mg)) },
                            onDelete = if (groups.isEmpty()) {
                                {
                                    dialog = ClassDialog.Delete("Delete main group?", "Delete \"${mg.name}\"?") {
                                        viewModel.deleteUnusedMainGroup(bundle, mg.id)
                                    }
                                }
                            } else null,
                            onAdd = { dialog = ClassDialog.AccountSubGroupEdit(null, mg.id) },
                            addLabel = "Add sub-group"
                        )
                    }
                    if (isOpen(mgKey)) groups.forEach { grp ->
                        val ledgers = shownLedgers[grp.id].orEmpty()
                        val hasAnyLedger = bundle.accounts.any { it.groupId == grp.id }
                        val grpKey = "grp_${grp.id}"
                        item(key = grpKey) {
                            ClassRow(
                                level = 1,
                                title = grp.name,
                                subtitle = if (ledgers.isEmpty()) "No ledgers" else countLabel(ledgers.size, "ledger"),
                                accent = LedgerTextSecondary,
                                expanded = isOpen(grpKey),
                                onToggle = { toggle(grpKey) },
                                onEdit = { dialog = ClassDialog.Reclass(ReclassSource.AccountSubGroup(grp)) },
                                onDelete = if (!hasAnyLedger) {
                                    {
                                        dialog = ClassDialog.Delete("Delete sub-group?", "Delete \"${grp.name}\"?") {
                                            viewModel.deleteUnusedAccountSubGroup(bundle, grp.id)
                                        }
                                    }
                                } else null,
                                onAdd = { dialog = ClassDialog.LedgerEdit(null, LedgerMaster.ACCOUNTS, mg.name, grp.name) },
                                addLabel = "Add ledger"
                            )
                        }
                        if (isOpen(grpKey)) ledgers.forEach { acc ->
                            val n = accountEntries[acc.id] ?: 0
                            item(key = "acc_${acc.id}") {
                                ClassRow(
                                    level = 2,
                                    title = acc.name,
                                    subtitle = entriesLabel(n),
                                    accent = LedgerTextMuted,
                                    onEdit = { dialog = ClassDialog.Reclass(ReclassSource.AccountLedger(acc)) },
                                    onDelete = if (n == 0) {
                                        {
                                            dialog = ClassDialog.Delete("Delete ledger?", "Delete \"${acc.name}\"? It has no entries.") {
                                                viewModel.deleteUnusedAccountLedger(bundle, acc.id)
                                            }
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            } else {
                listOf(CategoryType.INCOME to "Income", CategoryType.EXPENSE to "Expenses").forEach { (type, label) ->
                    val allCats = bundle.categories.filter { it.categoryType() == type }.sortedBy { it.sortOrder }
                    val typeHit = searching && hit(label)
                    val shownSubs = allCats.associate { cat ->
                        cat.id to if (!searching || typeHit || hit(cat.name)) cat.subcategories else cat.subcategories.filter { hit(it) }
                    }
                    val cats = if (!searching || typeHit) allCats else allCats.filter { hit(it.name) || shownSubs[it.id].orEmpty().isNotEmpty() }
                    if (searching && cats.isEmpty() && !typeHit) return@forEach
                    val typeKey = "type_${type.name}"
                    item(key = typeKey) {
                        ClassRow(
                            level = 0,
                            title = label,
                            subtitle = countLabel(cats.size, "sub-group"),
                            accent = if (type == CategoryType.INCOME) LedgerBlue else LedgerCoral,
                            expanded = isOpen(typeKey),
                            onToggle = { toggle(typeKey) },
                            onAdd = { dialog = ClassDialog.IncomeExpenseSubGroupEdit(null, type) },
                            addLabel = "Add sub-group"
                        )
                    }
                    if (isOpen(typeKey)) cats.forEach { cat ->
                        val catKey = "cat_${cat.id}"
                        val catUsed = (categoryEntries[cat.id] ?: 0) > 0
                        item(key = catKey) {
                            ClassRow(
                                level = 1,
                                title = cat.name,
                                subtitle = if (cat.subcategories.isEmpty()) {
                                    "Used as its own ledger • ${entriesLabel(categoryEntries[cat.id] ?: 0)}"
                                } else countLabel(cat.subcategories.size, "ledger"),
                                accent = LedgerTextSecondary,
                                expanded = isOpen(catKey),
                                onToggle = { toggle(catKey) },
                                onEdit = { dialog = ClassDialog.Reclass(ReclassSource.IncomeExpenseSubGroup(cat)) },
                                onDelete = if (cat.subcategories.isEmpty() && !catUsed) {
                                    {
                                        dialog = ClassDialog.Delete("Delete sub-group?", "Delete \"${cat.name}\"?") {
                                            viewModel.deleteUnusedIncomeExpenseSubGroup(bundle, cat.id)
                                        }
                                    }
                                } else null,
                                onAdd = { dialog = ClassDialog.LedgerEdit(null, LedgerMaster.INCOME_EXPENSE, label, cat.name) },
                                addLabel = "Add ledger"
                            )
                        }
                        if (isOpen(catKey)) shownSubs[cat.id].orEmpty().forEach { ledger ->
                            val n = ledgerEntries[cat.id to ledger.trim().lowercase(Locale.US)] ?: 0
                            item(key = "led_${cat.id}_$ledger") {
                                ClassRow(
                                    level = 2,
                                    title = ledger,
                                    subtitle = entriesLabel(n),
                                    accent = LedgerTextMuted,
                                    onEdit = { dialog = ClassDialog.Reclass(ReclassSource.IncomeExpenseLedger(cat.id, ledger)) },
                                    onDelete = if (n == 0) {
                                        {
                                            dialog = ClassDialog.Delete("Delete ledger?", "Delete \"$ledger\"? It has no entries.") {
                                                viewModel.deleteUnusedIncomeExpenseLedger(bundle, cat.id, ledger)
                                            }
                                        }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        is ClassDialog.MainGroupEdit -> MainGroupDialog(
            existing = d.existing,
            onDismiss = { dialog = null },
            onSave = { name, nature ->
                dialog = null
                val existing = d.existing
                if (existing != null) {
                    viewModel.saveMainGroup(existing.id, name, existing.accountNature(), existing.sortOrder)
                } else {
                    viewModel.saveMainGroup(
                        null, name, nature,
                        (bundle.effectiveMainGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    )
                }
            }
        )
        is ClassDialog.AccountSubGroupEdit -> AccountSubGroupDialog(
            bundle = bundle,
            existing = d.existing,
            initialMainGroupId = d.mainGroupId,
            onDismiss = { dialog = null },
            onSave = { name, mainId ->
                dialog = null
                val existing = d.existing
                if (existing != null) {
                    viewModel.updateAccountSubGroup(bundle, existing.id, name, mainId)
                } else {
                    val nature = bundle.effectiveMainGroups.firstOrNull { it.id == mainId }?.accountNature() ?: AccountNature.ASSET
                    viewModel.saveAccountGroup(
                        null, name, nature,
                        (bundle.accountGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L, mainId
                    )
                }
            }
        )
        is ClassDialog.IncomeExpenseSubGroupEdit -> IncomeExpenseSubGroupDialog(
            existing = d.existing,
            initialType = d.type,
            onDismiss = { dialog = null },
            onSave = { name, type ->
                val existing = d.existing
                if (existing == null) {
                    dialog = null
                    viewModel.saveCategory(
                        existingId = null,
                        name = name,
                        type = type,
                        colorHex = ChartColorHexes[bundle.categories.size % ChartColorHexes.size],
                        subcategories = emptyList(),
                        sortOrder = (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    )
                } else {
                    val n = categoryEntries[existing.id] ?: 0
                    val changed = name.trim() != existing.name.trim() || type != existing.categoryType()
                    if (changed && n > 0) {
                        dialog = ClassDialog.ApplyIncomeExpenseChange(existing, name, type, n)
                    } else {
                        dialog = null
                        viewModel.updateIncomeExpenseSubGroup(bundle, existing.id, name, type, applyToExisting = true)
                    }
                }
            }
        )
        is ClassDialog.ApplyIncomeExpenseChange -> AlertDialog(
            onDismissRequest = { dialog = null },
            containerColor = LedgerSurface,
            title = { Text("Apply to existing entries?", color = LedgerTextPrimary) },
            text = {
                Text(
                    "\"${d.category.name}\" has ${d.entries} ${if (d.entries == 1) "entry" else "entries"}. Apply this change to them as well, " +
                        "or keep them under the old sub-group and use the new one only for future entries?",
                    color = LedgerTextSecondary
                )
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    Button(
                        onClick = {
                            dialog = null
                            viewModel.updateIncomeExpenseSubGroup(bundle, d.category.id, d.newName, d.newType, applyToExisting = true)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = LedgerBlue)
                    ) { Text("Apply to existing entries") }
                    TextButton(onClick = {
                        dialog = null
                        viewModel.updateIncomeExpenseSubGroup(bundle, d.category.id, d.newName, d.newType, applyToExisting = false)
                    }) { Text("Only new entries", color = LedgerBlue) }
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text("Cancel", color = LedgerTextSecondary) }
            }
        )
        is ClassDialog.LedgerEdit -> LedgerEditorDialog(
            bundle = bundle,
            source = d.source,
            initialMaster = d.master,
            initialMainGroup = d.mainGroup,
            initialSubGroup = d.subGroup,
            onDismiss = { dialog = null },
            onSave = { request ->
                dialog = null
                viewModel.saveLedgerEdit(bundle, d.source, request)
            }
        )
        is ClassDialog.Reclass -> ReclassifyDialog(
            bundle = bundle,
            source = d.source,
            onDismiss = { dialog = null },
            onSave = { target ->
                dialog = null
                viewModel.reclassify(bundle, d.source, target)
            }
        )
        is ClassDialog.Delete -> ConfirmDestructiveDialog(
            title = d.title,
            message = d.message,
            confirmLabel = "Delete",
            confirmTestTag = "classification_confirm_delete",
            onConfirm = {
                dialog = null
                d.onConfirm()
            },
            onDismiss = { dialog = null }
        )
    }
}

@Composable
private fun AddRow(label: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(LedgerSurfaceElevated.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = accent, fontWeight = FontWeight.Medium)
    }
    HorizontalDivider(color = LedgerDivider)
}

@Composable
private fun ClassRow(
    level: Int,
    title: String,
    subtitle: String,
    accent: Color,
    expanded: Boolean? = null,
    onToggle: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onAdd: (() -> Unit)? = null,
    addLabel: String = "Add"
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when (level) {
                    0 -> LedgerSurface
                    1 -> LedgerSurface.copy(alpha = 0.6f)
                    else -> LedgerBackground
                }
            )
            .then(if (onToggle != null) Modifier.clickable(onClick = onToggle) else Modifier)
            .padding(start = (12 + level * 18).dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (expanded != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = LedgerTextSecondary,
                modifier = Modifier.size(18.dp).rotate(if (expanded) 90f else 0f)
            )
        } else {
            Spacer(
                modifier = Modifier
                    .padding(horizontal = 7.dp)
                    .width(3.dp)
                    .height(18.dp)
                    .background(accent.copy(alpha = 0.6f), RoundedCornerShape(2.dp))
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
            Text(
                text = title,
                style = if (level == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                fontWeight = if (level < 2) FontWeight.Medium else FontWeight.Normal,
                color = if (level == 0) accent else LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = LedgerTextMuted, maxLines = 1)
        }
        if (onAdd != null) RowIcon(Icons.Filled.Add, addLabel, LedgerBlue, onAdd)
        if (onEdit != null) RowIcon(Icons.Filled.Edit, "Edit $title", LedgerTextSecondary, onEdit)
        if (onDelete != null) RowIcon(Icons.Filled.DeleteOutline, "Delete $title", LedgerTextMuted, onDelete)
    }
    HorizontalDivider(color = LedgerDivider.copy(alpha = 0.6f), thickness = 0.5.dp)
}

@Composable
private fun RowIcon(icon: ImageVector, description: String, tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(38.dp)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(options: List<Pair<String, String>>, selectedKey: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (key, label) ->
            val selected = key == selectedKey
            Surface(
                onClick = { onSelect(key) },
                shape = RoundedCornerShape(50),
                color = if (selected) LedgerBlue.copy(alpha = 0.2f) else LedgerSurfaceElevated,
                border = BorderStroke(1.dp, if (selected) LedgerBlue else LedgerDivider)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) LedgerBlue else LedgerTextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun MainGroupDialog(
    existing: MainAccountGroup?,
    onDismiss: () -> Unit,
    onSave: (String, AccountNature) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var nature by remember { mutableStateOf(existing?.accountNature() ?: AccountNature.ASSET) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = { Text(if (existing == null) "Add Main Group" else "Rename Main Group", color = LedgerTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Main Group") },
                    placeholder = { Text("e.g. Others") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("main_group_name_input")
                )
                if (existing == null) {
                    Text("Balances count as", style = MaterialTheme.typography.labelMedium, color = LedgerTextSecondary)
                    ChoiceChips(
                        options = listOf(AccountNature.ASSET.name to "Assets", AccountNature.LIABILITY.name to "Liabilities"),
                        selectedKey = nature.name,
                        onSelect = { nature = AccountNature.valueOf(it) }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name.trim(), nature) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LedgerTextSecondary) } }
    )
}

@Composable
private fun AccountSubGroupDialog(
    bundle: LedgerDataBundle,
    existing: AccountGroup?,
    initialMainGroupId: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var mainId by remember { mutableStateOf(existing?.resolvedMainGroupId() ?: initialMainGroupId) }
    val mains = remember(bundle) { bundle.effectiveMainGroups.filter { !it.archived }.sortedBy { it.sortOrder } }
    val ledgerCount = existing?.let { g -> bundle.activeAccounts.count { it.groupId == g.id } } ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = { Text(if (existing == null) "Add Sub-Group" else "Edit Sub-Group", color = LedgerTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Main Group", style = MaterialTheme.typography.labelMedium, color = LedgerTextSecondary)
                ChoiceChips(options = mains.map { it.id to it.name }, selectedKey = mainId, onSelect = { mainId = it })
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Sub-Group") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_sub_group_name_input")
                )
                if (ledgerCount > 0) {
                    Text(
                        "Its $ledgerCount ${if (ledgerCount == 1) "ledger moves" else "ledgers move"} with it, and their entries stay linked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextMuted
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name.trim(), mainId) }, enabled = name.isNotBlank() && mainId.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LedgerTextSecondary) } }
    )
}

@Composable
private fun IncomeExpenseSubGroupDialog(
    existing: Category?,
    initialType: CategoryType,
    onDismiss: () -> Unit,
    onSave: (String, CategoryType) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var type by remember { mutableStateOf(existing?.categoryType() ?: initialType) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = { Text(if (existing == null) "Add Sub-Group" else "Edit Sub-Group", color = LedgerTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Main Group", style = MaterialTheme.typography.labelMedium, color = LedgerTextSecondary)
                ChoiceChips(
                    options = listOf(CategoryType.INCOME.name to "Income", CategoryType.EXPENSE.name to "Expenses"),
                    selectedKey = type.name,
                    onSelect = { type = CategoryType.valueOf(it) }
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Sub-Group") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ie_sub_group_name_input")
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name.trim(), type) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = LedgerTextSecondary) } }
    )
}
