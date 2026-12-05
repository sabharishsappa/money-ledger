package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.util.LedgerExcelImporter
import com.example.util.LedgerImportPreview
import com.example.util.LedgerWorkbookUtil
import com.example.util.MasterImportPlanner
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import com.example.viewmodel.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Locale

/** Everything the Mass Import preview shows; nothing has been saved yet. */
internal data class MassImportPlan(
    val fileName: String,
    val split: LedgerWorkbookUtil.SplitWorkbook,
    val accountRows: List<LedgerWorkbookUtil.AccountMasterRow>,
    val accountErrors: List<String>,
    val accountsPlan: MasterImportPlanner.AccountsPlan?,
    val incomeExpenseRows: List<LedgerWorkbookUtil.IncomeExpenseMasterRow>,
    val incomeExpenseErrors: List<String>,
    val incomeExpensePlan: MasterImportPlanner.IncomeExpensePlan?,
    val newEntryCount: Int,
    val duplicateEntryCount: Int,
    val entryWarnings: List<String>,
    /** Ledgers or sub-groups used in Entries Data that are in neither the app nor the masters. */
    val unknownInEntries: List<String>
) {
    val problems: List<String>
        get() = accountErrors + (accountsPlan?.duplicateRows.orEmpty()) +
            incomeExpenseErrors + (incomeExpensePlan?.duplicateRows.orEmpty()) + entryWarnings
    val hasAnythingToImport: Boolean
        get() = (accountsPlan?.changeCount ?: 0) > 0 || (incomeExpensePlan?.changeCount ?: 0) > 0 || newEntryCount > 0
}

internal fun dedupeTransactions(preview: LedgerImportPreview, bundle: LedgerDataBundle): Pair<LedgerImportPreview, Int> {
    val byDay = bundle.transactions.groupBy { it.epochDay }
    val kept = preview.transactions.filterNot { t ->
        LedgerWorkbookUtil.isLikelyDuplicate(
            type = t.type,
            epochDay = t.epochDay,
            amount = t.amount,
            accountId = t.existingAccountId,
            toAccountId = t.existingToAccountId,
            note = t.note,
            existing = byDay
        )
    }
    return preview.copy(transactions = kept) to (preview.transactions.size - kept.size)
}

internal fun buildMassImportPlan(
    fileName: String,
    split: LedgerWorkbookUtil.SplitWorkbook,
    bundle: LedgerDataBundle
): MassImportPlan {
    val accounts = split.accountsMaster?.let { LedgerWorkbookUtil.parseAccountsMaster(it) }
    val incomeExpense = split.incomeExpenseMaster?.let { LedgerWorkbookUtil.parseIncomeExpenseMaster(it) }
    val entries = split.entries?.let {
        LedgerExcelImporter.parseStream(java.io.ByteArrayInputStream(it), fileName, bundle).getOrNull()
    }
    val (deduped, duplicates) = entries?.let { dedupeTransactions(it, bundle) } ?: (null to 0)

    fun lower(v: String) = v.trim().lowercase(Locale.US)
    val masterLedgers = accounts?.rows.orEmpty().map { lower(it.ledger) }.toSet()
    val masterSubGroups = incomeExpense?.rows.orEmpty().map { lower(it.subGroup) }.toSet()
    val unknown = buildList {
        entries?.newAccountNames.orEmpty().filter { lower(it) !in masterLedgers }.forEach { add(it) }
        (entries?.newExpenseCategoryNames.orEmpty() + entries?.newIncomeCategoryNames.orEmpty())
            .filter { lower(it) !in masterSubGroups }
            .forEach { add(it) }
    }.distinctBy { lower(it) }

    return MassImportPlan(
        fileName = fileName,
        split = split,
        accountRows = accounts?.rows.orEmpty(),
        accountErrors = accounts?.errors.orEmpty(),
        accountsPlan = accounts?.let { MasterImportPlanner.planAccounts(bundle, it.rows) },
        incomeExpenseRows = incomeExpense?.rows.orEmpty(),
        incomeExpenseErrors = incomeExpense?.errors.orEmpty(),
        incomeExpensePlan = incomeExpense?.let { MasterImportPlanner.planIncomeExpense(bundle, it.rows) },
        newEntryCount = deduped?.transactions?.size ?: 0,
        duplicateEntryCount = duplicates,
        entryWarnings = entries?.warnings.orEmpty(),
        unknownInEntries = unknown
    )
}

