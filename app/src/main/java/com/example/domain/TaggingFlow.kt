package com.example.domain

import com.example.data.LedgerTransaction
import com.example.data.TransactionType

/**
 * How one entry moves the running balance of a tagging-filtered report.
 *
 * Income adds and expense subtracts. A transfer only moves money when it crosses the
 * filter boundary: money leaving a selected tagging for an unselected one (or untagged)
 * counts as an outflow including the fee, money arriving counts as an inflow, and a
 * transfer that stays on one side only costs its fee.
 *
 * Tagging keys are lowercase; [untaggedKey] stands for an empty tagging.
 * An empty [selectedKeys] means "All": then any tagged side counts as selected.
 *
 * Shared by the phone's Transactions details report and the web API, so both show the
 * same cumulative balance.
 */
object TaggingFlow {
    data class Delta(val signed: Double, val directional: Boolean)

    fun delta(
        tx: LedgerTransaction,
        selectedKeys: Set<String>,
        untaggedKey: String
    ): Delta = when (tx.txType()) {
        TransactionType.INCOME -> Delta(tx.amount, false)
        TransactionType.EXPENSE -> Delta(-tx.amount, false)
        TransactionType.TRANSFER -> {
            val fromKey = tx.effectiveTagging()?.lowercase() ?: untaggedKey
            val toKey = tx.effectiveToTagging()?.lowercase() ?: untaggedKey
            val fromIn = if (selectedKeys.isEmpty()) fromKey != untaggedKey else fromKey in selectedKeys
            val toIn = if (selectedKeys.isEmpty()) toKey != untaggedKey else toKey in selectedKeys
            when {
                toIn && !fromIn -> Delta(tx.amount, true)
                fromIn && !toIn -> Delta(-(tx.amount + tx.feeAmount), true)
                else -> Delta(-tx.feeAmount, false)
            }
        }
    }
}
