@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package com.example.viewmodel

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Budget
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.FinanceNote
import com.example.data.LedgerDataSource
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.MainTransactionField
import com.example.data.ReportPeriodMode
import com.example.data.StatsPeriodType
import com.example.data.TransactionType
import com.example.data.UserSettings
import com.example.domain.LedgerService
import com.example.util.IncomeExpenseUploadPreview
import com.example.util.LedgerExcelExporter
import com.example.util.LedgerFormatters
import com.example.util.LedgerImportPreview
import com.example.util.LedgerMasterUploadPreview
import com.example.util.LedgerUploadKind
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

@Immutable
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Immutable
data class AccountWithBalance(
    val account: Account,
    val balance: Double,
    val tagBalances: Map<String, Double> = emptyMap(),
    val untaggedBalance: Double = 0.0
)

@Immutable
data class AccountGroupSection(
    val group: AccountGroup,
    val accounts: List<AccountWithBalance>,
    val subtotal: Double,
    val tagSubtotals: Map<String, Double> = emptyMap(),
    val untaggedSubtotal: Double = 0.0
)

@Immutable
data class MainGroupHierarchy(
    val mainGroup: MainAccountGroup,
    val subGroups: List<AccountGroupSection>,
    val totalLedgerCount: Int
)

@Immutable
data class CategoryTagSplitLedgerRow(
    val key: String,
    val name: String,
    val total: Double,
    val tagValues: Map<String, Double> = emptyMap(),
    val untaggedValue: Double = 0.0
)

@Immutable
data class CategoryTagSplitRow(
    val categoryId: String,
    val name: String,
    val total: Double,
    val tagValues: Map<String, Double> = emptyMap(),
    val untaggedValue: Double = 0.0,
    val ledgers: List<CategoryTagSplitLedgerRow> = emptyList()
)

@Immutable
data class CategoryTypeTagSplitSection(
    val id: String,
    val title: String,
    val isIncome: Boolean,
    val rows: List<CategoryTagSplitRow>,
    val subtotal: Double,
    val tagSubtotals: Map<String, Double> = emptyMap(),
    val untaggedSubtotal: Double = 0.0
)

@Immutable
data class DayTransactionGroup(
    val epochDay: Long,
    val transactions: List<LedgerTransaction>,
    val dayIncome: Double,
    val dayExpense: Double
)

enum class TxGroupLevel(val label: String) {
    MONTH("Month"),
    DATE("Date"),
    NOTE_1("Note 1");

    companion object {
        val DEFAULT_ORDER: List<TxGroupLevel> = listOf(MONTH, DATE, NOTE_1)

        val ALL_PATTERNS: List<List<TxGroupLevel>> = listOf(
            listOf(MONTH, DATE, NOTE_1),
            listOf(MONTH, NOTE_1, DATE),
            listOf(NOTE_1, MONTH, DATE),
            listOf(NOTE_1, DATE, MONTH),
            listOf(DATE, NOTE_1, MONTH),
            listOf(DATE, MONTH, NOTE_1)
        )

        fun nextShuffledOrder(current: List<TxGroupLevel>): List<TxGroupLevel> {
            val idx = ALL_PATTERNS.indexOfFirst { it == current }
            return if (idx >= 0) {
                ALL_PATTERNS[(idx + 1) % ALL_PATTERNS.size]
            } else {
                ALL_PATTERNS[1]
            }
        }
    }
}

@Immutable
data class CategoryStatSlice(
    val categoryId: String,
    val categoryName: String,
    val colorHex: String,
    val amount: Double,
    val percentage: Double,
    val transactions: List<LedgerTransaction>
)

@Immutable
data class MonthlySummaryRow(
    val monthZeroBased: Int,
    val monthLabel: String,
    val income: Double,
    val expense: Double,
    val net: Double
)

@Immutable
data class NetWorthPeriodPoint(
    val key: String,
    val shortLabel: String,
    val fullLabel: String,
    val cutoffEpochDay: Long,
    val assets: Double,
    val liabilities: Double,
    val netWorth: Double
)

@Immutable
data class NetWorthAccountSnapshot(
    val account: Account,
    val groupName: String,
    val nature: AccountNature,
    val balance: Double
)

@Immutable
data class SpendingCategoryMeta(
    val categoryId: String,
    val name: String,
    val colorHex: String,
    val sixMonthTotal: Double,
    val transactionCount: Int
)

@Immutable
data class MonthlySpendingPoint(
    val key: String,
    val shortLabel: String,
    val fullLabel: String,
    val startEpochDay: Long,
    val endEpochDay: Long,
    val totalExpense: Double,
    val byCategory: Map<String, Double>,
    val transactions: List<LedgerTransaction>
)

@Immutable
data class SpendingTrendsData(
    val months: List<MonthlySpendingPoint>,
    val categories: List<SpendingCategoryMeta>,
    val sixMonthTotal: Double,
    val monthlyAverage: Double,
    val latestVsPreviousPct: Double?,
    val peakMonth: MonthlySpendingPoint?
)

@Immutable
data class LedgerDataBundle(
    val settings: UserSettings = UserSettings(),
    val mainGroups: List<MainAccountGroup> = emptyList(),
    val accountGroups: List<AccountGroup> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val transactions: List<LedgerTransaction> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val notes: List<FinanceNote> = emptyList()
) {
    val effectiveMainGroups: List<MainAccountGroup> by lazy {
        if (mainGroups.isNotEmpty()) {
            mainGroups
        } else {
            listOf(
                MainAccountGroup(
                    id = MainAccountGroup.DEFAULT_ASSETS_ID,
                    name = "Assets",
                    nature = AccountNature.ASSET.name,
                    sortOrder = 0L
                ),
                MainAccountGroup(
                    id = MainAccountGroup.DEFAULT_LIABILITIES_ID,
                    name = "Liabilities",
                    nature = AccountNature.LIABILITY.name,
                    sortOrder = 1L
                )
            )
        }
    }

    val activeMainGroups: List<MainAccountGroup> by lazy {
        effectiveMainGroups.filter { !it.archived }.sortedBy { it.sortOrder }
    }

    val archivedMainGroups: List<MainAccountGroup> by lazy {
        mainGroups.filter { it.archived }.sortedBy { it.sortOrder }
    }

    private val mainGroupsById: Map<String, MainAccountGroup> by lazy {
        effectiveMainGroups.associateBy { it.id }
    }

    fun mainGroupById(id: String?): MainAccountGroup? =
        if (id == null) null else mainGroupsById[id]

    fun mainGroupNameFor(group: AccountGroup): String =
        mainGroupsById[group.resolvedMainGroupId()]?.name
            ?: if (group.nature() == AccountNature.LIABILITY) "Liabilities" else "Assets"

    val activeGroups: List<AccountGroup> by lazy {
        accountGroups.filter { !it.archived }
    }

    val archivedGroups: List<AccountGroup> by lazy {
        accountGroups.filter { it.archived }
    }

    val activeAccounts: List<Account> by lazy {
        accounts.filter { !it.archived }
    }

    val archivedAccounts: List<Account> by lazy {
        accounts.filter { it.archived }
    }

    val netWorthIncludedAccounts: List<Account> by lazy {
        activeAccounts.filter { it.includeInNetWorth }
    }

    val netWorthExcludedAccounts: List<Account> by lazy {
        activeAccounts.filter { !it.includeInNetWorth }
    }

    private val accountsById: Map<String, Account> by lazy {
        accounts.associateBy { it.id }
    }

    private val categoriesById: Map<String, Category> by lazy {
        categories.associateBy { it.id }
    }

    val transactionsSortedChronological: List<LedgerTransaction> by lazy {
        transactions.sortedWith(
            compareBy<LedgerTransaction> { it.epochDay }
                .thenBy { it.timestampMillis }
                .thenBy { it.id }
        )
    }

    /**
     * Lower-cased text of every searchable field per transaction, built once per data change
     * (on a background thread, the first time search is used) instead of on every keystroke.
     */
    val searchTextById: Map<String, String> by lazy {
        val map = HashMap<String, String>(transactions.size * 2)
        transactions.forEach { tx ->
            val sb = StringBuilder(96)
            sb.append(tx.note).append('\u0001')
                .append(tx.note2).append('\u0001')
            tx.allEffectivePrimaryTaggings().forEach { sb.append(it).append('\u0001') }
            sb.append(tx.description.orEmpty()).append('\u0001')
                .append(tx.subcategory.orEmpty()).append('\u0001')
                .append(categoryById(tx.categoryId)?.name.orEmpty()).append('\u0001')
                .append(accountName(tx.accountId)).append('\u0001')
            tx.toAccountId?.let { sb.append(accountName(it)) }
            map[tx.id] = sb.toString().lowercase()
        }
        map
    }

    val allTaggings: List<String> by lazy {
        val seen = linkedSetOf<String>()
        transactions.forEach { tx ->
            tx.allEffectivePrimaryTaggings().forEach { seen.add(it) }
        }
        seen.sorted()
    }

    val accountBalances: Map<String, Double> by lazy {
        val map = accounts.associate { it.id to it.initialBalance }.toMutableMap()
        transactions.forEach { tx ->
            when (tx.txType()) {
                TransactionType.INCOME -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0.0) + tx.amount
                }
                TransactionType.EXPENSE -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0.0) - tx.amount
                }
                TransactionType.TRANSFER -> {
                    map[tx.accountId] = (map[tx.accountId] ?: 0.0) - tx.amount - tx.feeAmount
                    tx.toAccountId?.let { dest ->
                        map[dest] = (map[dest] ?: 0.0) + tx.amount
                    }
                }
            }
        }
        map
    }

    private fun computeAccountTagSplits(
        fromTagSelector: (LedgerTransaction) -> String?,
        toTagSelector: (LedgerTransaction) -> String?
    ): Pair<Map<String, Map<String, Double>>, Map<String, Double>> {
        val tagged = mutableMapOf<String, MutableMap<String, Double>>()
        val untagged = accounts.associate { it.id to it.initialBalance }.toMutableMap()

        fun addDelta(accId: String, tagKey: String?, delta: Double) {
            if (tagKey.isNullOrBlank()) {
                untagged[accId] = (untagged[accId] ?: 0.0) + delta
            } else {
                val accMap = tagged.getOrPut(accId) { mutableMapOf() }
                accMap[tagKey] = (accMap[tagKey] ?: 0.0) + delta
            }
        }

        transactions.forEach { tx ->
            val fromTagKey = fromTagSelector(tx)
            when (tx.txType()) {
                TransactionType.INCOME -> addDelta(tx.accountId, fromTagKey, tx.amount)
                TransactionType.EXPENSE -> addDelta(tx.accountId, fromTagKey, -tx.amount)
                TransactionType.TRANSFER -> {
                    val toTagKey = toTagSelector(tx)
                    addDelta(tx.accountId, fromTagKey, -(tx.amount + tx.feeAmount))
                    tx.toAccountId?.let { dest ->
                        addDelta(dest, toTagKey, tx.amount)
                    }
                }
            }
        }

        return tagged to untagged
    }

    private val perAccountTagSplits: Pair<Map<String, Map<String, Double>>, Map<String, Double>> by lazy {
        computeAccountTagSplits(
            fromTagSelector = { it.effectiveTagging() },
            toTagSelector = { it.effectiveToTagging() }
        )
    }

    val accountTagBalances: Map<String, Map<String, Double>>
        get() = perAccountTagSplits.first

    val accountUntaggedBalances: Map<String, Double>
        get() = perAccountTagSplits.second

    val hasAnyUntaggedBalance: Boolean by lazy {
        activeAccounts.any { acc ->
            abs(accountUntaggedBalances[acc.id] ?: 0.0) > 0.004
        }
    }

    val accountSections: List<AccountGroupSection> by lazy {
        val activeByGroup = activeAccounts.groupBy { it.groupId }
        val tags = allTaggings
        activeGroups.map { group ->
            val items = (activeByGroup[group.id] ?: emptyList()).map { acc ->
                val tMap = accountTagBalances[acc.id].orEmpty()
                val uBal = accountUntaggedBalances[acc.id] ?: acc.initialBalance
                AccountWithBalance(
                    account = acc,
                    balance = accountBalances[acc.id] ?: acc.initialBalance,
                    tagBalances = tMap,
                    untaggedBalance = uBal
                )
            }
            val groupTagSubs = tags.associateWith { tag ->
                items.sumOf { it.tagBalances[tag] ?: 0.0 }
            }
            AccountGroupSection(
                group = group,
                accounts = items,
                subtotal = items.sumOf { it.balance },
                tagSubtotals = groupTagSubs,
                untaggedSubtotal = items.sumOf { it.untaggedBalance }
            )
        }
    }

    val grandTagTotals: Map<String, Double> by lazy {
        allTaggings.associateWith { tag ->
            activeAccounts.sumOf { acc -> accountTagBalances[acc.id]?.get(tag) ?: 0.0 }
        }
    }

    val grandUntaggedTotal: Double by lazy {
        activeAccounts.sumOf { acc -> accountUntaggedBalances[acc.id] ?: acc.initialBalance }
    }

    private fun buildCategoryTypeTagSplitSection(
        id: String,
        title: String,
        txType: TransactionType,
        sign: Double
    ): CategoryTypeTagSplitSection {
        val tags = allTaggings
        val matchingTxs = transactions.filter { it.txType() == txType }
        if (matchingTxs.isEmpty()) {
            return CategoryTypeTagSplitSection(
                id = id,
                title = title,
                isIncome = txType == TransactionType.INCOME,
                rows = emptyList(),
                subtotal = 0.0,
                tagSubtotals = tags.associateWith { 0.0 },
                untaggedSubtotal = 0.0
            )
        }

        val rows = matchingTxs
            .groupBy { it.categoryId ?: "uncategorized" }
            .entries
            .map { (catId, catTxs) ->
                val catName = categoriesById[catId]?.name ?: "Uncategorized"
                val tagSums = mutableMapOf<String, Double>()
                var untaggedSum = 0.0
                var catTotal = 0.0

                // Track optional subcategory/ledger breakdowns
                val subTagSums = mutableMapOf<String, MutableMap<String, Double>>()
                val subUntagged = mutableMapOf<String, Double>()
                val subTotals = mutableMapOf<String, Double>()

                catTxs.forEach { tx ->
                    val signedAmt = tx.amount * sign
                    val catTag = tx.effectiveToTagging()
                    catTotal += signedAmt
                    if (catTag.isNullOrBlank()) {
                        untaggedSum += signedAmt
                    } else {
                        tagSums[catTag] = (tagSums[catTag] ?: 0.0) + signedAmt
                    }

                    val subName = tx.subcategory?.trim()?.takeIf { it.isNotEmpty() }
                    if (subName != null) {
                        subTotals[subName] = (subTotals[subName] ?: 0.0) + signedAmt
                        if (catTag.isNullOrBlank()) {
                            subUntagged[subName] = (subUntagged[subName] ?: 0.0) + signedAmt
                        } else {
                            val subMap = subTagSums.getOrPut(subName) { mutableMapOf() }
                            subMap[catTag] = (subMap[catTag] ?: 0.0) + signedAmt
                        }
                    }
                }

                val ledgerRows = subTotals.entries
                    .sortedByDescending { abs(it.value) }
                    .map { (subName, subTotal) ->
                        CategoryTagSplitLedgerRow(
                            key = "${id}_${catId}_$subName",
                            name = subName,
                            total = subTotal,
                            tagValues = subTagSums[subName].orEmpty(),
                            untaggedValue = subUntagged[subName] ?: 0.0
                        )
                    }

                CategoryTagSplitRow(
                    categoryId = catId,
                    name = catName,
                    total = catTotal,
                    tagValues = tagSums,
                    untaggedValue = untaggedSum,
                    ledgers = ledgerRows
                )
            }
            .sortedByDescending { abs(it.total) }

        val sectionTagSubtotals = tags.associateWith { tag ->
            rows.sumOf { it.tagValues[tag] ?: 0.0 }
        }
        return CategoryTypeTagSplitSection(
            id = id,
            title = title,
            isIncome = txType == TransactionType.INCOME,
            rows = rows,
            subtotal = rows.sumOf { it.total },
            tagSubtotals = sectionTagSubtotals,
            untaggedSubtotal = rows.sumOf { it.untaggedValue }
        )
    }

    val incomeTagSplitSection: CategoryTypeTagSplitSection by lazy {
        buildCategoryTypeTagSplitSection(
            id = "pnl_income",
            title = "Income",
            txType = TransactionType.INCOME,
            sign = 1.0
        )
    }

    val expenseTagSplitSection: CategoryTypeTagSplitSection by lazy {
        buildCategoryTypeTagSplitSection(
            id = "pnl_expenses",
            title = "Expenses",
            txType = TransactionType.EXPENSE,
            sign = -1.0
        )
    }

    val hasAnyCategoryUntaggedAmount: Boolean by lazy {
        incomeTagSplitSection.rows.any { abs(it.untaggedValue) > 0.004 } ||
            expenseTagSplitSection.rows.any { abs(it.untaggedValue) > 0.004 }
    }

    val accountHierarchy: List<MainGroupHierarchy> by lazy {
        val sectionsByMainId = accountSections.groupBy { it.group.resolvedMainGroupId() }
        val activeMainIds = activeMainGroups.map { it.id }.toSet()
        val mapped = activeMainGroups.map { mg ->
            val subs = sectionsByMainId[mg.id].orEmpty()
            MainGroupHierarchy(
                mainGroup = mg,
                subGroups = subs,
                totalLedgerCount = subs.sumOf { it.accounts.size }
            )
        }
        // Attach any orphan sub-groups (e.g., if their parent main group was archived) to fallback Assets/Liabilities
        val orphanSections = accountSections.filter { it.group.resolvedMainGroupId() !in activeMainIds }
        if (orphanSections.isEmpty()) {
            mapped
        } else {
            val fallbackAssetId = activeMainGroups.firstOrNull { it.accountNature() == AccountNature.ASSET }?.id
                ?: activeMainGroups.firstOrNull()?.id
            val fallbackLiabId = activeMainGroups.firstOrNull { it.accountNature() == AccountNature.LIABILITY }?.id
                ?: fallbackAssetId
            mapped.map { entry ->
                val extras = orphanSections.filter { sec ->
                    val targetId = if (sec.group.nature() == AccountNature.LIABILITY) fallbackLiabId else fallbackAssetId
                    targetId == entry.mainGroup.id
                }
                if (extras.isEmpty()) entry
                else entry.copy(
                    subGroups = entry.subGroups + extras,
                    totalLedgerCount = entry.totalLedgerCount + extras.sumOf { it.accounts.size }
                )
            }
        }
    }

    val groupNatureById: Map<String, AccountNature> by lazy {
        accountGroups.associate { grp ->
            val mgNature = mainGroupsById[grp.resolvedMainGroupId()]?.accountNature()
            grp.id to (mgNature ?: grp.nature())
        }
    }

    fun natureOf(account: Account): AccountNature =
        groupNatureById[account.groupId] ?: account.nature()

    val totalAssets: Double by lazy {
        activeAccounts
            .filter { natureOf(it) == AccountNature.ASSET }
            .sumOf { acc -> accountBalances[acc.id] ?: acc.initialBalance }
    }

    val totalLiabilities: Double by lazy {
        activeAccounts
            .filter { natureOf(it) == AccountNature.LIABILITY }
            .sumOf { acc -> -(accountBalances[acc.id] ?: acc.initialBalance) }
    }

    val netTotal: Double
        get() = totalAssets - totalLiabilities

    fun accountName(accountId: String?): String =
        if (accountId == null) "Account" else accountsById[accountId]?.name ?: "Account"

    fun categoryById(categoryId: String?): Category? =
        if (categoryId == null) null else categoriesById[categoryId]
}