/** Saves a previewed Mass Import: both masters first, then the entries (skipping duplicates). */
internal suspend fun runMassImport(viewModel: LedgerViewModel, plan: MassImportPlan): String {
    fun latest(): LedgerDataBundle? = (viewModel.uiState.value as? UiState.Success)?.data

    suspend fun settle(previous: LedgerDataBundle) {
        kotlinx.coroutines.withTimeoutOrNull(5_000) {
            viewModel.uiState.first { st -> (st as? UiState.Success)?.data?.let { it !== previous } == true }
        }
    }

    suspend fun awaitResult(block: ((Boolean) -> Unit) -> Unit): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            block { ok -> if (cont.isActive) cont.resumeWith(Result.success(ok)) }
        }

    var failed = false
    val masterChanges = (plan.accountsPlan?.changeCount ?: 0) + (plan.incomeExpensePlan?.changeCount ?: 0)
    if (masterChanges > 0) {
        val b = latest() ?: return "Data is still loading. Please try again."
        val ok = awaitResult { cb -> viewModel.applyMasters(b, plan.accountRows, plan.incomeExpenseRows, onComplete = cb) }
        if (ok) settle(b) else failed = true
    }

    var txAdded = 0
    var txSkipped = 0
    if (!failed) plan.split.entries?.let { bytes ->
        val b = latest() ?: return "Data is still loading. Please try again."
        val parsed = withContext(Dispatchers.IO) {
            LedgerExcelImporter.parseStream(java.io.ByteArrayInputStream(bytes), plan.fileName, b).getOrNull()
        }
        if (parsed != null) {
            val (preview, skipped) = dedupeTransactions(parsed, b)
            txSkipped = skipped
            if (preview.transactions.isNotEmpty()) {
                val ok = awaitResult { cb -> viewModel.importExcelTransactions(b, preview, onComplete = cb) }
                if (ok) txAdded = preview.transactions.size else failed = true
            }
        }
    }

    val summary = buildList {
        if (masterChanges > 0) add("$masterChanges master changes")
        add("$txAdded entries")
    }.joinToString(prefix = "Imported ") + if (txSkipped > 0) " ($txSkipped duplicates skipped)" else ""
    return if (failed) "Import stopped with an error. $summary" else summary
}

@Composable
internal fun MassImportPreviewDialog(
    plan: MassImportPlan,
    isImporting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        containerColor = LedgerSurface,
        title = { Text("Mass Import preview", color = LedgerTextPrimary) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())
            ) {
                Text(plan.fileName, style = MaterialTheme.typography.labelSmall, color = LedgerTextMuted)
                Spacer(modifier = Modifier.height(6.dp))

                plan.accountsPlan?.let { ap ->
                    SectionTitle(LedgerWorkbookUtil.SHEET_ACCOUNTS_MASTER)
                    Line("${ap.newMainGroups.size} new main groups, ${ap.newSubGroups.size} new sub-groups, ${ap.newLedgers.size} new ledgers")
                    if (ap.movedSubGroups.isNotEmpty() || ap.movedLedgers.isNotEmpty()) {
                        Line("${ap.movedSubGroups.size} sub-groups and ${ap.movedLedgers.size} ledgers will move to match the master")
                    }
                    if (ap.balanceUpdates.isNotEmpty()) Line("${ap.balanceUpdates.size} opening balances will be updated")
                    Line("${ap.unchangedLedgers} ledgers already match", muted = true)
                } ?: Line("No Accounts Master sheet in this file", muted = true)

                Spacer(modifier = Modifier.height(4.dp))
                plan.incomeExpensePlan?.let { ip ->
                    SectionTitle(LedgerWorkbookUtil.SHEET_INCOME_EXPENSE_MASTER)
                    Line("${ip.newSubGroups.size} new sub-groups, ${ip.newLedgers.size} new ledgers")
                    if (ip.movedLedgers.isNotEmpty()) Line("${ip.movedLedgers.size} ledgers will move to match the master (with their entries)")
                    Line("${ip.unchangedLedgers} ledgers already match", muted = true)
                } ?: Line("No Income & Expenses Master sheet in this file", muted = true)

                Spacer(modifier = Modifier.height(4.dp))
                if (plan.split.entries != null) {
                    SectionTitle(LedgerWorkbookUtil.SHEET_ENTRIES)
                    Line("${plan.newEntryCount} new entries")
                    if (plan.duplicateEntryCount > 0) Line("${plan.duplicateEntryCount} entries already in the app will be skipped", muted = true)
                    if (plan.unknownInEntries.isNotEmpty()) {
                        Line(
                            "Not in any master, will be created: " + plan.unknownInEntries.take(6).joinToString() +
                                if (plan.unknownInEntries.size > 6) " +${plan.unknownInEntries.size - 6} more" else "",
                            color = LedgerCoral
                        )
                    }
                } else {
                    Line("No Entries Data sheet in this file", muted = true)
                }

                val problems = plan.problems
                if (problems.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionTitle("${problems.size} rows will be skipped")
                    problems.take(8).forEach { Line(it, color = LedgerCoral) }
                    if (problems.size > 8) Line("…and ${problems.size - 8} more", muted = true)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Masters are applied first, then entries. Nothing is duplicated.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextMuted
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isImporting && plan.hasAnythingToImport,
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = LedgerGreen),
                modifier = Modifier.testTag("mass_import_confirm_button")
            ) {
                Text(if (isImporting) "Importing…" else "Import", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(enabled = !isImporting, onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = LedgerTextPrimary)
}

@Composable
private fun Line(text: String, muted: Boolean = false, color: Color? = null) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color ?: if (muted) LedgerTextMuted else LedgerTextSecondary
    )
}
