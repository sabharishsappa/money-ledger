package com.example

import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.TransactionType
import com.example.util.LedgerWorkbookUtil
import com.example.util.LedgerWorkbookUtil.AccountMasterRow
import com.example.util.LedgerWorkbookUtil.IncomeExpenseMasterRow
import com.example.util.MasterImportPlanner
import com.example.viewmodel.LedgerDataBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MasterWorkbookTest {

    private val assets = MainAccountGroup(id = MainAccountGroup.DEFAULT_ASSETS_ID, name = "Assets", nature = AccountNature.ASSET.name, sortOrder = 0)
    private val liabilities = MainAccountGroup(id = MainAccountGroup.DEFAULT_LIABILITIES_ID, name = "Liabilities", nature = AccountNature.LIABILITY.name, sortOrder = 1)
    private val bankGroup = AccountGroup(id = "grp_bank", mainGroupId = assets.id, name = "Bank Accounts", groupType = AccountNature.ASSET.name, sortOrder = 0)
    private val loanGroup = AccountGroup(id = "grp_loans", mainGroupId = liabilities.id, name = "Loans", groupType = AccountNature.LIABILITY.name, sortOrder = 1)
    private val hdfc = Account(id = "acc_hdfc", groupId = bankGroup.id, name = "HDFC Bank", accountType = AccountNature.ASSET.name)
    private val homeLoan = Account(id = "acc_home", groupId = loanGroup.id, name = "Home Loan", accountType = AccountNature.LIABILITY.name)
    private val salary = Category(id = "cat_salary", name = "Salary Income", type = CategoryType.INCOME.name, subcategories = listOf("Salary (A)"))
    private val home = Category(id = "cat_home", name = "Home Expenses", type = CategoryType.EXPENSE.name, subcategories = listOf("Groceries", "Rent"), sortOrder = 1)

    private fun bundle(accounts: List<Account> = listOf(hdfc, homeLoan)) = LedgerDataBundle(
        mainGroups = listOf(assets, liabilities),
        accountGroups = listOf(bankGroup, loanGroup),
        accounts = accounts,
        categories = listOf(salary, home),
        transactions = listOf(
            LedgerTransaction(id = "t1", type = TransactionType.EXPENSE.name, amount = 500.0, epochDay = 20000, accountId = hdfc.id, categoryId = home.id, subcategory = "Groceries")
        )
    )

    private fun export(b: LedgerDataBundle): ByteArray =
        ByteArrayOutputStream().also { LedgerWorkbookUtil.writeWorkbook(b, it) }.toByteArray()

    private fun sheetNames(bytes: ByteArray): String {
        ZipInputStream(bytes.inputStream()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                if (e.name == "xl/workbook.xml") return zis.readBytes().toString(Charsets.UTF_8)
            }
        }
        return ""
    }

    @Test
    fun `mass export has three separate sheets`() {
        val xml = sheetNames(export(bundle()))
        assertTrue(xml.contains("name=\"Entries Data\""))
        assertTrue(xml.contains("name=\"Accounts Master\""))
        assertTrue(xml.contains("name=\"Income &amp; Expenses Master\""))
    }

    @Test
    fun `export then import round-trips both masters`() {
        val split = LedgerWorkbookUtil.splitWorkbook(export(bundle()))
        assertNotNull(split.entries)

        val accounts = LedgerWorkbookUtil.parseAccountsMaster(split.accountsMaster!!)
        assertTrue(accounts.errors.toString(), accounts.errors.isEmpty())
        assertEquals(
            listOf(Triple("Assets", "Bank Accounts", "HDFC Bank"), Triple("Liabilities", "Loans", "Home Loan")),
            accounts.rows.map { Triple(it.mainGroup, it.subGroup, it.ledger) }
        )
        // No opening balances in the app, so the master has exactly the three columns.
        assertTrue(accounts.rows.all { it.openingBalance == null })

        val ie = LedgerWorkbookUtil.parseIncomeExpenseMaster(split.incomeExpenseMaster!!)
        assertTrue(ie.errors.isEmpty())
        assertEquals(3, ie.rows.size)
        assertEquals(CategoryType.INCOME, ie.rows.first().type)
        assertEquals("Salary (A)", ie.rows.first().ledger)

        // Re-importing the same file into the same data changes nothing.
        val b = bundle()
        assertEquals(0, MasterImportPlanner.planAccounts(b, accounts.rows).changeCount)
        assertEquals(0, MasterImportPlanner.planIncomeExpense(b, ie.rows).changeCount)
    }

    @Test
    fun `opening balances are exported in a fourth column only when present`() {
        val b = bundle(listOf(hdfc.copy(initialBalance = 2500.0), homeLoan))
        val rows = LedgerWorkbookUtil.parseAccountsMaster(LedgerWorkbookUtil.splitWorkbook(export(b)).accountsMaster!!).rows
        assertEquals(2500.0, rows.first { it.ledger == "HDFC Bank" }.openingBalance!!, 0.001)
    }

    @Test
    fun `accounts plan creates new items, moves misplaced ones and flags repeats`() {
        val rows = listOf(
            AccountMasterRow(2, "Assets", "Bank Accounts", "HDFC Bank"),
            AccountMasterRow(3, "Others", "Deposits", "Rent Deposit"),
            AccountMasterRow(4, "Assets", "Investments", "Home Loan"),
            AccountMasterRow(5, "Assets", "Bank Accounts", "HDFC Bank")
        )
        val plan = MasterImportPlanner.planAccounts(bundle(), rows)
        assertEquals(listOf("Others"), plan.newMainGroups.map { it.name })
        assertEquals(listOf("Deposits", "Investments"), plan.newSubGroups.map { it.name })
        assertEquals(listOf("Rent Deposit"), plan.newLedgers.map { it.ledger })
        assertEquals(listOf("acc_home"), plan.movedLedgers.map { it.accountId })
        assertEquals(1, plan.unchangedLedgers)
        assertEquals(1, plan.duplicateRows.size)
    }

    @Test
    fun `income and expense plan moves a ledger between sub-groups`() {
        val rows = listOf(
            IncomeExpenseMasterRow(2, CategoryType.EXPENSE, "Other Expenses", "Groceries"),
            IncomeExpenseMasterRow(3, CategoryType.EXPENSE, "Home Expenses", "Rent"),
            IncomeExpenseMasterRow(4, CategoryType.INCOME, "Other Income", "Interest")
        )
        val plan = MasterImportPlanner.planIncomeExpense(bundle(), rows)
        assertEquals(listOf("Other Expenses", "Other Income"), plan.newSubGroups.map { it.name })
        assertEquals(listOf("Groceries"), plan.movedLedgers.map { it.ledger })
        assertEquals("cat_home", plan.movedLedgers.single().fromCategoryId)
        assertEquals(listOf("Interest"), plan.newLedgers.map { it.ledger })
        assertEquals(1, plan.unchangedLedgers)
    }

    @Test
    fun `income and expense master rejects a main group that is not Income or Expenses`() {
        val csv = "Main Group,Sub-Group,Ledger Name\nIncome,Salary Income,Bonus\nAssets,Bank Accounts,HDFC\nExpenses,,Rent\n"
        val result = LedgerWorkbookUtil.parseIncomeExpenseMaster(csv.toByteArray())
        assertEquals(1, result.rows.size)
        assertEquals(2, result.errors.size)
        assertTrue(result.errors[0].contains("row 3"))
    }
}
