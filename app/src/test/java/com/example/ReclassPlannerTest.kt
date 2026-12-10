package com.example

import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.TransactionType
import com.example.viewmodel.ClassLevel
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.ReclassPlanner
import com.example.viewmodel.ReclassSource
import com.example.viewmodel.ReclassTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReclassPlannerTest {

    private val assets = MainAccountGroup(id = "mg_a", name = "Assets", nature = AccountNature.ASSET.name, sortOrder = 0)
    private val liabilities = MainAccountGroup(id = "mg_l", name = "Liabilities", nature = AccountNature.LIABILITY.name, sortOrder = 1)
    private val bankGroup = AccountGroup(id = "grp_bank", mainGroupId = "mg_a", name = "Bank", groupType = AccountNature.ASSET.name)
    private val hdfc = Account(id = "acc_hdfc", groupId = "grp_bank", name = "HDFC", accountType = AccountNature.ASSET.name)

    private var counter = 0
    private fun planner(bundle: LedgerDataBundle) = ReclassPlanner(bundle) { prefix -> "${prefix}_n${++counter}" }

    private fun tx(id: String, type: TransactionType, account: String, cat: String? = null, sub: String? = null, to: String? = null) =
        LedgerTransaction(id = id, type = type.name, amount = 100.0, accountId = account, categoryId = cat, subcategory = sub, toAccountId = to)

    @Test
    fun `expense sub-group with ledgers and plain entries moves to accounts as a sub-group`() {
        val deposits = Category(id = "cat_dep", name = "Deposits", type = CategoryType.EXPENSE.name, subcategories = listOf("Rent deposit", "FD"))
        val bundle = LedgerDataBundle(
            mainGroups = listOf(assets, liabilities),
            accountGroups = listOf(bankGroup),
            accounts = listOf(hdfc),
            categories = listOf(deposits),
            transactions = listOf(
                tx("t1", TransactionType.EXPENSE, "acc_hdfc", "cat_dep", "Rent deposit"),
                tx("t2", TransactionType.EXPENSE, "acc_hdfc", "cat_dep", "FD"),
                tx("t3", TransactionType.EXPENSE, "acc_hdfc", "cat_dep", null)
            )
        )
        val plan = planner(bundle).plan(
            ReclassSource.IncomeExpenseSubGroup(deposits),
            ReclassTarget(level = ClassLevel.SUB_GROUP, mainGroup = "Assets", name = "Deposits")
        )
        assertNull(plan.error)
        val group = plan.groups.single { it.name == "Deposits" }
        assertEquals("mg_a", group.mainGroupId)
        val names = plan.accounts.filter { it.groupId == group.id }.map { it.name }.toSet()
        assertEquals(setOf("Rent deposit", "FD", "Deposits"), names)
        assertEquals(3, plan.transactions.size)
        assertTrue(plan.transactions.all { it.txType() == TransactionType.TRANSFER && it.accountId == "acc_hdfc" && it.categoryId == null })
        val plainEntry = plan.transactions.single { it.id == "t3" }
        assertEquals("Deposits", plan.accounts.single { it.id == plainEntry.toAccountId }.name)
        assertEquals(listOf("cat_dep"), plan.deleteCategories)
    }

    @Test
    fun `account ledger with only incoming transfers becomes an expense ledger`() {
        val wallet = Account(id = "acc_w", groupId = "grp_bank", name = "Food wallet", accountType = AccountNature.ASSET.name)
        val bundle = LedgerDataBundle(
            mainGroups = listOf(assets, liabilities),
            accountGroups = listOf(bankGroup),
            accounts = listOf(hdfc, wallet),
            transactions = listOf(tx("t1", TransactionType.TRANSFER, "acc_hdfc", to = "acc_w"))
        )
        val plan = planner(bundle).plan(
            ReclassSource.AccountLedger(wallet),
            ReclassTarget(level = ClassLevel.LEDGER, mainGroup = "Expenses", name = "Food wallet", subGroup = "")
        )
        assertNull(plan.error)
        val cat = plan.categories.single()
        assertEquals("Food wallet", cat.name) // blank sub-group = ledger is its own sub-group
        val moved = plan.transactions.single()
        assertEquals(TransactionType.EXPENSE, moved.txType())
        assertEquals(cat.id, moved.categoryId)
        assertEquals(listOf("acc_w"), plan.deleteAccounts)
    }

    @Test
    fun `account paying for other entries cannot become an expense`() {
        val bundle = LedgerDataBundle(
            mainGroups = listOf(assets, liabilities),
            accountGroups = listOf(bankGroup),
            accounts = listOf(hdfc),
            categories = listOf(Category(id = "cat_food", name = "Food", type = CategoryType.EXPENSE.name)),
            transactions = listOf(tx("t1", TransactionType.EXPENSE, "acc_hdfc", "cat_food"))
        )
        val plan = planner(bundle).plan(
            ReclassSource.AccountLedger(hdfc),
            ReclassTarget(level = ClassLevel.LEDGER, mainGroup = "Expenses", name = "HDFC", subGroup = "Bank")
        )
        assertNotNull(plan.error)
        assertTrue(plan.transactions.isEmpty())
    }

    @Test
    fun `sub-group moves to another main group in place and takes its nature`() {
        val bundle = LedgerDataBundle(
            mainGroups = listOf(assets, liabilities),
            accountGroups = listOf(bankGroup),
            accounts = listOf(hdfc)
        )
        val plan = planner(bundle).plan(
            ReclassSource.AccountSubGroup(bankGroup),
            ReclassTarget(level = ClassLevel.SUB_GROUP, mainGroup = "Liabilities", name = "Cards")
        )
        assertNull(plan.error)
        val g = plan.groups.single()
        assertEquals("grp_bank", g.id)
        assertEquals("Cards", g.name)
        assertEquals("mg_l", g.mainGroupId)
        assertEquals(AccountNature.LIABILITY, plan.accounts.single { it.id == "acc_hdfc" }.nature())
        assertTrue(plan.deleteGroups.isEmpty())
    }

    @Test
    fun `income ledger flips to expenses and entries change type`() {
        val salary = Category(id = "cat_sal", name = "Salary", type = CategoryType.INCOME.name, subcategories = listOf("Refund"))
        val bundle = LedgerDataBundle(
            mainGroups = listOf(assets, liabilities),
            accountGroups = listOf(bankGroup),
            accounts = listOf(hdfc),
            categories = listOf(salary),
            transactions = listOf(tx("t1", TransactionType.INCOME, "acc_hdfc", "cat_sal", "Refund"))
        )
        val plan = planner(bundle).plan(
            ReclassSource.IncomeExpenseLedger("cat_sal", "Refund"),
            ReclassTarget(level = ClassLevel.LEDGER, mainGroup = "Expenses", name = "Refund", subGroup = "Shopping")
        )
        assertNull(plan.error)
        val shopping = plan.categories.single { it.name == "Shopping" }
        assertEquals(listOf("Refund"), shopping.subcategories)
        assertTrue(plan.categories.single { it.id == "cat_sal" }.subcategories.isEmpty())
        assertEquals(TransactionType.EXPENSE, plan.transactions.single().txType())
        assertEquals(1, plan.convertedEntries)
    }

    @Test
    fun `income account with a reversal moves to income and the reversal becomes an expense`() {
        val salaryAcc = Account(id = "acc_sal", groupId = "grp_bank", name = "Salary", accountType = AccountNature.ASSET.name)
        val bundle = LedgerDataBundle(
            mainGroups = listOf(assets, liabilities),
            accountGroups = listOf(bankGroup),
            accounts = listOf(hdfc, salaryAcc),
            transactions = listOf(
                tx("t1", TransactionType.TRANSFER, "acc_sal", to = "acc_hdfc"),
                tx("t2", TransactionType.TRANSFER, "acc_hdfc", to = "acc_sal")
            )
        )
        val plan = planner(bundle).plan(
            ReclassSource.AccountLedger(salaryAcc),
            ReclassTarget(level = ClassLevel.LEDGER, mainGroup = "Income", name = "Salary", subGroup = "")
        )
        assertNull(plan.error)
        val t1 = plan.transactions.single { it.id == "t1" }
        val t2 = plan.transactions.single { it.id == "t2" }
        assertEquals(TransactionType.INCOME, t1.txType())
        assertEquals("acc_hdfc", t1.accountId)
        assertEquals(TransactionType.EXPENSE, t2.txType())
        assertEquals("acc_hdfc", t2.accountId)
        assertEquals(2, plan.categories.size)
        assertEquals(listOf("acc_sal"), plan.deleteAccounts)
    }
}
