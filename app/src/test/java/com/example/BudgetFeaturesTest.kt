package com.example

import com.example.data.Budget
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.screens.computeMonthlyBudgetSummary
import com.example.util.BudgetPdfExporter
import com.example.util.LedgerFormatters
import com.example.viewmodel.LedgerDataBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BudgetFeaturesTest {

    @Test
    fun `computeMonthlyBudgetSummary tracks group and ledger budgets without double counting`() {
        val year = 2026
        val month = Calendar.NOVEMBER
        val novDay1 = LedgerFormatters.calendarToEpochDay(year, month, 5)
        val novDay2 = LedgerFormatters.calendarToEpochDay(year, month, 12)
        val octDay = LedgerFormatters.calendarToEpochDay(year, Calendar.OCTOBER, 10)

        val foodCat = Category(
            id = "cat_food",
            name = "Food",
            type = CategoryType.EXPENSE.name,
            subcategories = listOf("Groceries", "Dining Out"),
            sortOrder = 0
        )
        val travelCat = Category(
            id = "cat_travel",
            name = "Travel",
            type = CategoryType.EXPENSE.name,
            subcategories = listOf("Fuel"),
            sortOrder = 1
        )

        val budgets = listOf(
            Budget(id = "cat_food", categoryId = "cat_food", subcategory = null, monthlyLimit = 5000.0),
            Budget(id = "cat_food__groceries", categoryId = "cat_food", subcategory = "Groceries", monthlyLimit = 2000.0)
        )

        val txs = listOf(
            LedgerTransaction(
                id = "t1",
                type = TransactionType.EXPENSE.name,
                amount = 2400.0,
                epochDay = novDay1,
                categoryId = "cat_food",
                subcategory = "Groceries"
            ),
            LedgerTransaction(
                id = "t2",
                type = TransactionType.EXPENSE.name,
                amount = 1800.0,
                epochDay = novDay2,
                categoryId = "cat_food",
                subcategory = "Dining Out"
            ),
            LedgerTransaction(
                id = "t3",
                type = TransactionType.EXPENSE.name,
                amount = 900.0,
                epochDay = novDay2,
                categoryId = "cat_travel",
                subcategory = "Fuel"
            ),
            LedgerTransaction(
                id = "t4_prev_month",
                type = TransactionType.EXPENSE.name,
                amount = 5000.0,
                epochDay = octDay,
                categoryId = "cat_food",
                subcategory = "Groceries"
            )
        )

        val bundle = LedgerDataBundle(
            categories = listOf(foodCat, travelCat),
            transactions = txs,
            budgets = budgets
        )

        val summary = computeMonthlyBudgetSummary(bundle, year, month)

        assertEquals(5000.0, summary.totalBudgeted, 0.01)
        assertEquals(4200.0, summary.totalSpentInBudgeted, 0.01)
        assertEquals(5100.0, summary.totalMonthExpense, 0.01)
        assertEquals(2, summary.budgetedItems.size)
        assertEquals(1, summary.overBudgetCount)
        assertEquals(1, summary.nearLimitCount)
        assertFalse(summary.isOverBudget)
        assertTrue(summary.isNearLimit)

        val groceriesProgress = summary.budgetedItems.first { it.isLedgerLevel }
        assertEquals("Groceries", groceriesProgress.displayTitle)
        assertEquals(2400.0, groceriesProgress.spent, 0.01)
        assertTrue(groceriesProgress.isOverBudget)

        val foodProgress = summary.budgetedItems.first { !it.isLedgerLevel }
        assertEquals("Food", foodProgress.displayTitle)
        assertEquals(4200.0, foodProgress.spent, 0.01)
        assertTrue(foodProgress.isNearLimit)
    }

    @Test
    fun `BudgetPdfExporter generates the expected filename`() {
        // Writing the PDF itself needs the real Android graphics library, so that part is
        // covered by BudgetPdfExporterInstrumentedTest on a device.
        assertEquals("MoneyLedger_Budget_2026_11.pdf", BudgetPdfExporter.defaultFileName(2026, Calendar.NOVEMBER))
    }
}