@Immutable
data class FilterState(
    val selectedYear: Int = LedgerFormatters.todayYearMonth().first,
    val selectedMonth: Int = LedgerFormatters.todayYearMonth().second,
    val searchQuery: String = "",
    val favoritesOnly: Boolean = false,
    val selectedTransactionTypes: Set<TransactionType> = emptySet(),
    val selectedTagFilter: String? = null,
    val selectedMainTxFields: Set<MainTransactionField> = MainTransactionField.DEFAULT,
    val txGroupOrder: List<TxGroupLevel> = TxGroupLevel.DEFAULT_ORDER,
    val txDateRangeActive: Boolean = false,
    val txDateRangePresetKey: String = "CUSTOM",
    val txDateRangeStartEpochDay: Long? = null,
    val txDateRangeEndEpochDay: Long? = null,
    val statsPeriodType: StatsPeriodType = StatsPeriodType.MONTHLY,
    val statsIsExpenseTab: Boolean = true,
    val statsWeekOffset: Int = 0,
    val customStartEpochDay: Long = LedgerFormatters.todayEpochDay() - 30L,
    val customEndEpochDay: Long = LedgerFormatters.todayEpochDay()
)

class LedgerViewModel(
    private val repository: LedgerDataSource,
    private val currentUserId: String
) : ViewModel() {

    /** Business rules shared with the Wi-Fi web access server. */
    private val ledger = LedgerService(repository, currentUserId)

    private val _filterState = MutableStateFlow(
        FilterStatePersistence.restore(
            FilterState(selectedMainTxFields = com.example.util.LedgerViewPrefs.state.value.mainTxFields)
        )
    )
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

    init {
        // Filters, date ranges and report choices stay exactly as the user left them (also after
        // a restart) until they change them. Saved shortly after each change, off the main thread.
        viewModelScope.launch(Dispatchers.IO) {
            _filterState
                .map { FilterStatePersistence.encode(it) }
                .distinctUntilChanged()
                .debounce(250L)
                .collect { FilterStatePersistence.save(it) }
        }
    }

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _deletedEntry = MutableSharedFlow<LedgerTransaction>(extraBufferCapacity = 8)

    /** An entry that was just deleted, so the UI can offer Undo. */
    val deletedEntry: SharedFlow<LedgerTransaction> = _deletedEntry.asSharedFlow()

    private var appliedInitialStartScreen = false

    init {
        viewModelScope.launch {
            repository.ensureInitialized(currentUserId)
                .onFailure { err ->
                    Log.w(TAG, "Initial seed skipped or failed", err)
                }
        }
    }

    private val baseStream = combine(
        repository.observeSettings(currentUserId),
        repository.observeAccountGroups(currentUserId),
        repository.observeAccounts(currentUserId),
        repository.observeCategories(currentUserId),
        repository.observeTransactions(currentUserId)
    ) { settings, groups, accounts, categories, transactions ->
        if (!appliedInitialStartScreen && settings.seeded) {
            appliedInitialStartScreen = true
        }
        LedgerDataBundle(
            settings = settings,
            accountGroups = groups,
            accounts = accounts,
            categories = categories,
            transactions = transactions
        )
    }

    val uiState: StateFlow<UiState<LedgerDataBundle>> = combine(
        baseStream,
        repository.observeMainGroups(currentUserId),
        repository.observeBudgets(currentUserId),
        repository.observeNotes(currentUserId)
    ) { bundle, mainGroups, budgets, notes ->
        val full = bundle.copy(mainGroups = mainGroups, budgets = budgets, notes = notes)
        // Pre-warm core aggregates on Dispatchers.Default so first UI frame never stalls
        full.accountBalances
        full.allTaggings
        full.transactionsSortedChronological
        full.accountSections
        full.accountHierarchy
        full.totalAssets
        full.totalLiabilities
        full.grandTagTotals
        full.hasAnyUntaggedBalance
        UiState.Success(full) as UiState<LedgerDataBundle>
    }
        .flowOn(Dispatchers.Default)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing ledger streams", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Failed to load ledger data"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    // --- Navigation / Period Filter Actions ---

    fun previousMonth() {
        val f = _filterState.value
        val (newYear, newMonth) = if (f.selectedMonth <= Calendar.JANUARY) {
            (f.selectedYear - 1) to Calendar.DECEMBER
        } else {
            f.selectedYear to (f.selectedMonth - 1)
        }
        _filterState.value = f.copy(
            selectedYear = newYear,
            selectedMonth = newMonth,
            txDateRangeActive = false
        )
    }

    fun nextMonth() {
        val f = _filterState.value
        val (newYear, newMonth) = if (f.selectedMonth >= Calendar.DECEMBER) {
            (f.selectedYear + 1) to Calendar.JANUARY
        } else {
            f.selectedYear to (f.selectedMonth + 1)
        }
        _filterState.value = f.copy(
            selectedYear = newYear,
            selectedMonth = newMonth,
            txDateRangeActive = false
        )
    }

    fun selectMonth(year: Int, monthZeroBased: Int) {
        _filterState.value = _filterState.value.copy(
            selectedYear = year,
            selectedMonth = monthZeroBased,
            txDateRangeActive = false
        )
    }

    fun shiftYear(delta: Int) {
        val f = _filterState.value
        _filterState.value = f.copy(selectedYear = f.selectedYear + delta)
    }

    fun previousStatsPeriod() {
        val f = _filterState.value
        when (f.statsPeriodType) {
            StatsPeriodType.MONTHLY -> previousMonth()
            StatsPeriodType.ANNUALLY -> _filterState.value = f.copy(selectedYear = f.selectedYear - 1)
            StatsPeriodType.WEEKLY -> _filterState.value = f.copy(statsWeekOffset = f.statsWeekOffset - 1)
            StatsPeriodType.PERIOD -> {
                val span = (f.customEndEpochDay - f.customStartEpochDay).coerceAtLeast(1L) + 1L
                _filterState.value = f.copy(
                    customStartEpochDay = f.customStartEpochDay - span,
                    customEndEpochDay = f.customEndEpochDay - span
                )
            }
        }
    }

    fun nextStatsPeriod() {
        val f = _filterState.value
        when (f.statsPeriodType) {
            StatsPeriodType.MONTHLY -> nextMonth()
            StatsPeriodType.ANNUALLY -> _filterState.value = f.copy(selectedYear = f.selectedYear + 1)
            StatsPeriodType.WEEKLY -> _filterState.value = f.copy(statsWeekOffset = f.statsWeekOffset + 1)
            StatsPeriodType.PERIOD -> {
                val span = (f.customEndEpochDay - f.customStartEpochDay).coerceAtLeast(1L) + 1L
                _filterState.value = f.copy(
                    customStartEpochDay = f.customStartEpochDay + span,
                    customEndEpochDay = f.customEndEpochDay + span
                )
            }
        }
    }

    fun setSearchQuery(query: String) {
        _filterState.value = _filterState.value.copy(searchQuery = query)
    }

    fun toggleFavoritesOnly() {
        _filterState.value = _filterState.value.copy(favoritesOnly = !_filterState.value.favoritesOnly)
    }

    fun toggleTransactionTypeFilter(type: TransactionType) {
        val current = _filterState.value.selectedTransactionTypes
        val updated = if (type in current) current - type else current + type
        _filterState.value = _filterState.value.copy(selectedTransactionTypes = updated)
    }

    fun clearTransactionTypeFilters() {
        _filterState.value = _filterState.value.copy(selectedTransactionTypes = emptySet())
    }

    fun setTagFilter(tag: String?) {
        _filterState.value = _filterState.value.copy(selectedTagFilter = tag)
    }

    fun setMainTransactionFields(fields: Set<MainTransactionField>) {
        val safe = fields.ifEmpty { MainTransactionField.DEFAULT }
        _filterState.value = _filterState.value.copy(selectedMainTxFields = safe)
        com.example.util.LedgerViewPrefs.setMainTxFields(safe)
    }

    fun resetTransactionsFilters() {
        _filterState.value = _filterState.value.copy(
            searchQuery = "",
            favoritesOnly = false,
            selectedTransactionTypes = emptySet(),
            selectedTagFilter = null,
            txDateRangeActive = false
        )
    }

    fun setStatsPeriodType(type: StatsPeriodType) {
        _filterState.value = _filterState.value.copy(statsPeriodType = type)
    }

    fun setStatsIsExpenseTab(isExpense: Boolean) {
        _filterState.value = _filterState.value.copy(statsIsExpenseTab = isExpense)
    }

    fun setCustomPeriodRange(startEpochDay: Long, endEpochDay: Long) {
        val s = minOf(startEpochDay, endEpochDay)
        val e = maxOf(startEpochDay, endEpochDay)
        _filterState.value = _filterState.value.copy(
            statsPeriodType = StatsPeriodType.PERIOD,
            customStartEpochDay = s,
            customEndEpochDay = e
        )
    }

    fun setTransactionsDateRange(
        presetKey: String,
        startEpochDay: Long?,
        endEpochDay: Long?
    ) {
        val current = _filterState.value
        val normalizedStart = if (startEpochDay != null && endEpochDay != null) {
            minOf(startEpochDay, endEpochDay)
        } else {
            startEpochDay
        }
        val normalizedEnd = if (startEpochDay != null && endEpochDay != null) {
            maxOf(startEpochDay, endEpochDay)
        } else {
            endEpochDay
        }
        val anchorDay = normalizedEnd ?: normalizedStart
        _filterState.value = current.copy(
            txDateRangeActive = true,
            txDateRangePresetKey = presetKey,
            txDateRangeStartEpochDay = normalizedStart,
            txDateRangeEndEpochDay = normalizedEnd,
            selectedYear = anchorDay?.let { LedgerFormatters.epochDayYear(it) } ?: current.selectedYear,
            selectedMonth = anchorDay?.let { LedgerFormatters.epochDayMonth(it) } ?: current.selectedMonth
        )
    }

    fun clearTransactionsDateRange() {
        _filterState.value = _filterState.value.copy(
            txDateRangeActive = false
        )
    }

    fun setTransactionGroupOrder(order: List<TxGroupLevel>) {
        val valid = order.distinct()
        val normalized = if (valid.size == TxGroupLevel.entries.size) valid else TxGroupLevel.DEFAULT_ORDER
        _filterState.value = _filterState.value.copy(txGroupOrder = normalized)
    }

    fun shuffleTransactionGroupOrder() {
        val next = TxGroupLevel.nextShuffledOrder(_filterState.value.txGroupOrder)
        _filterState.value = _filterState.value.copy(txGroupOrder = next)
    }

    // --- Derived Computations ---

    fun transactionsForSelectedMonth(bundle: LedgerDataBundle, filter: FilterState): List<LedgerTransaction> {
        val query = filter.searchQuery.trim().lowercase()
        val hasQuery = query.isNotEmpty()
        val hasTypeFilter = filter.selectedTransactionTypes.isNotEmpty()
        val tagFilter = filter.selectedTagFilter
        val rangeStart = filter.txDateRangeStartEpochDay
        val rangeEnd = filter.txDateRangeEndEpochDay
        val (monthStart, monthEnd) = if (filter.txDateRangeActive) {
            0L to 0L
        } else {
            LedgerFormatters.monthEpochBounds(filter.selectedYear, filter.selectedMonth)
        }
        return bundle.transactions.filter { tx ->
            if (filter.txDateRangeActive) {
                if (rangeStart != null && rangeEnd != null && tx.epochDay !in rangeStart..rangeEnd) {
                    return@filter false
                }
            } else if (!hasQuery) {
                // The list shows one month at a time, but a search looks through every month.
                if (tx.epochDay !in monthStart..monthEnd) return@filter false
            }
            if (filter.favoritesOnly && !tx.favorite) return@filter false
            if (hasTypeFilter && tx.txType() !in filter.selectedTransactionTypes) {
                return@filter false
            }
            if (tagFilter != null || hasQuery) {
                val txTaggings = tx.allEffectivePrimaryTaggings()
                if (tagFilter != null && txTaggings.none { it.equals(tagFilter, ignoreCase = true) }) {
                    return@filter false
                }
                if (hasQuery) {
                    val match = bundle.searchTextById[tx.id]?.contains(query) ?: false
                    if (!match) return@filter false
                }
            }
            true
        }
    }

    fun groupByDay(txs: List<LedgerTransaction>): List<DayTransactionGroup> {
        return txs.groupBy { it.epochDay }
            .entries
            .sortedByDescending { it.key }
            .map { (day, list) ->
                var dayIncome = 0.0
                var dayExpense = 0.0
                list.forEach { tx ->
                    when (tx.txType()) {
                        TransactionType.INCOME -> dayIncome += tx.amount
                        TransactionType.EXPENSE -> dayExpense += tx.amount
                        TransactionType.TRANSFER -> Unit
                    }
                }
                DayTransactionGroup(day, list, dayIncome, dayExpense)
            }
    }

    fun monthlySummariesForYear(bundle: LedgerDataBundle, year: Int): List<MonthlySummaryRow> {
        val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val monthStarts = LongArray(12)
        val monthEnds = LongArray(12)
        for (m in 0..11) {
            val (s, e) = LedgerFormatters.monthEpochBounds(year, m)
            monthStarts[m] = s
            monthEnds[m] = e
        }
        val yearStart = monthStarts[0]
        val yearEnd = monthEnds[11]
        val incomeSums = DoubleArray(12)
        val expenseSums = DoubleArray(12)

        bundle.transactions.forEach { tx ->
            val day = tx.epochDay
            if (day in yearStart..yearEnd) {
                var mIdx = 0
                while (mIdx < 12 && day > monthEnds[mIdx]) {
                    mIdx++
                }
                if (mIdx < 12 && day >= monthStarts[mIdx]) {
                    when (tx.txType()) {
                        TransactionType.INCOME -> incomeSums[mIdx] += tx.amount
                        TransactionType.EXPENSE -> expenseSums[mIdx] += tx.amount
                        TransactionType.TRANSFER -> Unit
                    }
                }
            }
        }

        return (11 downTo 0).map { m ->
            val inc = incomeSums[m]
            val exp = expenseSums[m]
            MonthlySummaryRow(
                monthZeroBased = m,
                monthLabel = "${monthNames[m]} $year",
                income = inc,
                expense = exp,
                net = inc - exp
            )
        }
    }

    fun statsDateRange(filter: FilterState, settings: UserSettings): Pair<Long, Long> {
        return when (filter.statsPeriodType) {
            StatsPeriodType.MONTHLY -> {
                val start = LedgerFormatters.calendarToEpochDay(filter.selectedYear, filter.selectedMonth, 1)
                val lastDay = LedgerFormatters.daysInMonth(filter.selectedYear, filter.selectedMonth)
                val end = LedgerFormatters.calendarToEpochDay(filter.selectedYear, filter.selectedMonth, lastDay)
                start to end
            }
            StatsPeriodType.ANNUALLY -> {
                val start = LedgerFormatters.calendarToEpochDay(filter.selectedYear, Calendar.JANUARY, 1)
                val end = LedgerFormatters.calendarToEpochDay(filter.selectedYear, Calendar.DECEMBER, 31)
                start to end
            }
            StatsPeriodType.WEEKLY -> {
                val today = LedgerFormatters.todayEpochDay() + (filter.statsWeekOffset * 7L)
                val dow = LedgerFormatters.dayOfWeekIndex(today) // Sun=1..Sat=7
                val diffToStart = if (settings.weeklyStartDay == "SUNDAY") {
                    (dow - Calendar.SUNDAY).toLong()
                } else {
                    ((dow - Calendar.MONDAY + 7) % 7).toLong()
                }
                val start = today - diffToStart
                start to (start + 6L)
            }
            StatsPeriodType.PERIOD -> {
                filter.customStartEpochDay to filter.customEndEpochDay
            }
        }
    }

    fun statsPeriodHeaderLabel(filter: FilterState, settings: UserSettings): String {
        return when (filter.statsPeriodType) {
            StatsPeriodType.MONTHLY -> LedgerFormatters.formatMonthYear(filter.selectedYear, filter.selectedMonth)
            StatsPeriodType.ANNUALLY -> filter.selectedYear.toString()
            StatsPeriodType.WEEKLY, StatsPeriodType.PERIOD -> {
                val (s, e) = statsDateRange(filter, settings)
                LedgerFormatters.weekRangeLabel(s, e)
            }
        }
    }

    fun computeStats(
        bundle: LedgerDataBundle,
        filter: FilterState
    ): Triple<Double, Double, List<CategoryStatSlice>> {
        val (startDay, endDay) = statsDateRange(filter, bundle.settings)
        val targetType = if (filter.statsIsExpenseTab) TransactionType.EXPENSE else TransactionType.INCOME
        var totalIncome = 0.0
        var totalExpense = 0.0
        val grouped = LinkedHashMap<String, MutableList<LedgerTransaction>>()

        bundle.transactions.forEach { tx ->
            if (tx.epochDay in startDay..endDay) {
                val t = tx.txType()
                when (t) {
                    TransactionType.INCOME -> totalIncome += tx.amount
                    TransactionType.EXPENSE -> totalExpense += tx.amount
                    TransactionType.TRANSFER -> Unit
                }
                if (t == targetType) {
                    grouped.getOrPut(tx.categoryId ?: "uncategorized") { mutableListOf() }.add(tx)
                }
            }
        }

        val palette = com.example.ui.theme.ChartColorHexes
        val sums = grouped.mapValues { (_, list) -> list.sumOf { it.amount } }
        // Shares are of the positive sub-groups, so one that nets negative can't push others past 100%.
        val shareBase = sums.values.sumOf { it.coerceAtLeast(0.0) }
        val slices = grouped.entries
            .map { (catId, list) ->
                val cat = bundle.categoryById(catId)
                val sum = sums.getValue(catId)
                val pct = if (sum > 0.0) (sum / shareBase) * 100.0 else 0.0
                CategoryStatSlice(
                    categoryId = catId,
                    categoryName = cat?.name ?: "Uncategorized",
                    colorHex = cat?.colorHex ?: palette[0],
                    amount = sum,
                    percentage = pct,
                    transactions = list
                )
            }
            .sortedByDescending { it.amount }
            .mapIndexed { idx, slice ->
                slice.copy(colorHex = palette[idx % palette.size])
            }

        return Triple(totalIncome, totalExpense, slices)
    }

    fun computeSpendingTrends(
        bundle: LedgerDataBundle,
        monthsCount: Int = 6
    ): SpendingTrendsData {
        val count = monthsCount.coerceIn(2, 24)
        val (endYear, endMonth) = LedgerFormatters.todayYearMonth()
        val endMonthIdx = endYear * 12 + endMonth
        val startMonthIdx = endMonthIdx - (count - 1)

        val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val palette = com.example.ui.theme.ChartColorHexes

        val monthWindows = (startMonthIdx..endMonthIdx).map { mIdx ->
            val y = mIdx / 12
            val m = mIdx % 12
            val startDay = LedgerFormatters.calendarToEpochDay(y, m, 1)
            val endDay = LedgerFormatters.calendarToEpochDay(y, m, LedgerFormatters.daysInMonth(y, m))
            val shortYear = (y % 100).toString().padStart(2, '0')
            val shortLabel = if (y != endYear) "${monthNames[m]} '$shortYear" else monthNames[m]
            MonthlyWindowSpec(
                key = "$y-$m",
                shortLabel = shortLabel,
                fullLabel = "${monthNames[m]} $y",
                startEpochDay = startDay,
                endEpochDay = endDay
            )
        }

        val overallStart = monthWindows.first().startEpochDay
        val overallEnd = monthWindows.last().endEpochDay

        val expenseTxs = bundle.transactions.filter {
            it.txType() == TransactionType.EXPENSE && it.epochDay in overallStart..overallEnd
        }

        val categoryTotals = mutableMapOf<String, Double>()
        val categoryCounts = mutableMapOf<String, Int>()
        expenseTxs.forEach { tx ->
            val catId = tx.categoryId ?: "uncategorized"
            categoryTotals[catId] = (categoryTotals[catId] ?: 0.0) + tx.amount
            categoryCounts[catId] = (categoryCounts[catId] ?: 0) + 1
        }

        val usedColors = mutableSetOf<String>()
        var paletteCursor = 0
        val categories = categoryTotals.entries
            .sortedByDescending { it.value }
            .map { (catId, total) ->
                val cat = bundle.categoryById(catId)
                val preferred = cat?.colorHex?.takeIf { it.isNotBlank() && it !in usedColors }
                val assignedHex = preferred ?: run {
                    var candidate = palette[paletteCursor % palette.size]
                    var tries = 0
                    while (candidate in usedColors && tries < palette.size) {
                        paletteCursor++
                        candidate = palette[paletteCursor % palette.size]
                        tries++
                    }
                    paletteCursor++
                    candidate
                }
                usedColors.add(assignedHex)
                SpendingCategoryMeta(
                    categoryId = catId,
                    name = cat?.name ?: "Uncategorized",
                    colorHex = assignedHex,
                    sixMonthTotal = total,
                    transactionCount = categoryCounts[catId] ?: 0
                )
            }

        val months = monthWindows.map { win ->
            val inMonth = expenseTxs.filter { it.epochDay in win.startEpochDay..win.endEpochDay }
            val byCat = mutableMapOf<String, Double>()
            var monthTotal = 0.0
            inMonth.forEach { tx ->
                val catId = tx.categoryId ?: "uncategorized"
                byCat[catId] = (byCat[catId] ?: 0.0) + tx.amount
                monthTotal += tx.amount
            }
            MonthlySpendingPoint(
                key = win.key,
                shortLabel = win.shortLabel,
                fullLabel = win.fullLabel,
                startEpochDay = win.startEpochDay,
                endEpochDay = win.endEpochDay,
                totalExpense = monthTotal,
                byCategory = byCat,
                transactions = inMonth.sortedByDescending { it.epochDay }
            )
        }

        val sixMonthTotal = months.sumOf { it.totalExpense }
        val monthlyAvg = if (months.isNotEmpty()) sixMonthTotal / months.size else 0.0
        val latest = months.lastOrNull()?.totalExpense ?: 0.0
        val previous = months.getOrNull(months.lastIndex - 1)?.totalExpense ?: 0.0
        val latestVsPrevPct = if (previous > 0.0) ((latest - previous) / previous) * 100.0 else null
        val peakMonth = months.filter { it.totalExpense > 0.0 }.maxByOrNull { it.totalExpense }

        return SpendingTrendsData(
            months = months,
            categories = categories,
            sixMonthTotal = sixMonthTotal,
            monthlyAverage = monthlyAvg,
            latestVsPreviousPct = latestVsPrevPct,
            peakMonth = peakMonth
        )
    }

    private data class MonthlyWindowSpec(
        val key: String,
        val shortLabel: String,
        val fullLabel: String,
        val startEpochDay: Long,
        val endEpochDay: Long
    )

    fun computeNetWorthSeries(
        bundle: LedgerDataBundle,
        mode: ReportPeriodMode
    ): List<NetWorthPeriodPoint> {
        val includedAccounts = bundle.netWorthIncludedAccounts
        val includedIds = includedAccounts.map { it.id }.toSet()
        val runningBalances = includedAccounts.associate { it.id to it.initialBalance }.toMutableMap()
        val sortedTxs = bundle.transactionsSortedChronological

        val todayEpoch = LedgerFormatters.todayEpochDay()
        val maxEpoch = maxOf(todayEpoch, sortedTxs.lastOrNull()?.epochDay ?: todayEpoch)
        val endYear = LedgerFormatters.epochDayYear(maxEpoch)
        val endMonth = LedgerFormatters.epochDayMonth(maxEpoch)

        val minTxEpoch = sortedTxs.firstOrNull()?.epochDay
        val minTxYear = minTxEpoch?.let { LedgerFormatters.epochDayYear(it) }
        val minTxMonth = minTxEpoch?.let { LedgerFormatters.epochDayMonth(it) }
        val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

        val periods: List<Triple<String, Pair<String, String>, Long>> = when (mode) {
            ReportPeriodMode.MONTHLY -> {
                val endMonthIdx = endYear * 12 + endMonth
                val defaultStartIdx = endMonthIdx - 11
                val txStartIdx = if (minTxYear != null && minTxMonth != null) minTxYear * 12 + minTxMonth else defaultStartIdx
                val startMonthIdx = minOf(defaultStartIdx, txStartIdx).coerceAtLeast(endMonthIdx - 240)
                (startMonthIdx..endMonthIdx).map { mIdx ->
                    val y = mIdx / 12
                    val m = mIdx % 12
                    val lastDay = LedgerFormatters.daysInMonth(y, m)
                    val cutoff = LedgerFormatters.calendarToEpochDay(y, m, lastDay)
                    val shortYear = (y % 100).toString().padStart(2, '0')
                    Triple(
                        "$y-$m",
                        "${monthNames[m]} '$shortYear" to "${monthNames[m]} $y",
                        cutoff
                    )
                }
            }
            ReportPeriodMode.YEARLY -> {
                val defaultStartYear = endYear - 5
                val txStartYear = minTxYear ?: defaultStartYear
                val startYear = minOf(defaultStartYear, txStartYear).coerceAtLeast(endYear - 25)
                (startYear..endYear).map { y ->
                    val cutoff = LedgerFormatters.calendarToEpochDay(y, Calendar.DECEMBER, 31)
                    Triple(
                        "$y",
                        "$y" to "Year $y",
                        cutoff
                    )
                }
            }
        }

        var txIdx = 0
        return periods.map { (key, labels, cutoff) ->
            while (txIdx < sortedTxs.size && sortedTxs[txIdx].epochDay <= cutoff) {
                val tx = sortedTxs[txIdx]
                when (tx.txType()) {
                    TransactionType.INCOME -> {
                        if (tx.accountId in includedIds) {
                            runningBalances[tx.accountId] = (runningBalances[tx.accountId] ?: 0.0) + tx.amount
                        }
                    }
                    TransactionType.EXPENSE -> {
                        if (tx.accountId in includedIds) {
                            runningBalances[tx.accountId] = (runningBalances[tx.accountId] ?: 0.0) - tx.amount
                        }
                    }
                    TransactionType.TRANSFER -> {
                        if (tx.accountId in includedIds) {
                            runningBalances[tx.accountId] = (runningBalances[tx.accountId] ?: 0.0) - tx.amount - tx.feeAmount
                        }
                        tx.toAccountId?.let { dest ->
                            if (dest in includedIds) {
                                runningBalances[dest] = (runningBalances[dest] ?: 0.0) + tx.amount
                            }
                        }
                    }
                }
                txIdx++
            }

            var assets = 0.0
            var liabilities = 0.0
            includedAccounts.forEach { acc ->
                val bal = runningBalances[acc.id] ?: acc.initialBalance
                when (bundle.natureOf(acc)) {
                    AccountNature.ASSET -> assets += bal
                    AccountNature.LIABILITY -> liabilities += -bal
                }
            }
            NetWorthPeriodPoint(
                key = key,
                shortLabel = labels.first,
                fullLabel = labels.second,
                cutoffEpochDay = cutoff,
                assets = assets,
                liabilities = liabilities,
                netWorth = assets - liabilities
            )
        }
    }

    fun computeNetWorthAccountSnapshots(
        bundle: LedgerDataBundle,
        cutoffEpochDay: Long
    ): List<NetWorthAccountSnapshot> {
        val includedAccounts = bundle.netWorthIncludedAccounts
        val includedIds = includedAccounts.map { it.id }.toSet()
        val balances = includedAccounts.associate { it.id to it.initialBalance }.toMutableMap()
        val groupNames = bundle.accountGroups.associate { it.id to it.name }

        bundle.transactions.forEach { tx ->
            if (tx.epochDay > cutoffEpochDay) return@forEach
            when (tx.txType()) {
                TransactionType.INCOME -> {
                    if (tx.accountId in includedIds) {
                        balances[tx.accountId] = (balances[tx.accountId] ?: 0.0) + tx.amount
                    }
                }
                TransactionType.EXPENSE -> {
                    if (tx.accountId in includedIds) {
                        balances[tx.accountId] = (balances[tx.accountId] ?: 0.0) - tx.amount
                    }
                }
                TransactionType.TRANSFER -> {
                    if (tx.accountId in includedIds) {
                        balances[tx.accountId] = (balances[tx.accountId] ?: 0.0) - tx.amount - tx.feeAmount
                    }
                    tx.toAccountId?.let { dest ->
                        if (dest in includedIds) {
                            balances[dest] = (balances[dest] ?: 0.0) + tx.amount
                        }
                    }
                }
            }
        }

        return includedAccounts.map { acc ->
            NetWorthAccountSnapshot(
                account = acc,
                groupName = groupNames[acc.groupId] ?: "Account",
                nature = bundle.natureOf(acc),
                balance = balances[acc.id] ?: acc.initialBalance
            )
        }.sortedWith(
            compareBy<NetWorthAccountSnapshot> { it.nature != AccountNature.ASSET }
                .thenByDescending { abs(it.balance) }
        )
    }

    fun buildCsvExport(bundle: LedgerDataBundle): String {
        return LedgerExcelExporter.buildCsv(bundle)
    }

    fun restoreBackup(
        snapshot: com.example.util.LedgerBackupSnapshot,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.restoreFullBackup(currentUserId, snapshot)
            if (res.isSuccess) {
                val txCount = snapshot.transactions.size
                val accCount = snapshot.accounts.size
                _toastMessage.tryEmit(
                    "Backup restored ($accCount accounts, $txCount ${if (txCount == 1) "entry" else "entries"})"
                )
                onComplete(true)
            } else {
                val err = res.exceptionOrNull()
                Log.w(TAG, "Backup restore failed", err)
                _toastMessage.tryEmit(err?.localizedMessage ?: "Failed to restore backup")
                onComplete(false)
            }
        }
    }

    fun importExcelTransactions(
        bundle: LedgerDataBundle,
        preview: LedgerImportPreview,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                // 1. Resolve or create any missing Accounts
                val accountIdByLower = mutableMapOf<String, String>()
                bundle.accounts.sortedBy { it.archived }.forEach { acc ->
                    accountIdByLower.putIfAbsent(acc.name.trim().lowercase(Locale.US), acc.id)
                }

                val defaultGroup = bundle.activeGroups.firstOrNull { it.nature() == AccountNature.ASSET }
                    ?: bundle.activeGroups.firstOrNull()
                    ?: bundle.accountGroups.firstOrNull()
                val fallbackGroupId = if (defaultGroup != null) {
                    defaultGroup.id
                } else {
                    val newGrpId = "grp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                    repository.saveAccountGroup(
                        userId = currentUserId,
                        existingId = newGrpId,
                        name = "Accounts",
                        groupType = AccountNature.ASSET,
                        sortOrder = 0L
                    ).getOrThrow()
                    newGrpId
                }

                var nextAccountSort = (bundle.accounts.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                preview.newAccountNames.forEach { accName ->
                    val key = accName.trim().lowercase(Locale.US)
                    if (!accountIdByLower.containsKey(key)) {
                        val newAccId = "acc_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        repository.saveAccount(
                            userId = currentUserId,
                            existingId = newAccId,
                            groupId = fallbackGroupId,
                            name = accName.trim(),
                            initialBalance = 0.0,
                            accountType = AccountNature.ASSET,
                            note = "Created during Excel import",
                            sortOrder = nextAccountSort++,
                            includeInNetWorth = true
                        ).getOrThrow()
                        accountIdByLower[key] = newAccId
                    }
                }

                // 2. Resolve or create any missing Expense / Income Categories
                val expenseCatIdByLower = mutableMapOf<String, String>()
                val incomeCatIdByLower = mutableMapOf<String, String>()
                bundle.categories.forEach { cat ->
                    val key = cat.name.trim().lowercase(Locale.US)
                    when (cat.categoryType()) {
                        CategoryType.EXPENSE -> expenseCatIdByLower.putIfAbsent(key, cat.id)
                        CategoryType.INCOME -> incomeCatIdByLower.putIfAbsent(key, cat.id)
                    }
                }

                val palette = com.example.ui.theme.ChartColorHexes
                var nextCatSort = (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                var colorIdx = bundle.categories.size

                preview.newExpenseCategoryNames.forEach { catName ->
                    val key = catName.trim().lowercase(Locale.US)
                    if (!expenseCatIdByLower.containsKey(key)) {
                        val newCatId = "cat_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        val subsForCat = preview.transactions
                            .filter { it.type == TransactionType.EXPENSE && it.categoryName.equals(catName, ignoreCase = true) }
                            .mapNotNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
                            .distinct()
                        repository.saveCategory(
                            userId = currentUserId,
                            existingId = newCatId,
                            name = catName.trim(),
                            type = CategoryType.EXPENSE,
                            colorHex = palette[(colorIdx++) % palette.size],
                            subcategories = subsForCat,
                            sortOrder = nextCatSort++
                        ).getOrThrow()
                        expenseCatIdByLower[key] = newCatId
                    }
                }

                preview.newIncomeCategoryNames.forEach { catName ->
                    val key = catName.trim().lowercase(Locale.US)
                    if (!incomeCatIdByLower.containsKey(key)) {
                        val newCatId = "cat_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        val subsForCat = preview.transactions
                            .filter { it.type == TransactionType.INCOME && it.categoryName.equals(catName, ignoreCase = true) }
                            .mapNotNull { it.subcategory?.takeIf { s -> s.isNotBlank() } }
                            .distinct()
                        repository.saveCategory(
                            userId = currentUserId,
                            existingId = newCatId,
                            name = catName.trim(),
                            type = CategoryType.INCOME,
                            colorHex = palette[(colorIdx++) % palette.size],
                            subcategories = subsForCat,
                            sortOrder = nextCatSort++
                        ).getOrThrow()
                        incomeCatIdByLower[key] = newCatId
                    }
                }

                // 2b. Ensure any new Expense/Income Ledgers (subcategories) on existing categories are saved
                var hasAnySubcategory = false
                val newSubsByExistingCatId = mutableMapOf<String, MutableList<String>>()
                preview.transactions.forEach { parsed ->
                    val sub = parsed.subcategory?.trim().orEmpty()
                    if (sub.isNotEmpty()) {
                        hasAnySubcategory = true
                        val existingId = parsed.existingCategoryId
                        if (existingId != null) {
                            newSubsByExistingCatId.getOrPut(existingId) { mutableListOf() }.add(sub)
                        }
                    }
                }
                newSubsByExistingCatId.forEach { (catId, incomingSubs) ->
                    val existingCat = bundle.categories.firstOrNull { it.id == catId } ?: return@forEach
                    val merged = existingCat.subcategories.toMutableList()
                    var changed = false
                    incomingSubs.forEach { sub ->
                        if (merged.none { it.equals(sub, ignoreCase = true) }) {
                            merged.add(sub)
                            changed = true
                        }
                    }
                    if (changed) {
                        repository.saveCategory(
                            userId = currentUserId,
                            existingId = existingCat.id,
                            name = existingCat.name,
                            type = existingCat.categoryType(),
                            colorHex = existingCat.colorHex,
                            subcategories = merged,
                            sortOrder = existingCat.sortOrder
                        ).getOrThrow()
                    }
                }
                if (hasAnySubcategory && !bundle.settings.subcategoryEnabled) {
                    val s = bundle.settings
                    repository.updateSettings(
                        userId = currentUserId,
                        mainCurrencyCode = s.mainCurrencyCode,
                        mainCurrencySymbol = s.mainCurrencySymbol,
                        subcategoryEnabled = true,
                        startScreen = s.startScreen,
                        monthlyStartDate = s.monthlyStartDate,
                        weeklyStartDay = s.weeklyStartDay
                    )
                }

                // 3. Persist all parsed transactions in order
                var importedCount = 0
                val baseTimestamp = System.currentTimeMillis()
                preview.transactions.forEachIndexed { idx, parsed ->
                    val resolvedAccId = parsed.existingAccountId
                        ?: accountIdByLower[parsed.accountName.trim().lowercase(Locale.US)]
                        ?: return@forEachIndexed

                    val resolvedToAccId = if (parsed.type == TransactionType.TRANSFER) {
                        parsed.existingToAccountId
                            ?: parsed.toAccountName?.trim()?.lowercase(Locale.US)?.let { accountIdByLower[it] }
                    } else null

                    val resolvedCatId = when (parsed.type) {
                        TransactionType.EXPENSE -> parsed.existingCategoryId
                            ?: parsed.categoryName?.trim()?.lowercase(Locale.US)?.let { expenseCatIdByLower[it] }
                        TransactionType.INCOME -> parsed.existingCategoryId
                            ?: parsed.categoryName?.trim()?.lowercase(Locale.US)?.let { incomeCatIdByLower[it] }
                        TransactionType.TRANSFER -> null
                    }

                    val tx = LedgerTransaction(
                        id = "",
                        userId = currentUserId,
                        type = parsed.type.name,
                        amount = parsed.amount,
                        feeAmount = parsed.feeAmount,
                        epochDay = parsed.epochDay,
                        timestampMillis = baseTimestamp + idx,
                        accountId = resolvedAccId,
                        toAccountId = resolvedToAccId,
                        categoryId = resolvedCatId,
                        subcategory = parsed.subcategory,
                        note = parsed.note,
                        note2 = parsed.note2,
                        tagging = parsed.tagging,
                        toTagging = parsed.toTagging,
                        description = parsed.description,
                        favorite = parsed.favorite,
                        repeatFrequency = parsed.repeatFrequency
                    )
                    repository.saveTransaction(currentUserId, null, tx).getOrThrow()
                    importedCount++
                }

                _toastMessage.tryEmit("Imported $importedCount ledger ${if (importedCount == 1) "entry" else "entries"}")
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Excel import failed", e)
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to import Excel entries")
                onComplete(false)
            }
        }
    }

    fun massUploadLedgers(
        bundle: LedgerDataBundle,
        preview: LedgerMasterUploadPreview,
        groupNatureOverrides: Map<String, AccountNature> = emptyMap(),
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                // 1. Resolve or create any referenced Main Groups & new Account Sub Groups first
                val mainGroupIdByLower = mutableMapOf<String, String>()
                bundle.effectiveMainGroups.forEach { mg ->
                    mainGroupIdByLower.putIfAbsent(mg.name.trim().lowercase(Locale.US), mg.id)
                }
                var nextMainSort = (bundle.effectiveMainGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L

                val groupIdByLower = mutableMapOf<String, Pair<String, AccountNature>>()
                bundle.accountGroups.sortedBy { it.archived }.forEach { grp ->
                    groupIdByLower.putIfAbsent(grp.name.trim().lowercase(Locale.US), grp.id to grp.nature())
                }

                var nextGroupSort = (bundle.accountGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                preview.newGroups.forEach { proposal ->
                    val key = proposal.name.trim().lowercase(Locale.US)
                    if (!groupIdByLower.containsKey(key)) {
                        val nature = groupNatureOverrides[proposal.name] ?: proposal.inferredNature
                        val resolvedMainGroupId = proposal.mainGroupName?.trim()?.takeIf { it.isNotEmpty() }?.let { mgName ->
                            val mgKey = mgName.lowercase(Locale.US)
                            mainGroupIdByLower[mgKey] ?: run {
                                val newMainId = "mg_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                                repository.saveMainGroup(
                                    userId = currentUserId,
                                    existingId = newMainId,
                                    name = mgName,
                                    nature = nature,
                                    sortOrder = nextMainSort++
                                ).getOrThrow()
                                mainGroupIdByLower[mgKey] = newMainId
                                newMainId
                            }
                        } ?: if (nature == AccountNature.LIABILITY) {
                            MainAccountGroup.DEFAULT_LIABILITIES_ID
                        } else {
                            MainAccountGroup.DEFAULT_ASSETS_ID
                        }

                        val newGroupId = "grp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        repository.saveAccountGroup(
                            userId = currentUserId,
                            existingId = newGroupId,
                            name = proposal.name.trim(),
                            groupType = nature,
                            sortOrder = nextGroupSort++,
                            mainGroupId = resolvedMainGroupId
                        ).getOrThrow()
                        groupIdByLower[key] = newGroupId to nature
                    }
                }

                // 2. Create all parsed Account ledgers and Expense/Income category ledgers
                val palette = com.example.ui.theme.ChartColorHexes
                var nextAccountSort = (bundle.accounts.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                var nextCategorySort = (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                var colorIdx = bundle.categories.size
                var createdCount = 0

                val categoryById = bundle.categories.associateBy { it.id }.toMutableMap()
                val updatedCategoryIds = mutableSetOf<String>()

                preview.items.forEach { item ->
                    when (item.kind) {
                        LedgerUploadKind.ACCOUNT -> {
                            val resolved = groupIdByLower[item.groupName.trim().lowercase(Locale.US)]
                            val groupId = item.existingGroupId ?: resolved?.first ?: return@forEach
                            val nature = resolved?.second ?: item.inferredNature
                            repository.saveAccount(
                                userId = currentUserId,
                                existingId = null,
                                groupId = groupId,
                                name = item.ledgerName,
                                initialBalance = item.openingBalance,
                                accountType = nature,
                                note = null,
                                sortOrder = nextAccountSort++,
                                includeInNetWorth = item.includeInNetWorth
                            ).getOrThrow()
                            createdCount++
                        }

                        LedgerUploadKind.EXPENSE_CATEGORY -> {
                            repository.saveCategory(
                                userId = currentUserId,
                                existingId = null,
                                name = item.ledgerName,
                                type = CategoryType.EXPENSE,
                                colorHex = palette[(colorIdx++) % palette.size],
                                subcategories = emptyList(),
                                sortOrder = nextCategorySort++
                            ).getOrThrow()
                            createdCount++
                        }

                        LedgerUploadKind.INCOME_CATEGORY -> {
                            repository.saveCategory(
                                userId = currentUserId,
                                existingId = null,
                                name = item.ledgerName,
                                type = CategoryType.INCOME,
                                colorHex = palette[(colorIdx++) % palette.size],
                                subcategories = emptyList(),
                                sortOrder = nextCategorySort++
                            ).getOrThrow()
                            createdCount++
                        }

                        LedgerUploadKind.EXPENSE_LEDGER, LedgerUploadKind.INCOME_LEDGER -> {
                            val parentId = item.existingCategoryId ?: return@forEach
                            val parent = categoryById[parentId] ?: return@forEach
                            if (parent.subcategories.none { it.equals(item.ledgerName, ignoreCase = true) }) {
                                categoryById[parentId] = parent.copy(
                                    subcategories = parent.subcategories + item.ledgerName
                                )
                                updatedCategoryIds.add(parentId)
                                createdCount++
                            }
                        }
                    }
                }

                updatedCategoryIds.forEach { catId ->
                    val updated = categoryById[catId] ?: return@forEach
                    repository.saveCategory(
                        userId = currentUserId,
                        existingId = updated.id,
                        name = updated.name,
                        type = updated.categoryType(),
                        colorHex = updated.colorHex,
                        subcategories = updated.subcategories,
                        sortOrder = updated.sortOrder
                    ).getOrThrow()
                }

                if (updatedCategoryIds.isNotEmpty() && !bundle.settings.subcategoryEnabled) {
                    val s = bundle.settings
                    repository.updateSettings(
                        userId = currentUserId,
                        mainCurrencyCode = s.mainCurrencyCode,
                        mainCurrencySymbol = s.mainCurrencySymbol,
                        subcategoryEnabled = true,
                        startScreen = s.startScreen,
                        monthlyStartDate = s.monthlyStartDate,
                        weeklyStartDay = s.weeklyStartDay
                    )
                }

                _toastMessage.tryEmit("Uploaded $createdCount ${if (createdCount == 1) "ledger" else "ledgers"}")
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Mass ledger upload failed", e)
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to upload ledgers")
                onComplete(false)
            }
        }
    }

    /**
     * Applies the Accounts Master and Income & Expenses Master of a Mass Import, using the same plan
     * the preview showed ([MasterImportPlanner]). Existing items are reused; misplaced ones are moved.
     */
    fun applyMasters(
        bundle: LedgerDataBundle,
        accountRows: List<com.example.util.LedgerWorkbookUtil.AccountMasterRow>,
        incomeExpenseRows: List<com.example.util.LedgerWorkbookUtil.IncomeExpenseMasterRow>,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                fun key(v: String) = v.trim().lowercase(Locale.US)
                fun newId(prefix: String) = "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

                // ---------------- Accounts Master ----------------
                if (accountRows.isNotEmpty()) {
                    val plan = com.example.util.MasterImportPlanner.planAccounts(bundle, accountRows)
                    val mainIdByKey = HashMap<String, Pair<String, AccountNature>>()
                    bundle.effectiveMainGroups.filter { !it.archived }.forEach {
                        mainIdByKey.putIfAbsent(key(it.name), it.id to it.accountNature())
                    }
                    var nextMainSort = (bundle.effectiveMainGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    plan.newMainGroups.forEach { mg ->
                        val id = newId("mg")
                        repository.saveMainGroup(currentUserId, id, mg.name, mg.nature, nextMainSort++).getOrThrow()
                        mainIdByKey[key(mg.name)] = id to mg.nature
                    }
                    val groupIdByKey = HashMap<String, Pair<String, AccountNature>>()
                    bundle.activeGroups.forEach { g ->
                        groupIdByKey.putIfAbsent(key(g.name), g.id to (bundle.groupNatureById[g.id] ?: g.nature()))
                    }
                    var nextGroupSort = (bundle.accountGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    plan.newSubGroups.forEach { sg ->
                        val (mainId, nature) = mainIdByKey[key(sg.mainGroup)] ?: return@forEach
                        val id = newId("grp")
                        repository.saveAccountGroup(currentUserId, id, sg.name, nature, nextGroupSort++, mainId).getOrThrow()
                        groupIdByKey[key(sg.name)] = id to nature
                    }
                    plan.movedSubGroups.forEach { mv ->
                        val (mainId, nature) = mainIdByKey[key(mv.toMainGroup)] ?: return@forEach
                        val grp = bundle.accountGroups.firstOrNull { it.id == mv.groupId } ?: return@forEach
                        repository.saveAccountGroup(currentUserId, grp.id, grp.name, nature, grp.sortOrder, mainId).getOrThrow()
                        groupIdByKey[key(grp.name)] = grp.id to nature
                        // Ledgers in the sub-group take the nature of their new main group.
                        bundle.activeAccounts.filter { it.groupId == grp.id && it.nature() != nature }.forEach { acc ->
                            repository.saveAccount(
                                currentUserId, acc.id, acc.groupId, acc.name, acc.initialBalance,
                                nature, acc.note, acc.sortOrder, acc.includeInNetWorth
                            ).getOrThrow()
                        }
                    }
                    var nextAccountSort = (bundle.accounts.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    plan.newLedgers.forEach { row ->
                        val (groupId, nature) = groupIdByKey[key(row.subGroup)] ?: return@forEach
                        repository.saveAccount(
                            currentUserId, null, groupId, row.ledger.trim(), row.openingBalance ?: 0.0,
                            nature, null, nextAccountSort++, true
                        ).getOrThrow()
                    }
                    val balanceById = plan.balanceUpdates.associate { it.accountId to it.openingBalance }
                    val movedById = plan.movedLedgers.associateBy { it.accountId }
                    (balanceById.keys + movedById.keys).forEach { accId ->
                        val acc = bundle.accounts.firstOrNull { it.id == accId } ?: return@forEach
                        val target = movedById[accId]?.let { groupIdByKey[key(it.toSubGroup)] }
                        repository.saveAccount(
                            currentUserId, acc.id, target?.first ?: acc.groupId, acc.name,
                            balanceById[accId] ?: acc.initialBalance,
                            target?.second ?: acc.nature(), acc.note, acc.sortOrder, acc.includeInNetWorth
                        ).getOrThrow()
                    }
                }

                // ---------------- Income & Expenses Master ----------------
                if (incomeExpenseRows.isNotEmpty()) {
                    val plan = com.example.util.MasterImportPlanner.planIncomeExpense(bundle, incomeExpenseRows)
                    val palette = com.example.ui.theme.ChartColorHexes
                    var colorIdx = bundle.categories.size
                    var nextCategorySort = (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    val cats = LinkedHashMap<Pair<CategoryType, String>, Category>()
                    bundle.categories.forEach { cats.putIfAbsent(it.categoryType() to key(it.name), it) }
                    val touched = LinkedHashSet<String>()
                    plan.newSubGroups.forEach { nc ->
                        val cat = Category(
                            id = newId("cat"),
                            name = nc.name,
                            type = nc.type.name,
                            colorHex = palette[(colorIdx++) % palette.size],
                            subcategories = emptyList(),
                            sortOrder = nextCategorySort++
                        )
                        cats[nc.type to key(nc.name)] = cat
                        touched += cat.id
                    }
                    plan.newLedgers.forEach { row ->
                        val k = row.type to key(row.subGroup)
                        val cat = cats[k] ?: return@forEach
                        cats[k] = cat.copy(subcategories = cat.subcategories + row.ledger.trim())
                        touched += cat.id
                    }
                    val txUpdates = mutableListOf<LedgerTransaction>()
                    plan.movedLedgers.forEach { mv ->
                        val fromKey = cats.entries.firstOrNull { it.value.id == mv.fromCategoryId }?.key ?: return@forEach
                        val from = cats.getValue(fromKey)
                        cats[fromKey] = from.copy(subcategories = from.subcategories.filterNot { key(it) == key(mv.ledger) })
                        val toKey = mv.toType to key(mv.toSubGroup)
                        val to = cats[toKey] ?: return@forEach
                        cats[toKey] = to.copy(subcategories = to.subcategories + mv.ledger)
                        touched += from.id
                        touched += to.id
                        bundle.transactions.filter {
                            it.categoryId == from.id && it.subcategory?.let { s -> key(s) == key(mv.ledger) } == true
                        }.forEach { txUpdates += it.copy(categoryId = to.id) }
                    }
                    cats.values.filter { it.id in touched }.forEach { cat ->
                        repository.saveCategory(
                            currentUserId, cat.id, cat.name, cat.categoryType(), cat.colorHex,
                            cat.subcategories, cat.sortOrder
                        ).getOrThrow()
                    }
                    txUpdates.forEach { repository.saveTransaction(currentUserId, it.id, it).getOrThrow() }
                    if (plan.newLedgers.isNotEmpty() && !bundle.settings.subcategoryEnabled) {
                        val st = bundle.settings
                        repository.updateSettings(
                            userId = currentUserId,
                            mainCurrencyCode = st.mainCurrencyCode,
                            mainCurrencySymbol = st.mainCurrencySymbol,
                            subcategoryEnabled = true,
                            startScreen = st.startScreen,
                            monthlyStartDate = st.monthlyStartDate,
                            weeklyStartDay = st.weeklyStartDay
                        )
                    }
                }
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Master import failed", e)
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to import the master sheets")
                onComplete(false)
            }
        }
    }

    /**
     * Saves a ledger from the unified editor: Category (Assets / Liabilities / Expenses / Income),
     * Main Group, Sub Group and Ledger name. Missing main groups and sub groups are created.
     *
     * A ledger can move between Accounts and Expenses / Income. Its entries are converted so balances
     * stay right: an Expense ledger that becomes an account turns "paid from A" entries into transfers
     * from A to the new account (and Income entries into transfers to A), and the reverse when an
     * account becomes an Expense / Income ledger. Entries that cannot be converted block the move.
     */
    fun saveLedgerEdit(
        bundle: LedgerDataBundle,
        source: LedgerEditSource?,
        request: LedgerEditRequest,
        onComplete: (Boolean) -> Unit = {}
    ) {
        if (source != null && request.applyToExisting) {
            val reSource = when (source) {
                is LedgerEditSource.AccountLedger -> ReclassSource.AccountLedger(source.account)
                is LedgerEditSource.CategoryLedger -> ReclassSource.IncomeExpenseLedger(source.categoryId, source.ledgerName)
            }
            reclassify(
                bundle,
                reSource,
                ReclassTarget(
                    level = ClassLevel.LEDGER,
                    mainGroup = request.mainGroup,
                    name = request.name,
                    subGroup = request.subGroup,
                    openingBalance = if (request.master == LedgerMaster.ACCOUNTS) request.openingBalance else null,
                    includeInNetWorth = if (request.master == LedgerMaster.ACCOUNTS) request.includeInNetWorth else null
                ),
                onComplete
            )
            return
        }
        val cleanName = request.name.trim().take(60)
        // No sub-group given: the ledger stands in as its own sub-group.
        val cleanSub = request.subGroup.trim().take(60).ifEmpty { cleanName }
        if (cleanName.isEmpty() || cleanSub.isEmpty()) {
            _toastMessage.tryEmit("Ledger name and Sub Group are required")
            onComplete(false)
            return
        }
        viewModelScope.launch {
            try {
                fun key(v: String) = v.trim().lowercase(Locale.US)
                fun newId(prefix: String) = "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val toAccount = request.master == LedgerMaster.ACCOUNTS

                // ---- Resolve the target container (sub-group / category) ----
                var targetGroupId: String? = null
                var targetNature = AccountNature.ASSET
                var targetCategory: Category? = null
                if (toAccount) {
                    val mainName = request.mainGroup.trim().take(60).ifEmpty { "Assets" }
                    val main = bundle.effectiveMainGroups.firstOrNull { !it.archived && key(it.name) == key(mainName) }
                    targetNature = main?.accountNature() ?: com.example.util.LedgerWorkbookUtil.natureForMainGroupName(mainName)
                    val mainId = main?.id ?: newId("mg").also { id ->
                        repository.saveMainGroup(
                            userId = currentUserId,
                            existingId = id,
                            name = mainName,
                            nature = targetNature,
                            sortOrder = (bundle.effectiveMainGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                        ).getOrThrow()
                    }
                    val group = bundle.activeGroups.firstOrNull { it.resolvedMainGroupId() == mainId && key(it.name) == key(cleanSub) }
                    targetGroupId = group?.id ?: newId("grp").also { id ->
                        repository.saveAccountGroup(
                            userId = currentUserId,
                            existingId = id,
                            name = cleanSub,
                            groupType = targetNature,
                            sortOrder = (bundle.accountGroups.maxOfOrNull { it.sortOrder } ?: 0L) + 1L,
                            mainGroupId = mainId
                        ).getOrThrow()
                    }
                } else {
                    val type = if (key(request.mainGroup) == "income") CategoryType.INCOME else CategoryType.EXPENSE
                    targetCategory = bundle.categories.firstOrNull { it.categoryType() == type && key(it.name) == key(cleanSub) }
                        ?: Category(
                            id = newId("cat"),
                            name = cleanSub,
                            type = type.name,
                            colorHex = com.example.ui.theme.ChartColorHexes[bundle.categories.size % com.example.ui.theme.ChartColorHexes.size],
                            subcategories = emptyList(),
                            sortOrder = (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                        )
                }

                suspend fun saveCat(cat: Category) {
                    repository.saveCategory(
                        userId = currentUserId,
                        existingId = cat.id,
                        name = cat.name,
                        type = cat.categoryType(),
                        colorHex = cat.colorHex,
                        subcategories = cat.subcategories,
                        sortOrder = cat.sortOrder,
                        mainGroup = cat.mainGroup
                    ).getOrThrow()
                }

                suspend fun ensureSubcategoryDisplay() {
                    if (!bundle.settings.subcategoryEnabled) {
                        val st = bundle.settings
                        repository.updateSettings(
                            userId = currentUserId,
                            mainCurrencyCode = st.mainCurrencyCode,
                            mainCurrencySymbol = st.mainCurrencySymbol,
                            subcategoryEnabled = true,
                            startScreen = st.startScreen,
                            monthlyStartDate = st.monthlyStartDate,
                            weeklyStartDay = st.weeklyStartDay
                        )
                    }
                }

                var message = "Ledger \"$cleanName\" saved"
                // "Only new entries": keep the old ledger (and its history) as it is and add a new one.
                val effectiveSource = if (request.applyToExisting) source else null
                when (effectiveSource) {
                    null -> {
                        if (toAccount) {
                            repository.saveAccount(
                                userId = currentUserId,
                                existingId = null,
                                groupId = targetGroupId!!,
                                name = cleanName,
                                initialBalance = request.openingBalance,
                                accountType = targetNature,
                                note = null,
                                sortOrder = (bundle.accounts.maxOfOrNull { it.sortOrder } ?: 0L) + 1L,
                                includeInNetWorth = request.includeInNetWorth
                            ).getOrThrow()
                        } else {
                            val cat = targetCategory!!
                            if (cat.subcategories.any { it.equals(cleanName, ignoreCase = true) }) {
                                _toastMessage.tryEmit("\"$cleanName\" already exists under ${cat.name}")
                                onComplete(false)
                                return@launch
                            }
                            saveCat(cat.copy(subcategories = cat.subcategories + cleanName))
                            ensureSubcategoryDisplay()
                        }
                    }

                    is LedgerEditSource.AccountLedger -> {
                        val acc = effectiveSource.account
                        if (toAccount) {
                            repository.saveAccount(
                                userId = currentUserId,
                                existingId = acc.id,
                                groupId = targetGroupId!!,
                                name = cleanName,
                                initialBalance = request.openingBalance,
                                accountType = targetNature,
                                note = acc.note,
                                sortOrder = acc.sortOrder,
                                includeInNetWorth = request.includeInNetWorth
                            ).getOrThrow()
                        } else {
                            // Account -> Expense / Income ledger
                            val cat = targetCategory!!
                            val isIncome = cat.categoryType() == CategoryType.INCOME
                            val ledgerName = cat.subcategories.firstOrNull { it.equals(cleanName, ignoreCase = true) } ?: cleanName
                            val related = bundle.transactions.filter { it.accountId == acc.id || it.toAccountId == acc.id }
                            val converted = mutableListOf<LedgerTransaction>()
                            var blocked = 0
                            related.forEach { tx ->
                                val isTransfer = tx.txType() == TransactionType.TRANSFER
                                when {
                                    // Money moved from X into this ledger = spending from X
                                    isTransfer && tx.toAccountId == acc.id && tx.accountId != acc.id && !isIncome -> converted += tx.copy(
                                        type = TransactionType.EXPENSE.name,
                                        toAccountId = null,
                                        toTagging = null,
                                        categoryId = cat.id,
                                        subcategory = ledgerName
                                    )
                                    // Money moved from this ledger into X = income received in X
                                    isTransfer && tx.accountId == acc.id && !tx.toAccountId.isNullOrBlank() && tx.toAccountId != acc.id && isIncome -> converted += tx.copy(
                                        type = TransactionType.INCOME.name,
                                        accountId = tx.toAccountId,
                                        tagging = tx.toTagging,
                                        toAccountId = null,
                                        toTagging = null,
                                        categoryId = cat.id,
                                        subcategory = ledgerName
                                    )
                                    else -> blocked++
                                }
                            }
                            if (blocked > 0) {
                                val kind = if (isIncome) "Income" else "Expense"
                                _toastMessage.tryEmit(
                                    "Can't move \"${acc.name}\" to $kind: $blocked ${if (blocked == 1) "entry uses" else "entries use"} it as a paying account. Edit or delete those entries first."
                                )
                                onComplete(false)
                                return@launch
                            }
                            converted.forEach { repository.saveTransaction(currentUserId, it.id, it).getOrThrow() }
                            if (cat.subcategories.none { it.equals(ledgerName, ignoreCase = true) }) {
                                saveCat(cat.copy(subcategories = cat.subcategories + ledgerName))
                            } else if (cat != bundle.categories.firstOrNull { it.id == cat.id }) {
                                saveCat(cat)
                            }
                            ensureSubcategoryDisplay()
                            repository.setAccountArchived(currentUserId, acc.id, true).getOrThrow()
                            message = "Moved \"$cleanName\" to ${if (isIncome) "Income" else "Expenses"} (${converted.size} entries converted)"
                        }
                    }

                    is LedgerEditSource.CategoryLedger -> {
                        val oldCat = bundle.categories.firstOrNull { it.id == effectiveSource.categoryId }
                            ?: error("Sub-group not found")
                        val oldName = effectiveSource.ledgerName
                        val related = bundle.transactions.filter {
                            it.categoryId == oldCat.id && it.subcategory?.trim()?.equals(oldName.trim(), ignoreCase = true) == true
                        }
                        val oldWithout = oldCat.copy(subcategories = oldCat.subcategories.filterNot { it.equals(oldName, ignoreCase = true) })
                        if (toAccount) {
                            // Expense / Income ledger -> Account
                            val newAccId = newId("acc")
                            repository.saveAccount(
                                userId = currentUserId,
                                existingId = newAccId,
                                groupId = targetGroupId!!,
                                name = cleanName,
                                initialBalance = request.openingBalance,
                                accountType = targetNature,
                                note = null,
                                sortOrder = (bundle.accounts.maxOfOrNull { it.sortOrder } ?: 0L) + 1L,
                                includeInNetWorth = request.includeInNetWorth
                            ).getOrThrow()
                            related.forEach { tx ->
                                val updated = if (tx.txType() == TransactionType.INCOME) {
                                    tx.copy(
                                        type = TransactionType.TRANSFER.name,
                                        accountId = newAccId,
                                        tagging = null,
                                        toAccountId = tx.accountId,
                                        toTagging = tx.tagging,
                                        categoryId = null,
                                        subcategory = null
                                    )
                                } else {
                                    tx.copy(
                                        type = TransactionType.TRANSFER.name,
                                        toAccountId = newAccId,
                                        toTagging = null,
                                        categoryId = null,
                                        subcategory = null
                                    )
                                }
                                repository.saveTransaction(currentUserId, tx.id, updated).getOrThrow()
                            }
                            saveCat(oldWithout)
                            message = "Moved \"$cleanName\" to Accounts (${related.size} entries converted to transfers)"
                        } else {
                            val target = targetCategory!!
                            if (target.id == oldCat.id) {
                                // Same sub group: rename in place (and maybe a new main group)
                                if (!oldName.equals(cleanName, ignoreCase = true) &&
                                    target.subcategories.any { it.equals(cleanName, ignoreCase = true) }
                                ) {
                                    _toastMessage.tryEmit("\"$cleanName\" already exists under ${target.name}")
                                    onComplete(false)
                                    return@launch
                                }
                                saveCat(target.copy(subcategories = target.subcategories.map { if (it.equals(oldName, ignoreCase = true)) cleanName else it }))
                            } else {
                                val ledgerName = target.subcategories.firstOrNull { it.equals(cleanName, ignoreCase = true) } ?: cleanName
                                saveCat(oldWithout)
                                saveCat(
                                    if (target.subcategories.any { it.equals(ledgerName, ignoreCase = true) }) target
                                    else target.copy(subcategories = target.subcategories + ledgerName)
                                )
                            }
                            val newType = target.categoryType()
                            related.forEach { tx ->
                                val flipped = when {
                                    newType == oldCat.categoryType() -> tx.txType()
                                    newType == CategoryType.INCOME -> TransactionType.INCOME
                                    else -> TransactionType.EXPENSE
                                }
                                repository.saveTransaction(
                                    currentUserId,
                                    tx.id,
                                    tx.copy(type = flipped.name, categoryId = target.id, subcategory = cleanName)
                                ).getOrThrow()
                            }
                        }
                    }
                }
                _toastMessage.tryEmit(message)
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Ledger save failed", e)
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to save ledger")
                onComplete(false)
            }
        }
    }

    /**
     * Moves any main group, sub-group or ledger to any level and main group, across Accounts and
     * Income & Expenses, converting its entries. Works out every change first, so a move that is
     * blocked changes nothing.
     */
    fun reclassify(
        bundle: LedgerDataBundle,
        source: ReclassSource,
        target: ReclassTarget,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val plan = try {
            ReclassPlanner(bundle).plan(source, target)
        } catch (e: Exception) {
            Log.w(TAG, "Reclassify plan failed", e)
            ReclassPlan(error = e.localizedMessage ?: "Couldn't work out the move")
        }
        plan.error?.let {
            _toastMessage.tryEmit(it)
            onComplete(false)
            return
        }
        viewModelScope.launch {
            try {
                applyReclassPlan(bundle, plan)
                _toastMessage.tryEmit(plan.summary)
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Reclassify failed", e)
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to move")
                onComplete(false)
            }
        }
    }

    private suspend fun applyReclassPlan(bundle: LedgerDataBundle, plan: ReclassPlan) {
        val uid = currentUserId
        plan.mainGroups.forEach { repository.saveMainGroup(uid, it.id, it.name, it.accountNature(), it.sortOrder).getOrThrow() }
        plan.groups.forEach {
            repository.saveAccountGroup(uid, it.id, it.name, it.nature(), it.sortOrder, it.mainGroupId).getOrThrow()
        }
        plan.accounts.forEach {
            repository.saveAccount(
                uid, it.id, it.groupId, it.name, it.initialBalance, it.nature(), it.note, it.sortOrder, it.includeInNetWorth
            ).getOrThrow()
            if (it.archived.not() && bundle.accounts.firstOrNull { a -> a.id == it.id }?.archived == true) {
                repository.setAccountArchived(uid, it.id, false).getOrThrow()
            }
        }
        plan.categories.forEach {
            repository.saveCategory(uid, it.id, it.name, it.categoryType(), it.colorHex, it.subcategories, it.sortOrder, it.mainGroup)
                .getOrThrow()
        }
        plan.transactions.forEach { repository.saveTransaction(uid, it.id, it).getOrThrow() }
        plan.deleteAccounts.forEach { repository.deleteAccount(uid, it).getOrThrow() }
        plan.deleteGroups.forEach { repository.deleteAccountGroup(uid, it).getOrThrow() }
        plan.deleteMainGroups.forEach { repository.deleteMainGroup(uid, it).getOrThrow() }
        plan.deleteCategories.forEach { repository.deleteCategory(uid, it).getOrThrow() }
        if (plan.needsSubcategories && !bundle.settings.subcategoryEnabled) {
            val st = bundle.settings
            repository.updateSettings(
                userId = uid,
                mainCurrencyCode = st.mainCurrencyCode,
                mainCurrencySymbol = st.mainCurrencySymbol,
                subcategoryEnabled = true,
                startScreen = st.startScreen,
                monthlyStartDate = st.monthlyStartDate,
                weeklyStartDay = st.weeklyStartDay
            )
        }
    }

    fun uploadIncomeExpenseCategories(
        bundle: LedgerDataBundle,
        preview: IncomeExpenseUploadPreview,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                val palette = com.example.ui.theme.ChartColorHexes
                var nextCategorySort = (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                var colorIdx = bundle.categories.size

                val existingCategoryById = bundle.categories.associateBy { it.id }.toMutableMap()
                val updatedExistingCategoryIds = mutableSetOf<String>()

                // Track brand-new categories keyed by (type, lowerName) -> (canonicalName, subcategories)
                val newCategories = LinkedHashMap<Pair<CategoryType, String>, Pair<String, MutableList<String>>>()
                var addedLedgersCount = 0

                preview.items.forEach { item ->
                    val existingId = item.existingCategoryId
                    if (existingId != null) {
                        val ledgerName = item.ledgerName ?: return@forEach
                        val parent = existingCategoryById[existingId] ?: return@forEach
                        if (parent.subcategories.none { it.equals(ledgerName, ignoreCase = true) }) {
                            existingCategoryById[existingId] = parent.copy(
                                subcategories = parent.subcategories + ledgerName
                            )
                            updatedExistingCategoryIds.add(existingId)
                            addedLedgersCount++
                        }
                    } else {
                        val key = item.type to item.categoryName.trim().lowercase(Locale.US)
                        val entry = newCategories.getOrPut(key) { item.categoryName.trim() to mutableListOf() }
                        val ledgerName = item.ledgerName
                        if (ledgerName != null && entry.second.none { it.equals(ledgerName, ignoreCase = true) }) {
                            entry.second.add(ledgerName)
                            addedLedgersCount++
                        }
                    }
                }

                // 1. Save all brand-new categories with their grouped subcategories/ledgers
                var createdCategoriesCount = 0
                newCategories.forEach { (key, value) ->
                    val (type, _) = key
                    val (catName, subs) = value
                    repository.saveCategory(
                        userId = currentUserId,
                        existingId = null,
                        name = catName,
                        type = type,
                        colorHex = palette[(colorIdx++) % palette.size],
                        subcategories = subs.toList(),
                        sortOrder = nextCategorySort++
                    ).getOrThrow()
                    createdCategoriesCount++
                }

                // 2. Save existing categories that received new subcategories/ledgers
                updatedExistingCategoryIds.forEach { catId ->
                    val updated = existingCategoryById[catId] ?: return@forEach
                    repository.saveCategory(
                        userId = currentUserId,
                        existingId = updated.id,
                        name = updated.name,
                        type = updated.categoryType(),
                        colorHex = updated.colorHex,
                        subcategories = updated.subcategories,
                        sortOrder = updated.sortOrder
                    ).getOrThrow()
                }

                // 3. Auto-enable subcategory display if any ledgers were uploaded
                if (addedLedgersCount > 0 && !bundle.settings.subcategoryEnabled) {
                    val s = bundle.settings
                    repository.updateSettings(
                        userId = currentUserId,
                        mainCurrencyCode = s.mainCurrencyCode,
                        mainCurrencySymbol = s.mainCurrencySymbol,
                        subcategoryEnabled = true,
                        startScreen = s.startScreen,
                        monthlyStartDate = s.monthlyStartDate,
                        weeklyStartDay = s.weeklyStartDay
                    )
                }

                val summary = buildList {
                    if (createdCategoriesCount > 0) {
                        add("$createdCategoriesCount ${if (createdCategoriesCount == 1) "category" else "categories"}")
                    }
                    if (addedLedgersCount > 0) {
                        add("$addedLedgersCount ${if (addedLedgersCount == 1) "ledger" else "ledgers"}")
                    }
                }.joinToString(" & ").ifEmpty { "0 items" }

                _toastMessage.tryEmit("Uploaded $summary")
                onComplete(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Income/Expense upload failed", e)
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to upload income/expense items")
                onComplete(false)
            }
        }
    }

    // --- Mutations ---

    fun saveTransaction(
        existingId: String?,
        tx: LedgerTransaction,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = ledger.saveTransaction(existingId, tx)
            result.onSuccess {
                onComplete(true)
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Could not save transaction")
                onComplete(false)
            }
        }
    }

    fun copyTransaction(
        tx: LedgerTransaction,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = ledger.copyTransaction(tx)
            result.onSuccess {
                _toastMessage.tryEmit("Entry copied to ${LedgerFormatters.formatShortDate(tx.epochDay)}")
                onComplete(true)
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Could not copy transaction")
                onComplete(false)
            }
        }
    }

    fun deleteTransaction(txId: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val removed = (uiState.value as? UiState.Success)?.data?.transactions?.firstOrNull { it.id == txId }
            val result = ledger.deleteTransaction(txId)
            result.onSuccess {
                if (removed != null) _deletedEntry.tryEmit(removed) else _toastMessage.tryEmit("Entry deleted")
                onComplete(true)
            }.onFailure { err ->
                _toastMessage.tryEmit(err.localizedMessage ?: "Could not delete transaction")
                onComplete(false)
            }
        }
    }

    /** Puts a deleted entry back exactly as it was: same id, date, time and details. */
    fun restoreTransaction(tx: LedgerTransaction) {
        viewModelScope.launch {
            repository.saveTransaction(currentUserId, tx.id, tx)
                .onSuccess { _toastMessage.tryEmit("Entry restored") }
                .onFailure { err -> _toastMessage.tryEmit(err.localizedMessage ?: "Could not restore the entry") }
        }
    }

    fun saveMainGroup(
        existingId: String?,
        name: String,
        nature: AccountNature? = null,
        sortOrder: Long
    ) {
        viewModelScope.launch {
            ledger.saveMainGroup(existingId, name, nature, sortOrder)
                .onSuccess {
                    _toastMessage.tryEmit(if (existingId == null) "Main group created" else "Main group updated")
                }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to save main group") }
        }
    }

    // ---------------- Classification Configuration ----------------

    /** Deletes a main group that has no sub-groups. */
    fun deleteUnusedMainGroup(bundle: LedgerDataBundle, mainGroupId: String) {
        ledger.mainGroupDeleteBlocker(bundle, mainGroupId)?.let {
            _toastMessage.tryEmit(it)
            return
        }
        viewModelScope.launch {
            ledger.deleteMainGroup(bundle, mainGroupId)
                .onSuccess { _toastMessage.tryEmit("Main group deleted") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to delete main group") }
        }
    }

    /** Deletes an Accounts sub-group that has no ledgers. */
    fun deleteUnusedAccountSubGroup(bundle: LedgerDataBundle, groupId: String) {
        ledger.accountSubGroupDeleteBlocker(bundle, groupId)?.let {
            _toastMessage.tryEmit(it)
            return
        }
        viewModelScope.launch {
            ledger.deleteAccountSubGroup(bundle, groupId)
                .onSuccess { _toastMessage.tryEmit("Sub-group deleted") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to delete sub-group") }
        }
    }

    /** Deletes an account ledger that no entry uses. */
    fun deleteUnusedAccountLedger(bundle: LedgerDataBundle, accountId: String) {
        ledger.accountLedgerDeleteBlocker(bundle, accountId)?.let {
            _toastMessage.tryEmit(it)
            return
        }
        viewModelScope.launch {
            ledger.deleteAccountLedger(bundle, accountId)
                .onSuccess { _toastMessage.tryEmit("Ledger deleted") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to delete ledger") }
        }
    }

    /** Renames an Accounts sub-group and/or moves it to another main group; its ledgers go with it. */
    fun updateAccountSubGroup(bundle: LedgerDataBundle, groupId: String, newName: String, newMainGroupId: String) {
        val grp = bundle.accountGroups.firstOrNull { it.id == groupId } ?: return
        val main = bundle.effectiveMainGroups.firstOrNull { it.id == newMainGroupId } ?: return
        val cleanName = newName.trim().take(60)
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            try {
                val nature = main.accountNature()
                repository.saveAccountGroup(currentUserId, grp.id, cleanName, nature, grp.sortOrder, main.id).getOrThrow()
                bundle.accounts.filter { it.groupId == grp.id && it.nature() != nature }.forEach { acc ->
                    repository.saveAccount(
                        currentUserId, acc.id, acc.groupId, acc.name, acc.initialBalance,
                        nature, acc.note, acc.sortOrder, acc.includeInNetWorth
                    ).getOrThrow()
                }
                _toastMessage.tryEmit("Sub-group updated")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to update sub-group")
            }
        }
    }

    /**
     * Renames an Income & Expenses sub-group and/or moves it between Income and Expenses.
     * applyToExisting = true changes it in place (its entries follow, switching type if needed);
     * false keeps the old sub-group with its entries and creates the new one for future entries.
     */
    fun updateIncomeExpenseSubGroup(
        bundle: LedgerDataBundle,
        categoryId: String,
        newName: String,
        newType: CategoryType,
        applyToExisting: Boolean
    ) {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return
        val cleanName = newName.trim().take(60)
        if (cleanName.isEmpty()) return
        if (bundle.categories.any { it.id != cat.id && it.categoryType() == newType && it.name.trim().equals(cleanName, ignoreCase = true) }) {
            _toastMessage.tryEmit("\"$cleanName\" already exists in ${if (newType == CategoryType.INCOME) "Income" else "Expenses"}")
            return
        }
        viewModelScope.launch {
            try {
                if (applyToExisting) {
                    repository.saveCategory(
                        currentUserId, cat.id, cleanName, newType, cat.colorHex, cat.subcategories, cat.sortOrder
                    ).getOrThrow()
                    if (newType != cat.categoryType()) {
                        val flipped = if (newType == CategoryType.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
                        bundle.transactions.filter { it.categoryId == cat.id }.forEach { tx ->
                            repository.saveTransaction(currentUserId, tx.id, tx.copy(type = flipped.name)).getOrThrow()
                        }
                    }
                } else {
                    repository.saveCategory(
                        currentUserId, null, cleanName, newType, cat.colorHex, cat.subcategories,
                        (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                    ).getOrThrow()
                }
                _toastMessage.tryEmit("Sub-group updated")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _toastMessage.tryEmit(e.localizedMessage ?: "Failed to update sub-group")
            }
        }
    }

    /** Deletes an Income & Expenses sub-group with no ledgers and no entries. */
    fun deleteUnusedIncomeExpenseSubGroup(bundle: LedgerDataBundle, categoryId: String) {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return
        if (cat.subcategories.isNotEmpty() || bundle.transactions.any { it.categoryId == categoryId }) {
            _toastMessage.tryEmit("Only empty, unused sub-groups can be deleted")
            return
        }
        deleteCategory(categoryId)
    }

    /** Removes an Income & Expenses ledger that no entry uses. */
    fun deleteUnusedIncomeExpenseLedger(bundle: LedgerDataBundle, categoryId: String, ledgerName: String) {
        val cat = bundle.categories.firstOrNull { it.id == categoryId } ?: return
        if (bundle.transactions.any {
                it.categoryId == categoryId && it.subcategory?.trim()?.equals(ledgerName.trim(), ignoreCase = true) == true
            }
        ) {
            _toastMessage.tryEmit("This ledger has entries, so it can't be deleted")
            return
        }
        removeCategoryLedger(cat, ledgerName)
    }

    fun setMainGroupArchived(mainGroupId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setMainGroupArchived(currentUserId, mainGroupId, archived)
                .onSuccess { _toastMessage.tryEmit(if (archived) "Main group archived" else "Main group restored") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to update main group") }
        }
    }

    fun saveAccountGroup(
        existingId: String?,
        name: String,
        groupType: AccountNature,
        sortOrder: Long,
        mainGroupId: String = ""
    ) {
        viewModelScope.launch {
            repository.saveAccountGroup(currentUserId, existingId, name, groupType, sortOrder, mainGroupId)
                .onSuccess {
                    _toastMessage.tryEmit(if (existingId == null) "Sub group created" else "Sub group updated")
                }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to save sub group") }
        }
    }

    fun setAccountGroupArchived(groupId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setAccountGroupArchived(currentUserId, groupId, archived)
                .onSuccess { _toastMessage.tryEmit(if (archived) "Sub group archived" else "Sub group restored") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to update sub group") }
        }
    }

    fun saveAccount(
        existingId: String?,
        groupId: String,
        name: String,
        initialBalance: Double,
        accountType: AccountNature,
        note: String?,
        sortOrder: Long,
        includeInNetWorth: Boolean = true
    ) {
        viewModelScope.launch {
            repository.saveAccount(
                userId = currentUserId,
                existingId = existingId,
                groupId = groupId,
                name = name,
                initialBalance = initialBalance,
                accountType = accountType,
                note = note,
                sortOrder = sortOrder,
                includeInNetWorth = includeInNetWorth
            )
                .onSuccess { _toastMessage.tryEmit("Account saved") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to save account") }
        }
    }

    fun setAccountArchived(accountId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setAccountArchived(currentUserId, accountId, archived)
                .onSuccess { _toastMessage.tryEmit(if (archived) "Account moved to deleted" else "Account restored") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to update account") }
        }
    }

    fun deleteAccountPermanently(accountId: String) {
        viewModelScope.launch {
            repository.deleteAccount(currentUserId, accountId)
                .onSuccess { _toastMessage.tryEmit("Account permanently deleted") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to delete account") }
        }
    }

    fun saveCategory(
        existingId: String?,
        name: String,
        type: CategoryType,
        colorHex: String,
        subcategories: List<String>,
        sortOrder: Long,
        mainGroup: String? = null
    ) {
        viewModelScope.launch {
            repository.saveCategory(currentUserId, existingId, name, type, colorHex, subcategories, sortOrder, mainGroup)
                .onSuccess { _toastMessage.tryEmit("Category saved") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to save category") }
        }
    }

    fun addCategoryLedger(
        bundle: LedgerDataBundle,
        categoryId: String,
        ledgerName: String,
        onComplete: (categoryId: String, ledgerName: String) -> Unit = { _, _ -> }
    ) {
        val cleanName = ledgerName.trim().take(60)
        if (cleanName.isEmpty()) {
            _toastMessage.tryEmit("Ledger name cannot be empty")
            return
        }
        if (categoryId.startsWith(com.example.ui.screens.NEW_SUBGROUP_PREFIX)) {
            // No sub-group yet: the ledger is its own sub-group (same name).
            val type = CategoryType.safeValueOf(categoryId.removePrefix(com.example.ui.screens.NEW_SUBGROUP_PREFIX))
            val existing = bundle.categories.firstOrNull { it.categoryType() == type && it.name.trim().equals(cleanName, ignoreCase = true) }
            if (existing != null) {
                addCategoryLedger(bundle, existing.id, cleanName, onComplete)
                return
            }
            val newId = "cat_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            viewModelScope.launch {
                repository.saveCategory(
                    currentUserId, newId, cleanName, type,
                    com.example.ui.theme.ChartColorHexes[bundle.categories.size % com.example.ui.theme.ChartColorHexes.size],
                    listOf(cleanName), (bundle.categories.maxOfOrNull { it.sortOrder } ?: 0L) + 1L
                ).onSuccess {
                    _toastMessage.tryEmit("Ledger \"$cleanName\" created")
                    onComplete(newId, cleanName)
                }.onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to create ledger") }
            }
            return
        }
        val category = bundle.categories.firstOrNull { it.id == categoryId }
        if (category == null) {
            _toastMessage.tryEmit("Please select a category")
            return
        }
        if (category.subcategories.any { it.equals(cleanName, ignoreCase = true) }) {
            _toastMessage.tryEmit("\"$cleanName\" already exists under ${category.name}")
            onComplete(category.id, category.subcategories.first { it.equals(cleanName, ignoreCase = true) })
            return
        }
        viewModelScope.launch {
            val updatedSubs = category.subcategories + cleanName
            repository.saveCategory(
                userId = currentUserId,
                existingId = category.id,
                name = category.name,
                type = category.categoryType(),
                colorHex = category.colorHex,
                subcategories = updatedSubs,
                sortOrder = category.sortOrder
            ).onSuccess {
                if (!bundle.settings.subcategoryEnabled) {
                    val s = bundle.settings
                    repository.updateSettings(
                        userId = currentUserId,
                        mainCurrencyCode = s.mainCurrencyCode,
                        mainCurrencySymbol = s.mainCurrencySymbol,
                        subcategoryEnabled = true,
                        startScreen = s.startScreen,
                        monthlyStartDate = s.monthlyStartDate,
                        weeklyStartDay = s.weeklyStartDay
                    )
                }
                val kindLabel = if (category.categoryType() == CategoryType.INCOME) "Income" else "Expense"
                _toastMessage.tryEmit("$kindLabel ledger \"$cleanName\" created under ${category.name}")
                onComplete(category.id, cleanName)
            }.onFailure {
                _toastMessage.tryEmit(it.localizedMessage ?: "Failed to create ledger")
            }
        }
    }

    fun removeCategoryLedger(category: Category, ledgerName: String) {
        viewModelScope.launch {
            val updatedSubs = category.subcategories.filterNot { it.equals(ledgerName, ignoreCase = true) }
            repository.saveCategory(
                userId = currentUserId,
                existingId = category.id,
                name = category.name,
                type = category.categoryType(),
                colorHex = category.colorHex,
                subcategories = updatedSubs,
                sortOrder = category.sortOrder
            ).onSuccess {
                _toastMessage.tryEmit("Removed \"$ledgerName\" from ${category.name}")
            }.onFailure {
                _toastMessage.tryEmit(it.localizedMessage ?: "Failed to remove ledger")
            }
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCategory(currentUserId, categoryId)
                .onSuccess { _toastMessage.tryEmit("Category deleted") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to delete category") }
        }
    }

    fun renameTagging(oldTag: String, newTag: String) {
        val cleanOld = oldTag.trim()
        val cleanNew = newTag.trim().take(60)
        if (cleanOld.isEmpty() || cleanNew.isEmpty()) {
            _toastMessage.tryEmit("Tagging name cannot be empty")
            return
        }
        if (cleanOld == cleanNew) return
        viewModelScope.launch {
            repository.renameTagging(currentUserId, cleanOld, cleanNew)
                .onSuccess { count ->
                    _toastMessage.tryEmit("Renamed \"$cleanOld\" to \"$cleanNew\" ($count updated)")
                }
                .onFailure {
                    _toastMessage.tryEmit(it.localizedMessage ?: "Failed to rename tagging")
                }
        }
    }

    fun saveBudget(categoryId: String, monthlyLimit: Double, subcategory: String? = null) {
        viewModelScope.launch {
            repository.saveBudget(currentUserId, categoryId, monthlyLimit, subcategory)
                .onSuccess { _toastMessage.tryEmit("Budget updated") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to save budget") }
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            repository.deleteBudget(currentUserId, budgetId)
                .onSuccess { _toastMessage.tryEmit("Budget removed") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to remove budget") }
        }
    }

    fun saveNote(existingId: String?, title: String, content: String, pinned: Boolean) {
        viewModelScope.launch {
            repository.saveNote(currentUserId, existingId, title, content, pinned)
                .onSuccess { _toastMessage.tryEmit("Note saved") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to save note") }
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            repository.deleteNote(currentUserId, noteId)
                .onSuccess { _toastMessage.tryEmit("Note deleted") }
                .onFailure { _toastMessage.tryEmit(it.localizedMessage ?: "Failed to delete note") }
        }
    }

    fun updateSettings(updated: UserSettings) {
        viewModelScope.launch {
            repository.updateSettings(
                userId = currentUserId,
                mainCurrencyCode = updated.mainCurrencyCode,
                mainCurrencySymbol = updated.mainCurrencySymbol,
                subcategoryEnabled = updated.subcategoryEnabled,
                startScreen = updated.startScreen,
                monthlyStartDate = updated.monthlyStartDate,
                weeklyStartDay = updated.weeklyStartDay
            ).onSuccess {
                _toastMessage.tryEmit("Settings saved")
            }.onFailure {
                _toastMessage.tryEmit(it.localizedMessage ?: "Failed to update settings")
            }
        }
    }

    private companion object {
        const val TAG = "LedgerViewModel"
    }
}


/** Saves and restores the parts of [FilterState] that describe the user's chosen view. */
internal object FilterStatePersistence {
    private const val KEY = "filter_state_v1"

    fun encode(f: FilterState): String = org.json.JSONObject().apply {
        put("favoritesOnly", f.favoritesOnly)
        put("types", org.json.JSONArray(f.selectedTransactionTypes.map { it.name }))
        put("tag", f.selectedTagFilter ?: "")
        put("rangeActive", f.txDateRangeActive)
        put("rangePreset", f.txDateRangePresetKey)
        put("rangeStart", f.txDateRangeStartEpochDay ?: Long.MIN_VALUE)
        put("rangeEnd", f.txDateRangeEndEpochDay ?: Long.MIN_VALUE)
        put("groupOrder", org.json.JSONArray(f.txGroupOrder.map { it.name }))
        put("statsPeriod", f.statsPeriodType.name)
        put("statsExpense", f.statsIsExpenseTab)
        put("customStart", f.customStartEpochDay)
        put("customEnd", f.customEndEpochDay)
    }.toString()

    fun save(encoded: String) = com.example.util.LedgerViewPrefs.writeString(KEY, encoded)

    fun restore(base: FilterState): FilterState {
        val raw = com.example.util.LedgerViewPrefs.readString(KEY) ?: return base
        return runCatching {
            val o = org.json.JSONObject(raw)
            fun names(key: String): List<String> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).map { arr.optString(it) }
            }
            val types = names("types").mapNotNull { n -> TransactionType.entries.firstOrNull { it.name == n } }.toSet()
            val order = names("groupOrder").mapNotNull { n -> TxGroupLevel.entries.firstOrNull { it.name == n } }
            val presetKey = o.optString("rangePreset", "CUSTOM")
            var start: Long? = o.optLong("rangeStart", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
            var end: Long? = o.optLong("rangeEnd", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
            // Relative presets (This Month, Last 30 Days...) are re-resolved against today.
            val preset = com.example.ui.screens.TagReportDatePreset.entries.firstOrNull { it.name == presetKey }
            if (preset != null && preset != com.example.ui.screens.TagReportDatePreset.CUSTOM) {
                val today = LedgerFormatters.todayEpochDay()
                val bounds = com.example.ui.screens.resolveDatePresetBounds(preset, start ?: today, end ?: today)
                start = bounds.first
                end = bounds.second
            }
            val rangeActive = o.optBoolean("rangeActive", false)
            val anchor = if (rangeActive) (end ?: start) else null
            base.copy(
                favoritesOnly = o.optBoolean("favoritesOnly", false),
                selectedTransactionTypes = types,
                selectedTagFilter = o.optString("tag", "").takeIf { it.isNotBlank() },
                txDateRangeActive = rangeActive,
                txDateRangePresetKey = presetKey,
                txDateRangeStartEpochDay = start,
                txDateRangeEndEpochDay = end,
                txGroupOrder = if (order.size == TxGroupLevel.entries.size) order else base.txGroupOrder,
                statsPeriodType = StatsPeriodType.entries.firstOrNull { it.name == o.optString("statsPeriod") }
                    ?: base.statsPeriodType,
                statsIsExpenseTab = o.optBoolean("statsExpense", base.statsIsExpenseTab),
                customStartEpochDay = o.optLong("customStart", base.customStartEpochDay),
                customEndEpochDay = o.optLong("customEnd", base.customEndEpochDay),
                selectedYear = anchor?.let { LedgerFormatters.epochDayYear(it) } ?: base.selectedYear,
                selectedMonth = anchor?.let { LedgerFormatters.epochDayMonth(it) } ?: base.selectedMonth
            )
        }.getOrDefault(base)
    }
}
