package com.example.util

import com.example.data.AccountNature
import com.example.data.CategoryType
import com.example.util.LedgerWorkbookUtil.AccountMasterRow
import com.example.util.LedgerWorkbookUtil.IncomeExpenseMasterRow
import com.example.viewmodel.LedgerDataBundle
import java.util.Locale
import kotlin.math.abs

/**
 * Works out what importing a master sheet will change, before anything is saved, so the import
 * preview can show it and the save step can apply exactly that. Matching ignores case.
 *
 * The masters are the source of truth: a ledger or sub-group that already exists but sits somewhere
 * else in the master is moved there (its entries follow it), never duplicated.
 */
object MasterImportPlanner {

    private fun key(v: String) = v.trim().lowercase(Locale.US)

    data class NewMainGroup(val name: String, val nature: AccountNature)
    data class NewSubGroup(val mainGroup: String, val name: String)
    data class MovedSubGroup(val groupId: String, val name: String, val toMainGroup: String)
    data class MovedLedger(val accountId: String, val name: String, val toMainGroup: String, val toSubGroup: String)
    data class BalanceUpdate(val accountId: String, val name: String, val openingBalance: Double)

    data class AccountsPlan(
        val newMainGroups: List<NewMainGroup> = emptyList(),
        val newSubGroups: List<NewSubGroup> = emptyList(),
        val newLedgers: List<AccountMasterRow> = emptyList(),
        val movedSubGroups: List<MovedSubGroup> = emptyList(),
        val movedLedgers: List<MovedLedger> = emptyList(),
        val balanceUpdates: List<BalanceUpdate> = emptyList(),
        val unchangedLedgers: Int = 0,
        val duplicateRows: List<String> = emptyList()
    ) {
        val changeCount: Int
            get() = newMainGroups.size + newSubGroups.size + newLedgers.size +
                movedSubGroups.size + movedLedgers.size + balanceUpdates.size
    }

    fun planAccounts(bundle: LedgerDataBundle, rows: List<AccountMasterRow>): AccountsPlan {
        val mainNames = bundle.effectiveMainGroups.filter { !it.archived }.associateBy { key(it.name) }
        val groupsByName = bundle.activeGroups.associateBy { key(it.name) }
        val accountsByName = bundle.activeAccounts.associateBy { key(it.name) }

        val newMain = LinkedHashMap<String, NewMainGroup>()
        val newSub = LinkedHashMap<String, NewSubGroup>()
        val movedSub = LinkedHashMap<String, MovedSubGroup>()
        val newLedgers = mutableListOf<AccountMasterRow>()
        val moved = mutableListOf<MovedLedger>()
        val balances = mutableListOf<BalanceUpdate>()
        val duplicates = mutableListOf<String>()
        val seenLedgers = HashMap<String, Int>()
        val subOwner = HashMap<String, String>()
        var unchanged = 0

        rows.forEach { row ->
            val mainKey = key(row.mainGroup)
            if (mainKey !in mainNames && mainKey !in newMain) {
                newMain[mainKey] = NewMainGroup(row.mainGroup.trim(), LedgerWorkbookUtil.natureForMainGroupName(row.mainGroup))
            }
            if (row.subGroup.isBlank()) return@forEach

            val subKey = key(row.subGroup)
            val owner = subOwner[subKey]
            if (owner != null && owner != mainKey) {
                duplicates += "Accounts Master row ${row.rowNumber}: Sub-Group \"${row.subGroup}\" is already listed under another Main Group."
                return@forEach
            }
            subOwner[subKey] = mainKey
            val existingGroup = groupsByName[subKey]
            if (existingGroup == null) {
                newSub.getOrPut(subKey) { NewSubGroup(row.mainGroup.trim(), row.subGroup.trim()) }
            } else if (key(bundle.mainGroupNameFor(existingGroup)) != mainKey && subKey !in movedSub) {
                movedSub[subKey] = MovedSubGroup(existingGroup.id, existingGroup.name, row.mainGroup.trim())
            }

            if (row.ledger.isBlank()) return@forEach
            val ledgerKey = key(row.ledger)
            val firstRow = seenLedgers[ledgerKey]
            if (firstRow != null) {
                duplicates += "Accounts Master row ${row.rowNumber}: ledger \"${row.ledger}\" is repeated (first on row $firstRow)."
                return@forEach
            }
            seenLedgers[ledgerKey] = row.rowNumber
            val existing = accountsByName[ledgerKey]
            if (existing == null) {
                newLedgers += row
            } else {
                val currentGroup = bundle.accountGroups.firstOrNull { it.id == existing.groupId }
                var changed = false
                if (currentGroup == null || key(currentGroup.name) != subKey) {
                    moved += MovedLedger(existing.id, existing.name, row.mainGroup.trim(), row.subGroup.trim())
                    changed = true
                }
                val ob = row.openingBalance
                if (ob != null && abs(ob - existing.initialBalance) >= 0.005) {
                    balances += BalanceUpdate(existing.id, existing.name, ob)
                    changed = true
                }
                if (!changed) unchanged++
            }
        }
        return AccountsPlan(
            newMainGroups = newMain.values.toList(),
            newSubGroups = newSub.values.toList(),
            newLedgers = newLedgers,
            movedSubGroups = movedSub.values.toList(),
            movedLedgers = moved,
            balanceUpdates = balances,
            unchangedLedgers = unchanged,
            duplicateRows = duplicates
        )
    }

