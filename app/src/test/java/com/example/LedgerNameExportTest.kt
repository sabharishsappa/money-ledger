package com.example

import com.example.data.Account
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.util.LedgerExcelExporter
import com.example.viewmodel.LedgerDataBundle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LedgerNameExportTest {

    private val bank = Account(id = "acc_bank", name = "HDFC Bank")
    private val salary = Category(id = "cat_salary", name = "Salary Income", type = CategoryType.INCOME.name, subcategories = listOf("Salary (A)"))
    private val other = Category(id = "cat_other", name = "Other Income", type = CategoryType.INCOME.name)
    private val home = Category(id = "cat_home", name = "Home", type = CategoryType.EXPENSE.name, subcategories = listOf("Groceries", "Misc"))
    private val office = Category(id = "cat_office", name = "Office", type = CategoryType.EXPENSE.name, subcategories = listOf("Misc"))

    private fun tx(id: String, type: TransactionType, cat: Category, sub: String?) = LedgerTransaction(
        id = id, type = type.name, amount = 100.0, epochDay = 20000, accountId = bank.id, categoryId = cat.id, subcategory = sub
    )

    private fun rows(vararg txs: LedgerTransaction) = LedgerExcelExporter.buildExportRows(
        LedgerDataBundle(accounts = listOf(bank), categories = listOf(salary, other, home, office), transactions = txs.toList())
    )

    @Test
    fun incomeLedgerIsExportedByLedgerNameOnly() {
        assertEquals("Salary (A)", rows(tx("t1", TransactionType.INCOME, salary, "Salary (A)")).single().fromAccount)
    }

    @Test
    fun expenseLedgerIsExportedByLedgerNameOnly() {
        assertEquals("Groceries", rows(tx("t1", TransactionType.EXPENSE, home, "Groceries")).single().toAccount)
    }

    @Test
    fun missingLedgerUsesSubGroupName() {
        assertEquals("Other Income", rows(tx("t1", TransactionType.INCOME, other, null)).single().fromAccount)
    }

    @Test
    fun ledgerNameSharedByTwoSubGroupsKeepsSubGroupPrefix() {
        assertEquals("Office / Misc", rows(tx("t1", TransactionType.EXPENSE, office, "Misc")).single().toAccount)
    }
}
