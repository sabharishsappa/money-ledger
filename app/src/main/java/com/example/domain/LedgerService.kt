package com.example.domain

import com.example.data.AccountNature
import com.example.data.CategoryType
import com.example.data.LedgerDataSource
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.TransactionType
import com.example.viewmodel.LedgerDataBundle
import kotlinx.coroutines.flow.first

/** A ledger rule said no. [message] is written for the person and safe to show as is. */
class LedgerRuleException(message: String) : IllegalArgumentException(message)

/**
 * The ledger's business rules in one place, shared by the phone app ([com.example.viewmodel.LedgerViewModel])
 * and the Wi-Fi web access server ([com.example.web.LedgerWebApi]), so an entry saved from a
 * computer passes exactly the same checks as one saved on the phone.
 *
 * Both talk to the same [LedgerDataSource] (the Room database), and Room's observable queries
 * refresh the phone's screens on their own when the web side writes.
 */
class LedgerService(
    private val source: LedgerDataSource,
    val userId: String
) {

    /** Everything in the ledger right now, with the same derived totals the app screens use. */
    suspend fun snapshot(): LedgerDataBundle = LedgerDataBundle(
        settings = source.observeSettings(userId).first(),
        mainGroups = source.observeMainGroups(userId).first(),
        accountGroups = source.observeAccountGroups(userId).first(),
        accounts = source.observeAccounts(userId).first(),
        categories = source.observeCategories(userId).first(),
        transactions = source.observeTransactions(userId).first(),
        budgets = source.observeBudgets(userId).first(),
        notes = source.observeNotes(userId).first()
    )

    suspend fun ensureInitialized(): Result<Unit> = source.ensureInitialized(userId)

    // ---------------------------------------------------------------- Entries

    /**
     * Checks an entry before it is saved. Without [bundle] only the entry's own fields are
     * checked (fast, what the phone's form needs since it only offers valid choices); with a
     * [bundle] the accounts, sub-group and ledger it points at must exist too, which is what a
     * request from a browser needs.
     *
     * @return null when the entry is fine, otherwise the reason it can't be saved.
     */
    fun validateTransaction(
        tx: LedgerTransaction,
        bundle: LedgerDataBundle? = null,
        existing: LedgerTransaction? = null
    ): String? {
        if (!tx.amount.isFinite() || tx.amount <= 0.0) return "Amount must be greater than zero"
        if (tx.amount > MAX_AMOUNT) return "Amount is too large"
        if (!tx.feeAmount.isFinite() || tx.feeAmount < 0.0) return "Fee can't be negative"
        if (tx.epochDay !in MIN_EPOCH_DAY..MAX_EPOCH_DAY) return "Pick a date between 1970 and 2199"
        if (tx.accountId.isBlank()) return "Please select an account"
        val type = tx.txType()
        if (type == TransactionType.TRANSFER) {
            if (tx.toAccountId.isNullOrBlank()) return "Please select a destination account"
            if (tx.toAccountId == tx.accountId) return "Pick two different accounts for a transfer"
        }
        if (bundle == null) return null

        val accountsById = bundle.accounts.associateBy { it.id }
        fun accountProblem(id: String?, role: String): String? {
            val account = accountsById[id] ?: return "That ${role}account no longer exists"
            // An archived account stays allowed on an entry that already used it.
            val alreadyUsed = existing != null && (existing.accountId == id || existing.toAccountId == id)
            return if (account.archived && !alreadyUsed) "\"${account.name}\" is archived" else null
        }
        accountProblem(tx.accountId, if (type == TransactionType.TRANSFER) "from " else "")?.let { return it }
        if (type == TransactionType.TRANSFER) {
            accountProblem(tx.toAccountId, "to ")?.let { return it }
            return null
        }

        val categoryId = tx.categoryId?.takeIf { it.isNotBlank() } ?: return null
        val category = bundle.categories.firstOrNull { it.id == categoryId }
            ?: return "That sub-group no longer exists"
        val wanted = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        if (category.categoryType() != wanted) {
            return "\"${category.name}\" is an ${category.categoryType().name.lowercase()} sub-group"
        }
        val ledger = tx.subcategory?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val known = category.subcategories.any { it.trim().equals(ledger, ignoreCase = true) } ||
            (existing?.categoryId == categoryId && existing.subcategory?.trim().equals(ledger, ignoreCase = true))
        return if (known) null else "\"$ledger\" is not a ledger of \"${category.name}\""
    }

    /**
     * Saves a new entry ([existingId] null) or replaces an existing one. Pass [bundle] to also
     * check the accounts and categories it refers to (see [validateTransaction]).
     */
    suspend fun saveTransaction(
        existingId: String?,
        tx: LedgerTransaction,
        bundle: LedgerDataBundle? = null
    ): Result<Unit> {
        val existing = existingId?.let { id -> bundle?.transactions?.firstOrNull { it.id == id } }
        if (bundle != null && existingId != null && existing == null) {
            return Result.failure(LedgerRuleException("That entry no longer exists"))
        }
        validateTransaction(tx, bundle, existing)?.let { return Result.failure(LedgerRuleException(it)) }
        val normalized = if (bundle != null && tx.txType() != TransactionType.TRANSFER) {
            tx.copy(subcategory = canonicalLedgerName(bundle, tx.categoryId, tx.subcategory), toAccountId = null)
        } else if (tx.txType() == TransactionType.TRANSFER) {
            tx.copy(categoryId = null, subcategory = null)
        } else {
            tx
        }
        return source.saveTransaction(userId, existingId, normalized)
    }

    suspend fun copyTransaction(tx: LedgerTransaction): Result<Unit> =
        saveTransaction(null, tx.copy(id = ""))

    suspend fun deleteTransaction(transactionId: String): Result<Unit> =
        source.deleteTransaction(userId, transactionId)

    private fun canonicalLedgerName(bundle: LedgerDataBundle, categoryId: String?, ledger: String?): String? {
        val clean = ledger?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val category = bundle.categories.firstOrNull { it.id == categoryId } ?: return clean
        return category.subcategories.firstOrNull { it.trim().equals(clean, ignoreCase = true) } ?: clean
    }

    // ---------------------------------------------------------------- Account structure

    suspend fun saveMainGroup(
        existingId: String?,
        name: String,
        nature: AccountNature?,
        sortOrder: Long
    ): Result<Unit> {
        val clean = name.trim()
        if (clean.isEmpty()) return Result.failure(LedgerRuleException("Name can't be empty"))
        val resolved = nature ?: MainAccountGroup.inferNatureFromName(clean)
        return source.saveMainGroup(userId, existingId, clean, resolved, sortOrder)
    }

    /** Why a main group can't be deleted yet, or null when it can. */
    fun mainGroupDeleteBlocker(bundle: LedgerDataBundle, mainGroupId: String): String? =
        if (bundle.accountGroups.any { it.resolvedMainGroupId() == mainGroupId && !it.archived }) {
            "Move or delete its sub-groups first"
        } else null

    /** Why an account sub-group can't be deleted yet, or null when it can. */
    fun accountSubGroupDeleteBlocker(bundle: LedgerDataBundle, groupId: String): String? =
        if (bundle.accounts.any { it.groupId == groupId }) "Move or delete its ledgers first" else null

    /** Why an account ledger can't be deleted, or null when no entry uses it. */
    fun accountLedgerDeleteBlocker(bundle: LedgerDataBundle, accountId: String): String? =
        if (bundle.transactions.any { it.accountId == accountId || it.toAccountId == accountId }) {
            "This ledger has entries, so it can't be deleted"
        } else null

    suspend fun deleteMainGroup(bundle: LedgerDataBundle, mainGroupId: String): Result<Unit> =
        mainGroupDeleteBlocker(bundle, mainGroupId)?.let { Result.failure(LedgerRuleException(it)) }
            ?: source.deleteMainGroup(userId, mainGroupId)

    suspend fun deleteAccountSubGroup(bundle: LedgerDataBundle, groupId: String): Result<Unit> =
        accountSubGroupDeleteBlocker(bundle, groupId)?.let { Result.failure(LedgerRuleException(it)) }
            ?: source.deleteAccountGroup(userId, groupId)

    suspend fun deleteAccountLedger(bundle: LedgerDataBundle, accountId: String): Result<Unit> =
        accountLedgerDeleteBlocker(bundle, accountId)?.let { Result.failure(LedgerRuleException(it)) }
            ?: source.deleteAccount(userId, accountId)

    companion object {
        const val MAX_AMOUNT = 1_000_000_000_000.0
        const val MIN_EPOCH_DAY = 0L // 1 Jan 1970
        const val MAX_EPOCH_DAY = 84_000L // around the year 2199
    }
}
