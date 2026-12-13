package com.example

import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.domain.TaggingFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaggingFlowTest {
    private val untagged = "__UNTAGGED__"

    private fun transfer(from: String?, to: String?, amount: Double = 1000.0, fee: Double = 10.0) = LedgerTransaction(
        id = "t",
        type = TransactionType.TRANSFER.name,
        amount = amount,
        feeAmount = fee,
        accountId = "a",
        toAccountId = "b",
        tagging = from,
        toTagging = to
    )

    @Test
    fun transferOutOfSelectedTaggingLowersBalance() {
        val d = TaggingFlow.delta(transfer("Home", null), setOf("home"), untagged)
        assertEquals(-1010.0, d.signed, 0.001)
        assertTrue(d.directional)
    }

    @Test
    fun transferIntoSelectedTaggingRaisesBalance() {
        val d = TaggingFlow.delta(transfer(null, "Home"), setOf("home"), untagged)
        assertEquals(1000.0, d.signed, 0.001)
        assertTrue(d.directional)
    }

    @Test
    fun transferInsideOneTaggingOnlyCostsTheFee() {
        val d = TaggingFlow.delta(transfer("Home", "Home"), setOf("home"), untagged)
        assertEquals(-10.0, d.signed, 0.001)
        assertFalse(d.directional)
    }

    @Test
    fun untaggedFilterSeesTheOtherDirection() {
        val d = TaggingFlow.delta(transfer("Home", null), setOf(untagged), untagged)
        assertEquals(1000.0, d.signed, 0.001)
    }

    @Test
    fun noFilterTreatsAnyTaggedSideAsInside() {
        assertEquals(-1010.0, TaggingFlow.delta(transfer("Home", null), emptySet(), untagged).signed, 0.001)
        assertEquals(-10.0, TaggingFlow.delta(transfer(null, null), emptySet(), untagged).signed, 0.001)
    }

    @Test
    fun incomeAndExpenseKeepTheirSign() {
        val inc = LedgerTransaction(type = TransactionType.INCOME.name, amount = 50.0)
        val exp = LedgerTransaction(type = TransactionType.EXPENSE.name, amount = 20.0)
        assertEquals(50.0, TaggingFlow.delta(inc, setOf("home"), untagged).signed, 0.001)
        assertEquals(-20.0, TaggingFlow.delta(exp, setOf("home"), untagged).signed, 0.001)
    }
}
