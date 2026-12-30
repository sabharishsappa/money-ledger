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
        if (!tx.amount.isFinite() || kotlin.math.abs(tx.amount) < com.example.util.LedgerFormatters.MIN_ENTRY_AMOUNT) return "Amount can't be zero"
        if (kotlin.math.abs(tx.amount) > MAX_AMOUNT) return "Amount is too large"
        if (!tx.feeAmount.isFinite() || tx.feeAmount < 0.0) return "Fee can't be negative"
        if (tx.epochDay !in MIN_EPOCH_DAY..MAX_EPOCH_DAY) return "Pick a date between 1970 and 2199"
        if (tx.accountId.isBlank()) return "Please select an account"
        val type = tx.txType()
        if (type == TransactionType.TRANSFER) {
            if (tx.toAccountId.isNullOrBlank()) return "Please select a destination account"
            // Money can move inside one account only between two different taggings
            // (for example from "Home" to "Office"); otherwise it would be a no-op.
            if (tx.toAccountId == tx.accountId) {
                val fromTag = tx.effectiveTagging()?.trim().orEmpty()
                val toTag = tx.effectiveToTagging()?.trim().orEmpty()
                if (fromTag.isEmpty() || toTag.isEmpty() || fromTag.equals(toTag, ignoreCase = true)) {
                    return SAME_ACCOUNT_MESSAGE
                }
            }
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


    // ---------------------------------------------------------------- Account structure editing

    /** Adds or renames a main group. The nature (asset / liability) is guessed from a new name. */
    suspend fun saveMainGroupNamed(bundle: LedgerDataBundle, existingId: String?, name: String, nature: AccountNature?): Result<Unit> {
        val existing = existingId?.let { id -> bundle.effectiveMainGroups.firstOrNull { it.id == id } }
            ?: if (existingId != null) return fail("That main group no longer exists") else null
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return fail("Name can't be empty")
        if (bundle.effectiveMainGroups.any { it.id != existingId && !it.archived && it.name.trim().equals(clean, true) }) {
            return fail("\"$clean\" already exists")
        }
        val sort = existing?.sortOrder ?: ((bundle.effectiveMainGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L)
        val resolved = nature ?: existing?.accountNature() ?: MainAccountGroup.inferNatureFromName(clean)
        return source.saveMainGroup(userId, existingId, clean, resolved, sort)
    }

    suspend fun setMainGroupArchived(bundle: LedgerDataBundle, id: String, archived: Boolean): Result<Unit> {
        if (archived) mainGroupDeleteBlocker(bundle, id)?.let { return fail("Move or archive its sub-groups first") }
        return source.setMainGroupArchived(userId, id, archived)
    }

    /**
     * Adds a sub-group, or renames it / moves it to another main group. Its ledgers move with it
     * and take the new main group's nature, like on the phone.
     */
    suspend fun saveAccountSubGroup(bundle: LedgerDataBundle, existingId: String?, name: String, mainGroupId: String): Result<Unit> {
        val main = bundle.effectiveMainGroups.firstOrNull { it.id == mainGroupId } ?: return fail("Pick a main group")
        val existing = existingId?.let { id -> bundle.accountGroups.firstOrNull { it.id == id } ?: return fail("That sub-group no longer exists") }
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return fail("Name can't be empty")
        if (bundle.accountGroups.any { it.id != existingId && !it.archived && it.resolvedMainGroupId() == main.id && it.name.trim().equals(clean, true) }) {
            return fail("\"$clean\" already exists in ${main.name}")
        }
        val nature = main.accountNature()
        val sort = existing?.sortOrder ?: ((bundle.accountGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L)
        return runCatching {
            source.saveAccountGroup(userId, existingId, clean, nature, sort, main.id).getOrThrow()
            if (existing != null) {
                bundle.accounts.filter { it.groupId == existing.id && it.nature() != nature }.forEach { acc ->
                    source.saveAccount(userId, acc.id, acc.groupId, acc.name, acc.initialBalance, nature, acc.note, acc.sortOrder, acc.includeInNetWorth).getOrThrow()
                }
            }
        }
    }

    suspend fun setAccountSubGroupArchived(bundle: LedgerDataBundle, id: String, archived: Boolean): Result<Unit> {
        if (archived && bundle.accounts.any { it.groupId == id && !it.archived }) return fail("Move or archive its ledgers first")
        return source.setAccountGroupArchived(userId, id, archived)
    }

    /** Adds or edits an account ledger (name, sub-group, opening balance, note, net-worth flag). */
    suspend fun saveAccountLedger(
        bundle: LedgerDataBundle,
        existingId: String?,
        groupId: String,
        name: String,
        openingBalance: Double,
        note: String?,
        includeInNetWorth: Boolean
    ): Result<Unit> {
        val group = bundle.accountGroups.firstOrNull { it.id == groupId } ?: return fail("Pick a sub-group")
        val existing = existingId?.let { id -> bundle.accounts.firstOrNull { it.id == id } ?: return fail("That ledger no longer exists") }
        val clean = name.trim().take(80)
        if (clean.isEmpty()) return fail("Name can't be empty")
        if (!openingBalance.isFinite() || kotlin.math.abs(openingBalance) > MAX_AMOUNT) return fail("Opening balance is not valid")
        if (bundle.accounts.any { it.id != existingId && !it.archived && it.name.trim().equals(clean, true) }) {
            return fail("An account called \"$clean\" already exists")
        }
        val nature = bundle.effectiveMainGroups.firstOrNull { it.id == group.resolvedMainGroupId() }?.accountNature() ?: group.nature()
        val sort = existing?.sortOrder ?: ((bundle.accounts.maxOfOrNull { it.sortOrder } ?: 0L) + 1L)
        return source.saveAccount(userId, existingId, group.id, clean, openingBalance, nature, note, sort, includeInNetWorth)
    }

    suspend fun setAccountLedgerArchived(id: String, archived: Boolean): Result<Unit> =
        source.setAccountArchived(userId, id, archived)

    // ---------------------------------------------------------------- Income & expense structure

    /**
     * Adds an income/expense sub-group, or renames it, recolours it, moves it to another main
     * group or between Income and Expenses (its entries switch type with it).
     */
    suspend fun saveCategorySubGroup(
        bundle: LedgerDataBundle,
        existingId: String?,
        name: String,
        type: CategoryType,
        colorHex: String?,
        mainGroup: String?
    ): Result<Unit> {
        val existing = existingId?.let { id -> bundle.categories.firstOrNull { it.id == id } ?: return fail("That sub-group no longer exists") }
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return fail("Name can't be empty")
        if (bundle.categories.any { it.id != existingId && it.categoryType() == type && it.name.trim().equals(clean, true) }) {
            return fail("\"$clean\" already exists in ${if (type == CategoryType.INCOME) "Income" else "Expenses"}")
        }
        val color = colorHex?.takeIf { Regex("^#[0-9A-Fa-f]{6}$").matches(it) } ?: existing?.colorHex ?: DEFAULT_COLORS[bundle.categories.size % DEFAULT_COLORS.size]
        val sort = existing?.sortOrder ?: ((bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L)
        val group = mainGroup?.trim()?.take(60)?.let { if (it.equals(com.example.data.Category.DEFAULT_MAIN_GROUP, true)) "" else it }
            ?: existing?.mainGroup ?: ""
        return runCatching {
            source.saveCategory(userId, existingId, clean, type, color, existing?.subcategories ?: emptyList(), sort, group).getOrThrow()
            if (existing != null && existing.categoryType() != type) {
                val flipped = if (type == CategoryType.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
                bundle.transactions.filter { it.categoryId == existing.id }.forEach { tx ->
                    source.saveTransaction(userId, tx.id, tx.copy(type = flipped.name)).getOrThrow()
                }
            }
        }
    }

    suspend fun deleteCategorySubGroup(bundle: LedgerDataBundle, id: String): Result<Unit> {
        val cat = bundle.categories.firstOrNull { it.id == id } ?: return fail("That sub-group no longer exists")
        if (cat.subcategories.isNotEmpty() || bundle.transactions.any { it.categoryId == id }) {
            return fail("Only empty, unused sub-groups can be deleted")
        }
        return source.deleteCategory(userId, id)
    }

    suspend fun addCategoryLedger(bundle: LedgerDataBundle, categoryId: String, name: String): Result<Unit> {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return fail("That sub-group no longer exists")
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return fail("Ledger name can't be empty")
        if (cat.subcategories.any { it.trim().equals(clean, true) }) return fail("\"$clean\" already exists under ${cat.name}")
        return saveCategoryLedgers(cat, cat.subcategories + clean)
    }

    /** Renames a ledger; its entries and its budget follow the new name. */
    suspend fun renameCategoryLedger(bundle: LedgerDataBundle, categoryId: String, oldName: String, newName: String): Result<Unit> {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return fail("That sub-group no longer exists")
        val clean = newName.trim().take(60)
        if (clean.isEmpty()) return fail("Ledger name can't be empty")
        val old = cat.subcategories.firstOrNull { it.trim().equals(oldName.trim(), true) } ?: return fail("That ledger no longer exists")
        if (old == clean) return Result.success(Unit)
        if (cat.subcategories.any { it != old && it.trim().equals(clean, true) }) return fail("\"$clean\" already exists under ${cat.name}")
        return runCatching {
            saveCategoryLedgers(cat, cat.subcategories.map { if (it == old) clean else it }).getOrThrow()
            bundle.transactions.filter { it.categoryId == cat.id && it.subcategory?.trim().equals(old.trim(), true) }.forEach { tx ->
                source.saveTransaction(userId, tx.id, tx.copy(subcategory = clean)).getOrThrow()
            }
            bundle.budgets.firstOrNull { it.categoryId == cat.id && it.normalizedSubcategory()?.equals(old.trim(), true) == true }?.let { b ->
                source.saveBudget(userId, cat.id, b.monthlyLimit, clean).getOrThrow()
                source.deleteBudget(userId, b.id).getOrThrow()
            }
        }
    }

    suspend fun deleteCategoryLedger(bundle: LedgerDataBundle, categoryId: String, name: String): Result<Unit> {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return fail("That sub-group no longer exists")
        if (bundle.transactions.any { it.categoryId == categoryId && it.subcategory?.trim().equals(name.trim(), true) }) {
            return fail("This ledger has entries, so it can't be deleted")
        }
        return saveCategoryLedgers(cat, cat.subcategories.filterNot { it.trim().equals(name.trim(), true) })
    }

    private suspend fun saveCategoryLedgers(cat: com.example.data.Category, ledgers: List<String>): Result<Unit> =
        source.saveCategory(userId, cat.id, cat.name, cat.categoryType(), cat.colorHex, ledgers, cat.sortOrder, cat.mainGroup)

    // ---------------------------------------------------------------- Order and moves

    /** What [move] can put in another place in the list. */
    enum class OrderKind { MAIN_GROUP, ACCOUNT_SUB_GROUP, ACCOUNT_LEDGER, CATEGORY }

    /**
     * Moves an item one place up ([up]) or down among its siblings: main groups among main groups,
     * a sub-group inside its main group, a ledger inside its sub-group, an income/expense
     * sub-group inside its main group. The phone, the web page and every report follow this order.
     */
    suspend fun move(bundle: LedgerDataBundle, kind: OrderKind, id: String, up: Boolean): Result<Unit> = runCatching {
        fun <T> swapped(list: List<T>, index: Int): List<T>? {
            val other = if (up) index - 1 else index + 1
            if (index < 0 || other !in list.indices) return null
            return list.toMutableList().also { java.util.Collections.swap(it, index, other) }
        }
        when (kind) {
            OrderKind.MAIN_GROUP -> {
                val list = bundle.effectiveMainGroups.filter { !it.archived }.sortedBy { it.sortOrder }
                val next = swapped(list, list.indexOfFirst { it.id == id }) ?: return@runCatching
                next.forEachIndexed { i, mg ->
                    if (mg.sortOrder != i.toLong()) source.saveMainGroup(userId, mg.id, mg.name, mg.accountNature(), i.toLong()).getOrThrow()
                }
            }
            OrderKind.ACCOUNT_SUB_GROUP -> {
                val group = bundle.accountGroups.firstOrNull { it.id == id } ?: throw LedgerRuleException("That sub-group no longer exists")
                val list = bundle.accountGroups.filter { !it.archived && it.resolvedMainGroupId() == group.resolvedMainGroupId() }.sortedBy { it.sortOrder }
                val next = swapped(list, list.indexOfFirst { it.id == id }) ?: return@runCatching
                val base = list.minOf { it.sortOrder }
                next.forEachIndexed { i, g ->
                    val order = base + i
                    if (g.sortOrder != order) source.saveAccountGroup(userId, g.id, g.name, g.nature(), order, g.resolvedMainGroupId()).getOrThrow()
                }
            }
            OrderKind.ACCOUNT_LEDGER -> {
                val acc = bundle.accounts.firstOrNull { it.id == id } ?: throw LedgerRuleException("That ledger no longer exists")
                val list = bundle.accounts.filter { !it.archived && it.groupId == acc.groupId }.sortedBy { it.sortOrder }
                val next = swapped(list, list.indexOfFirst { it.id == id }) ?: return@runCatching
                val base = list.minOf { it.sortOrder }
                next.forEachIndexed { i, a ->
                    val order = base + i
                    if (a.sortOrder != order) {
                        source.saveAccount(userId, a.id, a.groupId, a.name, a.initialBalance, a.nature(), a.note, order, a.includeInNetWorth).getOrThrow()
                    }
                }
            }
            OrderKind.CATEGORY -> {
                val cat = bundle.categories.firstOrNull { it.id == id } ?: throw LedgerRuleException("That sub-group no longer exists")
                val list = bundle.categories
                    .filter { it.categoryType() == cat.categoryType() && it.mainGroupName().equals(cat.mainGroupName(), true) }
                    .sortedWith(compareBy({ it.sortOrder }, { it.name.lowercase() }))
                val next = swapped(list, list.indexOfFirst { it.id == id }) ?: return@runCatching
                val base = list.minOf { it.sortOrder }
                next.forEachIndexed { i, c ->
                    val order = base + i
                    if (c.sortOrder != order) {
                        source.saveCategory(userId, c.id, c.name, c.categoryType(), c.colorHex, c.subcategories, order, c.mainGroup).getOrThrow()
                    }
                }
            }
        }
    }

    /**
     * Moves a group, sub-group or ledger anywhere in either master, for example an account ledger
     * into Expenses or an income ledger into Assets. Entries are converted on the way (see
     * [com.example.viewmodel.ReclassPlanner]); a move that can't be done changes nothing.
     *
     * @return a short summary of what changed, for the person.
     */
    suspend fun reclassify(
        bundle: LedgerDataBundle,
        item: com.example.viewmodel.ReclassSource,
        target: com.example.viewmodel.ReclassTarget
    ): Result<String> = runCatching {
        val plan = com.example.viewmodel.ReclassPlanner(bundle).plan(item, target)
        plan.error?.let { throw LedgerRuleException(it) }
        applyReclassPlan(bundle, plan)
        plan.summary
    }

    /** Writes a plan worked out by [com.example.viewmodel.ReclassPlanner]. */
    suspend fun applyReclassPlan(bundle: LedgerDataBundle, plan: com.example.viewmodel.ReclassPlan) {
        val data = this.source
        plan.mainGroups.forEach { data.saveMainGroup(userId, it.id, it.name, it.accountNature(), it.sortOrder).getOrThrow() }
        plan.groups.forEach { data.saveAccountGroup(userId, it.id, it.name, it.nature(), it.sortOrder, it.mainGroupId).getOrThrow() }
        plan.accounts.forEach {
            data.saveAccount(userId, it.id, it.groupId, it.name, it.initialBalance, it.nature(), it.note, it.sortOrder, it.includeInNetWorth).getOrThrow()
            if (!it.archived && bundle.accounts.firstOrNull { a -> a.id == it.id }?.archived == true) {
                data.setAccountArchived(userId, it.id, false).getOrThrow()
            }
        }
        plan.categories.forEach {
            data.saveCategory(userId, it.id, it.name, it.categoryType(), it.colorHex, it.subcategories, it.sortOrder, it.mainGroup).getOrThrow()
        }
        plan.transactions.forEach { data.saveTransaction(userId, it.id, it).getOrThrow() }
        plan.deleteAccounts.forEach { data.deleteAccount(userId, it).getOrThrow() }
        plan.deleteGroups.forEach { data.deleteAccountGroup(userId, it).getOrThrow() }
        plan.deleteMainGroups.forEach { data.deleteMainGroup(userId, it).getOrThrow() }
        plan.deleteCategories.forEach { data.deleteCategory(userId, it).getOrThrow() }
        if (plan.needsSubcategories && !bundle.settings.subcategoryEnabled) {
            val st = bundle.settings
            data.updateSettings(
                userId = userId,
                mainCurrencyCode = st.mainCurrencyCode,
                mainCurrencySymbol = st.mainCurrencySymbol,
                subcategoryEnabled = true,
                startScreen = st.startScreen,
                monthlyStartDate = st.monthlyStartDate,
                weeklyStartDay = st.weeklyStartDay
            ).getOrThrow()
        }
    }

    // ---------------------------------------------------------------- Budgets & taggings

    /** Sets a monthly limit for a sub-group (or one of its ledgers). A limit of 0 removes it. */
    suspend fun setBudget(bundle: LedgerDataBundle, categoryId: String, ledger: String?, monthlyLimit: Double): Result<Unit> {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return fail("That sub-group no longer exists")
        if (!monthlyLimit.isFinite() || monthlyLimit < 0 || monthlyLimit > MAX_AMOUNT) return fail("Enter a limit of 0 or more")
        val cleanLedger = ledger?.trim()?.takeIf { it.isNotEmpty() }
        val existing = bundle.budgets.firstOrNull { it.categoryId == cat.id && it.normalizedSubcategory()?.lowercase() == cleanLedger?.lowercase() }
        if (monthlyLimit == 0.0) return existing?.let { source.deleteBudget(userId, it.id) } ?: Result.success(Unit)
        return source.saveBudget(userId, cat.id, monthlyLimit, cleanLedger)
    }

    suspend fun renameTagging(oldTag: String, newTag: String): Result<Int> = source.renameTagging(userId, oldTag, newTag)

    private fun fail(message: String): Result<Unit> = Result.failure(LedgerRuleException(message))

    companion object {
        val DEFAULT_COLORS = listOf("#F06458", "#F4974C", "#F2CC45", "#A5D65A", "#4FD1C5", "#5B9CF6", "#8C7BFF", "#E26BC5")
        const val MAX_AMOUNT = 1_000_000_000_000.0
        const val SAME_ACCOUNT_MESSAGE =
            "Pick two different accounts, or give the From and To sides two different taggings"
        const val MIN_EPOCH_DAY = 0L // 1 Jan 1970
        const val MAX_EPOCH_DAY = 84_000L // around the year 2199
    }
}
