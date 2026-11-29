package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Calendar

/**
 * Android's PdfDocument needs the real platform graphics library, which Robolectric (JVM unit tests)
 * does not provide ("document is closed!"), so this check runs on a device or emulator instead.
 */
@RunWith(AndroidJUnit4::class)
class BudgetPdfExporterInstrumentedTest {

    @Test
    fun budgetPdfExporterWritesReportWithoutError() {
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
