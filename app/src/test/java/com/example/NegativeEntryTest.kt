package com.example

import com.example.data.Account
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.util.LedgerBackupManager
import com.example.util.LedgerExcelImporter
import com.example.util.LedgerFormatters
import com.example.util.LedgerWorkbookUtil
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.MonthlyInsightsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Entries with a negative amount: typing them, showing them and importing them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NegativeEntryTest {

    private val card = Account(id = "acc_card", groupId = "g", name = "Amazon Card")
    private val bank = Account(id = "acc_bank", groupId = "g", name = "HDFC Bank")
    private val shopping = Category(id = "c_shop", name = "Shopping", type = CategoryType.EXPENSE.name, subcategories = listOf("Household"))
    private val bundle = LedgerDataBundle(accounts = listOf(card, bank), categories = listOf(shopping))

    private fun import(csv: String) =
        LedgerExcelImporter.parseStream(csv.byteInputStream(), "entries.csv", bundle).getOrThrow()

    @Test
    fun `amount field accepts one leading minus`() {
        assertEquals("-500", LedgerFormatters.cleanAmountInput("-500"))
        assertEquals("-500.25", LedgerFormatters.cleanAmountInput("\u2212500.25"))
        assertEquals("-", LedgerFormatters.cleanAmountInput("-"))
        assertEquals("500", LedgerFormatters.cleanAmountInput("5-00"))
        assertNull(LedgerFormatters.cleanAmountInput("1.2.3"))
        assertEquals("-12345678901234", LedgerFormatters.cleanAmountInput("-123456789012345678"))
    }

    @Test
    fun `sign button switches back and forth`() {
        assertEquals("-500", LedgerFormatters.toggleAmountSign("500"))
        assertEquals("500", LedgerFormatters.toggleAmountSign("-500"))
        assertEquals("-", LedgerFormatters.toggleAmountSign(""))
    }

    @Test
    fun `entries show their minus, balances still do not`() {
        assertEquals("\u2212499.00", LedgerFormatters.entryAmount(-499.0))
        assertEquals("499.00", LedgerFormatters.entryAmount(499.0))
        assertEquals("0", LedgerFormatters.entryWhole(-0.2))
        assertEquals("499.00", LedgerFormatters.formatAmount(-499.0))
    }

    @Test
    fun `import with a Type column keeps a negative entry negative`() {
        val header = "Date of Transaction,Type,From Account,From Tag,To Account,To Tag,Note 1,Note 2,Description,Amount,Fee,Repeat,Favorite\n"
        val result = import(
            header +
                "09/12/2026,Expense,Amazon Card,,Household,,Refund,,,-499,,,\n" +
                "09/12/2026,Transfer,HDFC Bank,,Amazon Card,,Reversal,,,-1000,,,\n"
        )
        val (refund, reversal) = result.transactions
        assertEquals(TransactionType.EXPENSE, refund.type)
        assertEquals(-499.0, refund.amount, 0.001)
        assertEquals("acc_card", refund.existingAccountId)
        assertEquals("Household", refund.subcategory)
        assertEquals(-1000.0, reversal.amount, 0.001)
        assertEquals("acc_bank", reversal.existingAccountId)
        assertEquals("acc_card", reversal.existingToAccountId)
        assertTrue(result.warnings.toString(), result.warnings.isEmpty())
    }

    @Test
    fun `negative entries survive Excel export and import, and backup and restore`() {
        val day = LedgerFormatters.calendarToEpochDay(2026, 11, 9)
        val entries = listOf(
            LedgerTransaction(id = "a", type = TransactionType.EXPENSE.name, amount = -499.5, epochDay = day, accountId = card.id, categoryId = shopping.id, subcategory = "Household"),
            LedgerTransaction(id = "b", type = TransactionType.TRANSFER.name, amount = -1000.0, feeAmount = 5.0, epochDay = day, timestampMillis = 1, accountId = bank.id, toAccountId = card.id)
        )
        val full = bundle.copy(transactions = entries)

        val workbook = java.io.ByteArrayOutputStream().also { LedgerWorkbookUtil.writeWorkbook(full, it) }.toByteArray()
        val sheet = LedgerWorkbookUtil.splitWorkbook(workbook).entries!!
        val imported = LedgerExcelImporter.parseStream(sheet.inputStream(), "x.xlsx", bundle).getOrThrow().transactions
        assertEquals(entries.map { it.type to it.amount }, imported.map { it.type.name to it.amount })
        assertEquals(listOf("acc_card", "acc_bank"), imported.map { it.existingAccountId })
        assertEquals("acc_card", imported[1].existingToAccountId)
        assertEquals(5.0, imported[1].feeAmount, 0.001)

        val restored = LedgerBackupManager.parseBackupString(LedgerBackupManager.buildBackupJson(full), "test").getOrThrow()
        assertEquals(entries.map { it.id to it.amount }, restored.snapshot.transactions.map { it.id to it.amount })
    }

    @Test
    fun `import without a type still reads the minus as direction`() {
        val result = import("Date,From Account,To Account,Note,Amount\n09/12/2026,HDFC Bank,Amazon Card,Pay,-1000\n")
        val tx = result.transactions.single()
        assertEquals(1000.0, tx.amount, 0.001)
        assertEquals("acc_card", tx.existingAccountId)
        assertEquals("acc_bank", tx.existingToAccountId)
    }

    @Test
    fun `a refund lowers the month's spending and raises the balance`() {
        val day = LedgerFormatters.calendarToEpochDay(2026, 11, 9)
        fun expense(id: String, amount: Double) = LedgerTransaction(
            id = id, type = TransactionType.EXPENSE.name, amount = amount, epochDay = day,
            accountId = bank.id, categoryId = shopping.id, subcategory = "Household"
        )
        val b = bundle.copy(transactions = listOf(expense("a", 1200.0), expense("b", -200.0)))
        val insights = MonthlyInsightsCalculator.compute(b, 2026, 11, day)
        assertEquals(1000.0, insights.expense, 0.001)
        assertEquals(-1000.0, b.accountBalances.getValue(bank.id), 0.001)
    }
}
