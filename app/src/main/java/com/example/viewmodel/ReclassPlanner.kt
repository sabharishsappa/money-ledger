package com.example.viewmodel

import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.TransactionType
import java.util.Locale
import java.util.UUID

/** The level an item sits at in either master: Main Group → Sub-Group → Ledger. */
enum class ClassLevel(val label: String) {
    MAIN_GROUP("Main Group"),
    SUB_GROUP("Sub-Group"),
    LEDGER("Ledger")
}

/** The item being edited on the manage screen (or from a ledger's own screen). */
sealed interface ReclassSource {
    data class AccountMainGroup(val group: MainAccountGroup) : ReclassSource
    data class AccountSubGroup(val group: AccountGroup) : ReclassSource
    data class AccountLedger(val account: Account) : ReclassSource
    data class IncomeExpenseSubGroup(val category: Category) : ReclassSource
    data class IncomeExpenseLedger(val categoryId: String, val ledgerName: String) : ReclassSource

    val level: ClassLevel
        get() = when (this) {
            is AccountMainGroup -> ClassLevel.MAIN_GROUP
            is AccountSubGroup, is IncomeExpenseSubGroup -> ClassLevel.SUB_GROUP
            is AccountLedger, is IncomeExpenseLedger -> ClassLevel.LEDGER
        }
}

/**
 * Where the item should end up.
 * - [mainGroup]: an Accounts main group name (new names are created) or "Income" / "Expenses".
 *   Ignored when [level] is MAIN_GROUP: then [name] is the main group itself.
 * - [subGroup]: only for LEDGER. Blank = the ledger is its own sub-group (same name).
 */
data class ReclassTarget(
    val level: ClassLevel,
    val mainGroup: String,
    val name: String,
    val subGroup: String = "",
    val nature: AccountNature? = null,
    val openingBalance: Double? = null,
    val includeInNetWorth: Boolean? = null
)

/** Everything to write, worked out in memory first so a blocked move changes nothing. */
data class ReclassPlan(
    val mainGroups: List<MainAccountGroup> = emptyList(),
    val groups: List<AccountGroup> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val transactions: List<LedgerTransaction> = emptyList(),
    val deleteAccounts: List<String> = emptyList(),
    val deleteGroups: List<String> = emptyList(),
    val deleteMainGroups: List<String> = emptyList(),
    val deleteCategories: List<String> = emptyList(),
    val needsSubcategories: Boolean = false,
    val convertedEntries: Int = 0,
    val summary: String = "",
    val error: String? = null
)

/**
 * Moves any group, sub-group or ledger to any level and main group across both masters,
 * converting entries on the way:
 * - Expense ledger → Account: the entry becomes a transfer from its paying account into the new account.
 * - Income ledger → Account: a transfer from the new account into the receiving account.
 * - Account → Expense / Income: the reverse. Transfers that can't be read that way block the move.
 * - Entries with no ledger under a sub-group use the sub-group's name as their ledger.
 */
