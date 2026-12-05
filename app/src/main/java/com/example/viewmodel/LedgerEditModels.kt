package com.example.viewmodel

import com.example.data.Account

/** The two separate classification masters. They are never combined. */
enum class LedgerMaster(val label: String) {
    ACCOUNTS("Accounts"),
    INCOME_EXPENSE("Income & Expenses")
}

/** What is being edited in the ledger editor. */
sealed interface LedgerEditSource {
    data class AccountLedger(val account: Account) : LedgerEditSource
    data class CategoryLedger(val categoryId: String, val ledgerName: String) : LedgerEditSource
}

/**
 * The 3 levels chosen in the ledger editor: Main Group, Sub-Group and Ledger, inside one master.
 * For the Income & Expenses master the Main Group is "Income" or "Expenses".
 */
data class LedgerEditRequest(
    val master: LedgerMaster,
    val mainGroup: String,
    val subGroup: String,
    val name: String,
    val openingBalance: Double = 0.0,
    val includeInNetWorth: Boolean = true,
    /** False = keep the old ledger and its entries as they are, and create the ledger as new. */
    val applyToExisting: Boolean = true
)
