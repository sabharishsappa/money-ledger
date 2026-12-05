package com.example.viewmodel

import com.example.data.Account
import com.example.util.LedgerWorkbookUtil.LedgerCategory

/** What is being edited in the unified ledger editor. */
sealed interface LedgerEditSource {
    data class AccountLedger(val account: Account) : LedgerEditSource
    data class CategoryLedger(val categoryId: String, val ledgerName: String) : LedgerEditSource
}

/** The 4 levels chosen in the ledger editor, plus the account-only details. */
data class LedgerEditRequest(
    val category: LedgerCategory,
    val mainGroup: String,
    val subGroup: String,
    val name: String,
    val openingBalance: Double = 0.0,
    val includeInNetWorth: Boolean = true
)