class ReclassPlanner(
    private val bundle: LedgerDataBundle,
    private val newId: (String) -> String = { prefix ->
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    }
) {
    private fun key(v: String?) = v.orEmpty().trim().lowercase(Locale.US)

    private val mains = LinkedHashMap<String, MainAccountGroup>()
    private val groups = LinkedHashMap<String, AccountGroup>()
    private val accounts = LinkedHashMap<String, Account>()
    private val cats = LinkedHashMap<String, Category>()
    private val txs = LinkedHashMap<String, LedgerTransaction>()

    private val dirtyMains = LinkedHashSet<String>()
    private val dirtyGroups = LinkedHashSet<String>()
    private val dirtyAccounts = LinkedHashSet<String>()
    private val dirtyCats = LinkedHashSet<String>()
    private val dirtyTxs = LinkedHashSet<String>()
    private val deletedAccounts = LinkedHashSet<String>()
    private val deletedGroups = LinkedHashSet<String>()
    private val deletedMains = LinkedHashSet<String>()
    private val deletedCats = LinkedHashSet<String>()

    /** Containers used as a destination; never cleaned up as "emptied". */
    private val destGroups = HashSet<String>()
    private val destMains = HashSet<String>()
    private val destCats = HashSet<String>()

    private var needsSubcategories = false
    private var converted = 0
    private val blocked = mutableListOf<String>()

    init {
        bundle.effectiveMainGroups.forEach { mains[it.id] = it }
        bundle.accountGroups.forEach { groups[it.id] = it }
        bundle.accounts.forEach { accounts[it.id] = it }
        bundle.categories.forEach { cats[it.id] = it }
        bundle.transactions.forEach { txs[it.id] = it }
    }

    // ---------------- Leaves ----------------

    private sealed interface Leaf {
        val subName: String
        val ledgerName: String
    }

    private data class AccLeaf(val accountId: String, override val subName: String, override val ledgerName: String) : Leaf

    /** [sub] blank = entries with no ledger directly under the sub-group. */
    private data class CatLeaf(val categoryId: String, val sub: String, override val subName: String) : Leaf {
        override val ledgerName: String get() = sub.ifBlank { subName }
    }

    private fun accountHasEntries(id: String) = txs.values.any { it.accountId == id || it.toAccountId == id }

    private fun accountLeavesOfGroup(g: AccountGroup): List<Leaf> =
        accounts.values
            .filter { it.groupId == g.id && (!it.archived || accountHasEntries(it.id)) }
            .sortedBy { it.sortOrder }
            .map { AccLeaf(it.id, g.name, it.name) }

    private fun catTxSubMatches(tx: LedgerTransaction, catId: String, sub: String): Boolean {
        if (tx.categoryId != catId) return false
        val s = tx.subcategory?.trim().orEmpty()
        return if (sub.isBlank()) s.isEmpty() else s.equals(sub.trim(), ignoreCase = true)
    }

    private fun leavesOfCategory(cat: Category): List<Leaf> {
        val names = LinkedHashMap<String, String>()
        cat.subcategories.forEach { s -> if (s.isNotBlank()) names.putIfAbsent(key(s), s.trim()) }
        txs.values.filter { it.categoryId == cat.id }.forEach { tx ->
            val s = tx.subcategory?.trim().orEmpty()
            if (s.isNotEmpty()) names.putIfAbsent(key(s), s)
        }
        val leaves = names.values.map<String, Leaf> { CatLeaf(cat.id, it, cat.name) }.toMutableList()
        val hasBlank = txs.values.any { catTxSubMatches(it, cat.id, "") }
        if (hasBlank || leaves.isEmpty()) leaves += CatLeaf(cat.id, "", cat.name)
        return leaves
    }

    // ---------------- Resolvers ----------------

    private fun ieTypeOf(name: String): CategoryType? = when (key(name)) {
        "income" -> CategoryType.INCOME
        "expenses", "expense" -> CategoryType.EXPENSE
        else -> null
    }

    private fun mainFor(name: String, nature: AccountNature?): MainAccountGroup {
        val existing = mains.values.firstOrNull { !it.archived && it.id !in deletedMains && key(it.name) == key(name) }
        val result = if (existing != null) {
            if (nature != null && existing.accountNature() != nature) {
                existing.copy(nature = nature.name).also { mains[it.id] = it; dirtyMains += it.id }
            } else existing
        } else {
            MainAccountGroup(
                id = newId("mg"),
                name = name.trim().take(60),
                nature = (nature ?: MainAccountGroup.inferNatureFromName(name)).name,
                sortOrder = (mains.values.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
            ).also { mains[it.id] = it; dirtyMains += it.id }
        }
        destMains += result.id
        return result
    }

    private fun groupFor(main: MainAccountGroup, name: String): AccountGroup {
        val nature = main.accountNature()
        val existing = groups.values.firstOrNull {
            !it.archived && it.id !in deletedGroups && it.resolvedMainGroupId() == main.id && key(it.name) == key(name)
        }
        val result = if (existing != null) {
            if (existing.nature() != nature || existing.mainGroupId.isBlank()) {
                existing.copy(groupType = nature.name, mainGroupId = main.id).also { groups[it.id] = it; dirtyGroups += it.id }
            } else existing
        } else {
            AccountGroup(
                id = newId("grp"),
                mainGroupId = main.id,
                name = name.trim().take(60),
                groupType = nature.name,
                sortOrder = (groups.values.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
            ).also { groups[it.id] = it; dirtyGroups += it.id }
        }
        destGroups += result.id
        return result
    }

    private fun categoryFor(type: CategoryType, name: String): Category {
        val existing = cats.values.firstOrNull { it.id !in deletedCats && it.categoryType() == type && key(it.name) == key(name) }
        val result = existing ?: Category(
            id = newId("cat"),
            name = name.trim().take(60),
            type = type.name,
            colorHex = com.example.ui.theme.ChartColorHexes[cats.size % com.example.ui.theme.ChartColorHexes.size],
            subcategories = emptyList(),
            sortOrder = (cats.values.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
        ).also { cats[it.id] = it; dirtyCats += it.id }
        destCats += result.id
        return result
    }

    private fun accountIn(groupId: String, name: String, exclude: String?): Account? =
        accounts.values.firstOrNull {
            it.groupId == groupId && !it.archived && it.id != exclude && it.id !in deletedAccounts && key(it.name) == key(name)
        }

    private fun putTx(tx: LedgerTransaction, countAsConverted: Boolean) {
        txs[tx.id] = tx
        dirtyTxs += tx.id
        if (countAsConverted) converted++
    }

    private fun putCat(cat: Category) {
        cats[cat.id] = cat
        dirtyCats += cat.id
    }

    private fun addSub(catId: String, ledger: String) {
        if (ledger.isBlank()) return
        val cat = cats.getValue(catId)
        if (cat.subcategories.none { it.equals(ledger, ignoreCase = true) }) {
            putCat(cat.copy(subcategories = cat.subcategories + ledger.trim()))
        }
        needsSubcategories = true
    }

    private fun removeSub(catId: String, ledger: String) {
        if (ledger.isBlank()) return
        val cat = cats[catId] ?: return
        if (cat.subcategories.any { it.equals(ledger, ignoreCase = true) }) {
            putCat(cat.copy(subcategories = cat.subcategories.filterNot { it.equals(ledger, ignoreCase = true) }))
        }
    }

    // ---------------- Leaf moves ----------------

    private fun moveAccountToAccount(accId: String, group: AccountGroup, ledgerName: String, single: Boolean, target: ReclassTarget) {
        val acc = accounts.getValue(accId)
        val nature = group.nature()
        val other = accountIn(group.id, ledgerName, exclude = acc.id)
        if (other != null) {
            // Merge into the ledger that already has this name there.
            txs.values.toList().forEach { tx ->
                if (tx.accountId == acc.id || tx.toAccountId == acc.id) {
                    putTx(
                        tx.copy(
                            accountId = if (tx.accountId == acc.id) other.id else tx.accountId,
                            toAccountId = if (tx.toAccountId == acc.id) other.id else tx.toAccountId
                        ),
                        countAsConverted = false
                    )
                }
            }
            accounts[other.id] = other.copy(initialBalance = other.initialBalance + acc.initialBalance, accountType = nature.name)
            dirtyAccounts += other.id
            deletedAccounts += acc.id
        } else {
            accounts[acc.id] = acc.copy(
                groupId = group.id,
                name = ledgerName.trim().take(60),
                accountType = nature.name,
                initialBalance = if (single) target.openingBalance ?: acc.initialBalance else acc.initialBalance,
                includeInNetWorth = if (single) target.includeInNetWorth ?: acc.includeInNetWorth else acc.includeInNetWorth,
                archived = false
            )
            dirtyAccounts += acc.id
        }
    }

    private fun moveAccountToCategory(accId: String, cat: Category, ledgerName: String) {
        val acc = accounts.getValue(accId)
        val isIncome = cat.categoryType() == CategoryType.INCOME
        val ledger = cat.subcategories.firstOrNull { it.equals(ledgerName, ignoreCase = true) } ?: ledgerName.trim()
        val updates = mutableListOf<LedgerTransaction>()
        var bad = 0
        var usedOpposite: String? = null
        txs.values.filter { it.accountId == acc.id || it.toAccountId == acc.id }.forEach { tx ->
            val isTransfer = tx.txType() == TransactionType.TRANSFER
            when {
                isTransfer && tx.toAccountId == acc.id && tx.accountId != acc.id && !isIncome -> updates += tx.copy(
                    type = TransactionType.EXPENSE.name,
                    toAccountId = null,
                    toTagging = null,
                    categoryId = cat.id,
                    subcategory = ledger.ifBlank { null }
                )
                isTransfer && tx.accountId == acc.id && !tx.toAccountId.isNullOrBlank() && tx.toAccountId != acc.id && isIncome -> updates += tx.copy(
                    type = TransactionType.INCOME.name,
                    accountId = tx.toAccountId!!,
                    tagging = tx.toTagging,
                    toAccountId = null,
                    toTagging = null,
                    categoryId = cat.id,
                    subcategory = ledger.ifBlank { null }
                )
                // Money flowing the other way: a refund of an expense, or a reversal of income.
                // It goes to the same-named sub-group and ledger on the opposite side.
                isTransfer && tx.accountId == acc.id && !tx.toAccountId.isNullOrBlank() && tx.toAccountId != acc.id && !isIncome -> {
                    val opp = categoryFor(CategoryType.INCOME, cat.name)
                    usedOpposite = opp.id
                    updates += tx.copy(
                        type = TransactionType.INCOME.name,
                        accountId = tx.toAccountId!!,
                        tagging = tx.toTagging,
                        toAccountId = null,
                        toTagging = null,
                        categoryId = opp.id,
                        subcategory = ledger.ifBlank { null }
                    )
                }
                isTransfer && tx.toAccountId == acc.id && tx.accountId != acc.id && isIncome -> {
                    val opp = categoryFor(CategoryType.EXPENSE, cat.name)
                    usedOpposite = opp.id
                    updates += tx.copy(
                        type = TransactionType.EXPENSE.name,
                        toAccountId = null,
                        toTagging = null,
                        categoryId = opp.id,
                        subcategory = ledger.ifBlank { null }
                    )
                }
                else -> bad++
            }
        }
        if (bad > 0) {
            val kind = if (isIncome) "Income" else "Expenses"
            blocked += "\"${acc.name}\" was used as the paying or receiving account on $bad ${if (bad == 1) "entry" else "entries"}, " +
                "so it can't become $kind"
            return
        }
        updates.forEach { putTx(it, countAsConverted = true) }
        addSub(cat.id, ledger)
        usedOpposite?.let { addSub(it, ledger) }
        deletedAccounts += acc.id
    }

    private fun moveCatLeafToAccount(leaf: CatLeaf, group: AccountGroup, ledgerName: String, single: Boolean, target: ReclassTarget) {
        val nature = group.nature()
        val acc = accountIn(group.id, ledgerName, exclude = null) ?: Account(
            id = newId("acc"),
            groupId = group.id,
            name = ledgerName.trim().take(60),
            initialBalance = if (single) target.openingBalance ?: 0.0 else 0.0,
            accountType = nature.name,
            sortOrder = (accounts.values.maxOfOrNull { it.sortOrder } ?: 0L) + 1L,
            includeInNetWorth = if (single) target.includeInNetWorth ?: true else true
        ).also { accounts[it.id] = it; dirtyAccounts += it.id }
        txs.values.filter { catTxSubMatches(it, leaf.categoryId, leaf.sub) }.forEach { tx ->
            val updated = if (tx.txType() == TransactionType.INCOME) {
                tx.copy(
                    type = TransactionType.TRANSFER.name,
                    accountId = acc.id,
                    tagging = null,
                    toAccountId = tx.accountId,
                    toTagging = tx.tagging,
                    categoryId = null,
                    subcategory = null
                )
            } else {
                tx.copy(
                    type = TransactionType.TRANSFER.name,
                    toAccountId = acc.id,
                    toTagging = null,
                    categoryId = null,
                    subcategory = null
                )
            }
            putTx(updated, countAsConverted = true)
        }
        removeSub(leaf.categoryId, leaf.sub)
    }

    private fun moveCatLeafToCategory(leaf: CatLeaf, target: Category, ledgerName: String) {
        val newType = if (target.categoryType() == CategoryType.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
        val ledger = if (ledgerName.isBlank()) "" else
            target.subcategories.firstOrNull { it.equals(ledgerName, ignoreCase = true) } ?: ledgerName.trim()
        txs.values.filter { catTxSubMatches(it, leaf.categoryId, leaf.sub) }.forEach { tx ->
            val changed = tx.categoryId != target.id || key(tx.subcategory) != key(ledger) || tx.txType() != newType
            if (changed) {
                putTx(
                    tx.copy(type = newType.name, categoryId = target.id, subcategory = ledger.ifBlank { null }),
                    countAsConverted = tx.txType() != newType
                )
            }
        }
        if (target.id == leaf.categoryId) {
            if (!leaf.sub.equals(ledger, ignoreCase = false)) {
                val cat = cats.getValue(target.id)
                val without = cat.subcategories.filterNot { leaf.sub.isNotBlank() && it.equals(leaf.sub, ignoreCase = true) }
                putCat(cat.copy(subcategories = without))
                addSub(cat.id, ledger)
            }
        } else {
            removeSub(leaf.categoryId, leaf.sub)
            addSub(target.id, ledger)
        }
    }

    // ---------------- Plan ----------------

    fun plan(source: ReclassSource, rawTarget: ReclassTarget): ReclassPlan {
        val name = rawTarget.name.trim().take(60)
        val mainName = rawTarget.mainGroup.trim().take(60)
        val target = rawTarget.copy(name = name, mainGroup = mainName, subGroup = rawTarget.subGroup.trim().take(60))
        if (name.isEmpty()) return ReclassPlan(error = "Enter a name")
        if (target.level != ClassLevel.MAIN_GROUP && mainName.isEmpty()) return ReclassPlan(error = "Choose a Main Group")
        if (target.level == ClassLevel.MAIN_GROUP && ieTypeOf(name) != null) {
            return ReclassPlan(error = "Income and Expenses are fixed main groups. Choose Sub-Group or Ledger to move it there.")
        }
        val ieType = if (target.level == ClassLevel.MAIN_GROUP) null else ieTypeOf(mainName)
        val single = source.level == ClassLevel.LEDGER && target.level == ClassLevel.LEDGER

        // ---- Keep containers in place when the item stays at its level (rename / move / re-type) ----
        when (source) {
            is ReclassSource.AccountMainGroup -> if (target.level == ClassLevel.MAIN_GROUP) {
                val mg = mains[source.group.id] ?: source.group
                val clash = mains.values.any { it.id != mg.id && !it.archived && key(it.name) == key(name) }
                if (!clash) {
                    val nature = target.nature ?: mg.accountNature()
                    mains[mg.id] = mg.copy(name = name, nature = nature.name)
                    dirtyMains += mg.id
                    destMains += mg.id
                    // Empty sub-groups follow the nature too; ledgers are handled as leaves below.
                    groups.values.filter { it.resolvedMainGroupId() == mg.id && it.nature() != nature }.forEach {
                        groups[it.id] = it.copy(groupType = nature.name, mainGroupId = mg.id); dirtyGroups += it.id
                    }
                }
            }
            is ReclassSource.AccountSubGroup -> if (target.level == ClassLevel.SUB_GROUP && ieType == null) {
                val main = mainFor(mainName, null)
                val g = groups[source.group.id] ?: source.group
                val clash = groups.values.any {
                    it.id != g.id && !it.archived && it.resolvedMainGroupId() == main.id && key(it.name) == key(name)
                }
                if (!clash) {
                    groups[g.id] = g.copy(name = name, mainGroupId = main.id, groupType = main.accountNature().name)
                    dirtyGroups += g.id
                }
            }
            is ReclassSource.IncomeExpenseSubGroup -> if (target.level == ClassLevel.SUB_GROUP && ieType != null) {
                val c = cats[source.category.id] ?: source.category
                val clash = cats.values.any { it.id != c.id && it.categoryType() == ieType && key(it.name) == key(name) }
                if (!clash) putCat(c.copy(name = name, type = ieType.name))
            }
            else -> Unit
        }

        // ---- Break the source into leaves ----
        val leaves: List<Leaf> = when (source) {
            is ReclassSource.AccountMainGroup -> groups.values
                .filter { it.resolvedMainGroupId() == source.group.id && !it.archived }
                .sortedBy { it.sortOrder }
                .flatMap { accountLeavesOfGroup(it) }
            is ReclassSource.AccountSubGroup -> accountLeavesOfGroup(groups[source.group.id] ?: source.group)
            is ReclassSource.AccountLedger -> {
                val acc = accounts[source.account.id] ?: source.account
                listOf(AccLeaf(acc.id, groups[acc.groupId]?.name ?: acc.name, acc.name))
            }
            is ReclassSource.IncomeExpenseSubGroup -> leavesOfCategory(bundle.categories.firstOrNull { it.id == source.category.id } ?: source.category)
            is ReclassSource.IncomeExpenseLedger -> {
                val cat = cats[source.categoryId] ?: return ReclassPlan(error = "Sub-group not found")
                listOf(CatLeaf(cat.id, source.ledgerName, cat.name))
            }
        }

        // ---- Move each leaf ----
        val targetMainForGroupLevel = if (target.level == ClassLevel.MAIN_GROUP) {
            if (source is ReclassSource.AccountMainGroup && source.group.id in destMains) mains.getValue(source.group.id)
            else mainFor(name, target.nature)
        } else null

        leaves.forEach { leaf ->
            // Destination sub-group and ledger names for this leaf.
            val (destSub, destLedger) = when (target.level) {
                ClassLevel.LEDGER -> target.subGroup.ifBlank { name } to name
                ClassLevel.SUB_GROUP -> {
                    val ledger = when {
                        leaf is CatLeaf && leaf.sub.isBlank() && ieType != null -> "" // stays "no ledger" under the sub-group
                        leaf is CatLeaf && leaf.sub.isBlank() -> name                  // sub-group name stands in as ledger
                        else -> leaf.ledgerName
                    }
                    name to ledger
                }
                ClassLevel.MAIN_GROUP -> {
                    val sub = if (source is ReclassSource.AccountMainGroup) leaf.subName
                    else if (source.level == ClassLevel.LEDGER) leaf.ledgerName
                    else leaf.subName
                    sub to leaf.ledgerName
                }
            }
            if (ieType != null) {
                val cat = categoryFor(ieType, destSub)
                when (leaf) {
                    is AccLeaf -> moveAccountToCategory(leaf.accountId, cat, destLedger.ifBlank { leaf.ledgerName })
                    is CatLeaf -> moveCatLeafToCategory(leaf, cats.getValue(cat.id), destLedger)
                }
            } else {
                val main = targetMainForGroupLevel ?: mainFor(mainName, null)
                val group = groupFor(main, destSub)
                when (leaf) {
                    is AccLeaf -> moveAccountToAccount(leaf.accountId, group, destLedger, single, target)
                    is CatLeaf -> moveCatLeafToAccount(leaf, group, destLedger, single, target)
                }
            }
        }

        // An empty container still has to arrive at the destination.
        if (leaves.isEmpty()) {
            if (ieType != null) categoryFor(ieType, if (target.level == ClassLevel.LEDGER) target.subGroup.ifBlank { name } else name)
            else {
                val main = targetMainForGroupLevel ?: mainFor(mainName, null)
                if (target.level != ClassLevel.MAIN_GROUP || source !is ReclassSource.AccountMainGroup) {
                    val subName = when {
                        target.level == ClassLevel.LEDGER -> target.subGroup.ifBlank { name }
                        target.level == ClassLevel.SUB_GROUP -> name
                        source is ReclassSource.AccountSubGroup -> source.group.name
                        else -> name
                    }
                    if (!(source is ReclassSource.AccountSubGroup && source.group.id in destGroups)) groupFor(main, subName)
                }
            }
        }

        if (blocked.isNotEmpty()) {
            val more = if (blocked.size > 3) " and ${blocked.size - 3} more" else ""
            return ReclassPlan(error = "Can't move: " + blocked.take(3).joinToString("; ") + more + ". Edit those entries first.")
        }

        // ---- Clean up emptied containers ----
        fun groupEmptied(id: String) = id !in destGroups &&
            accounts.values.none { it.groupId == id && it.id !in deletedAccounts && (!it.archived || accountHasEntries(it.id)) }
        fun dropGroup(id: String) {
            accounts.values.filter { it.groupId == id && it.id !in deletedAccounts }.forEach { deletedAccounts += it.id }
            deletedGroups += id
            dirtyGroups -= id
        }
        when (source) {
            is ReclassSource.AccountMainGroup -> {
                val ids = groups.values.filter { it.resolvedMainGroupId() == source.group.id }.map { it.id }
                ids.filter { groupEmptied(it) }.forEach { dropGroup(it) }
                val remaining = groups.values.any { it.resolvedMainGroupId() == source.group.id && it.id !in deletedGroups && !it.archived }
                if (source.group.id !in destMains && !remaining && mains.containsKey(source.group.id) &&
                    bundle.mainGroups.any { it.id == source.group.id }
                ) {
                    deletedMains += source.group.id
                    dirtyMains -= source.group.id
                }
            }
            is ReclassSource.AccountSubGroup -> if (groupEmptied(source.group.id)) dropGroup(source.group.id)
            is ReclassSource.IncomeExpenseSubGroup -> {
                val id = source.category.id
                val c = cats[id]
                if (id !in destCats && c != null && c.subcategories.isEmpty() && txs.values.none { it.categoryId == id }) {
                    deletedCats += id
                    dirtyCats -= id
                }
            }
            else -> Unit
        }

        // Moving an account away leaves deleted ids in dirty sets; drop those.
        dirtyAccounts.removeAll(deletedAccounts)
        val leafCount = leaves.size
        val where = when {
            target.level == ClassLevel.MAIN_GROUP -> "main group $name"
            ieType != null -> if (ieType == CategoryType.INCOME) "Income" else "Expenses"
            else -> mainName
        }
        val what = if (leafCount > 1) "$leafCount ledgers" else "\"$name\""
        val summary = buildString {
            append("Moved $what to $where")
            if (converted > 0) append(" · $converted ${if (converted == 1) "entry" else "entries"} converted")
        }

        return ReclassPlan(
            mainGroups = dirtyMains.filter { it !in deletedMains }.map { mains.getValue(it) },
            groups = dirtyGroups.filter { it !in deletedGroups }.map { groups.getValue(it) },
            accounts = dirtyAccounts.filter { it !in deletedAccounts }.map { accounts.getValue(it) },
            categories = dirtyCats.filter { it !in deletedCats }.map { cats.getValue(it) },
            transactions = dirtyTxs.map { txs.getValue(it) },
            deleteAccounts = deletedAccounts.filter { id -> bundle.accounts.any { it.id == id } },
            deleteGroups = deletedGroups.filter { id -> bundle.accountGroups.any { it.id == id } },
            deleteMainGroups = deletedMains.toList(),
            deleteCategories = deletedCats.filter { id -> bundle.categories.any { it.id == id } },
            needsSubcategories = needsSubcategories,
            convertedEntries = converted,
            summary = summary
        )
    }
}
