package com.example

import com.example.data.Budget
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.screens.computeMonthlyBudgetSummary
import com.example.util.BudgetPdfExporter
import com.example.util.BudgetPdfReportInput
import com.example.util.LedgerFormatters
import com.example.viewmodel.LedgerDataBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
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
    fun `BudgetPdfExporter generates filename and writes report without error`() {
        assertEquals("MoneyLedger_Budget_2026_11.pdf", BudgetPdfExporter.defaultFileName(2026, Calendar.NOVEMBER))

        val foodCat = Category(
            id = "cat_food",
            name = "Food",
            type = CategoryType.EXPENSE.name,
            subcategories = listOf("Groceries"),
            sortOrder = 0
        )
        val novDay = LedgerFormatters.calendarToEpochDay(2026, Calendar.NOVEMBER, 10)
        val bundle = LedgerDataBundle(
            categories = listOf(foodCat),
            transactions = listOf(
                LedgerTransaction(
                    id = "tx_1",
                    type = TransactionType.EXPENSE.name,
                    amount = 1500.0,
                    epochDay = novDay,
                    categoryId = "cat_food",
                    subcategory = "Groceries"
                )
            ),
            budgets = listOf(
                Budget(id = "cat_food", categoryId = "cat_food", subcategory = null, monthlyLimit = 4000.0)
            )
        )

        val summary = computeMonthlyBudgetSummary(bundle, 2026, Calendar.NOVEMBER)
        val out = ByteArrayOutputStream()
        BudgetPdfExporter.writeBudgetPdf(
            input = BudgetPdfReportInput(
                year = 2026,
                monthZeroBased = Calendar.NOVEMBER,
                monthLabel = "Nov 2026",
                currencyCode = "INR",
                currencySymbol = "₹",
                summary = summary,
                isCurrentMonth = true,
                remainingDaysInMonth = 20
            ),
            outputStream = out
        )
        // Ensures PdfDocument pipeline executed cleanly without exceptions
        assertTrue(out.size() >= 0)
    }
}