    data class NewCategory(val type: CategoryType, val name: String)
    data class MovedCategoryLedger(
        val fromCategoryId: String,
        val ledger: String,
        val toType: CategoryType,
        val toSubGroup: String
    )

    data class IncomeExpensePlan(
        val newSubGroups: List<NewCategory> = emptyList(),
        val newLedgers: List<IncomeExpenseMasterRow> = emptyList(),
        val movedLedgers: List<MovedCategoryLedger> = emptyList(),
        val unchangedLedgers: Int = 0,
        val duplicateRows: List<String> = emptyList()
    ) {
        val changeCount: Int get() = newSubGroups.size + newLedgers.size + movedLedgers.size
    }

    fun planIncomeExpense(bundle: LedgerDataBundle, rows: List<IncomeExpenseMasterRow>): IncomeExpensePlan {
        val categoriesByKey = bundle.categories.associateBy { it.categoryType() to key(it.name) }
        val newSubs = LinkedHashMap<Pair<CategoryType, String>, NewCategory>()
        val newLedgers = mutableListOf<IncomeExpenseMasterRow>()
        val moved = mutableListOf<MovedCategoryLedger>()
        val duplicates = mutableListOf<String>()
        val seenLedgers = HashMap<Pair<CategoryType, String>, Int>()
        var unchanged = 0

        rows.forEach { row ->
            val catKey = row.type to key(row.subGroup)
            val target = categoriesByKey[catKey]
            if (target == null) newSubs.getOrPut(catKey) { NewCategory(row.type, row.subGroup.trim()) }
            if (row.ledger.isBlank()) return@forEach

            val ledgerKey = row.type to key(row.ledger)
            val firstRow = seenLedgers[ledgerKey]
            if (firstRow != null) {
                duplicates += "Income & Expenses Master row ${row.rowNumber}: ledger \"${row.ledger}\" is repeated (first on row $firstRow)."
                return@forEach
            }
            seenLedgers[ledgerKey] = row.rowNumber
            if (target != null && target.subcategories.any { key(it) == key(row.ledger) }) {
                unchanged++
                return@forEach
            }
            val elsewhere = bundle.categories.firstOrNull { c ->
                c.categoryType() == row.type && c.id != target?.id && c.subcategories.any { key(it) == key(row.ledger) }
            }
            if (elsewhere != null) {
                val actualName = elsewhere.subcategories.first { key(it) == key(row.ledger) }
                moved += MovedCategoryLedger(elsewhere.id, actualName, row.type, row.subGroup.trim())
            } else {
                newLedgers += row
            }
        }
        return IncomeExpensePlan(
            newSubGroups = newSubs.values.toList(),
            newLedgers = newLedgers,
            movedLedgers = moved,
            unchangedLedgers = unchanged,
            duplicateRows = duplicates
        )
    }
}
