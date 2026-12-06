package com.example.util

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.example.data.MainTransactionField
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How dense each transaction row is drawn on the main Transactions tab. */
enum class TxRowDensity(val label: String, val subtitle: String) {
    COMFORTABLE("Comfortable", "Roomy rows, easy to scan"),
    COMPACT("Compact", "Fit more entries on screen")
}

/** Fields that can be shown on each row of an account statement (Accounts → a ledger). */
enum class StatementField(val label: String, val description: String) {
    TYPE("Type", "Income, Expense or Transfer"),
    DETAILS("Category / route", "Category, or where a transfer went"),
    NOTE_2("Note 2", "Secondary note"),
    TAG("Tag", "Tag on this account's side"),
    AMOUNT("Value", "Amount of each entry"),
    BALANCE("Running balance", "Cumulative balance after each entry");

    companion object {
        val DEFAULT: Set<StatementField> = entries.toSet()
    }
}

@Immutable
data class LedgerViewPreferences(
    /** Accounts tab: show the per-tag split columns (Tag-wise view). */
    val accountsTagWiseView: Boolean = true,
    /** Transactions tab: which fields each row shows. */
    val mainTxFields: Set<MainTransactionField> = MainTransactionField.DEFAULT,
    /** Transactions tab: row density. */
    val txRowDensity: TxRowDensity = TxRowDensity.COMFORTABLE,
    /** Account statement: which fields each row shows. */
    val statementFields: Set<StatementField> = StatementField.DEFAULT
)

/**
 * Persists the user's view choices (Tag-wise view on Accounts, visible fields on Transactions)
 * so they survive app restarts. Safe to read before [init]: it then returns the defaults.
 */
object LedgerViewPrefs {
    private const val PREFS_NAME = "money_ledger_view_prefs"
    private const val KEY_TAG_WISE = "accounts_tag_wise_view"
    private const val KEY_TX_FIELDS = "main_tx_fields"
    private const val KEY_TX_DENSITY = "tx_row_density"
    private const val KEY_STATEMENT_FIELDS = "statement_fields"

    private val _state = MutableStateFlow(LedgerViewPreferences())
    val state: StateFlow<LedgerViewPreferences> = _state.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storedFields = p.getStringSet(KEY_TX_FIELDS, null)
                ?.mapNotNull { name -> MainTransactionField.entries.firstOrNull { it.name == name } }
                ?.toSet()
                ?.takeIf { it.isNotEmpty() }
            val density = runCatching {
                TxRowDensity.valueOf(p.getString(KEY_TX_DENSITY, null) ?: TxRowDensity.COMFORTABLE.name)
            }.getOrDefault(TxRowDensity.COMFORTABLE)
            val statementFields = p.getStringSet(KEY_STATEMENT_FIELDS, null)
                ?.mapNotNull { name -> StatementField.entries.firstOrNull { it.name == name } }
                ?.toSet()
                ?.takeIf { it.isNotEmpty() }
            _state.value = LedgerViewPreferences(
                accountsTagWiseView = p.getBoolean(KEY_TAG_WISE, true),
                mainTxFields = storedFields ?: MainTransactionField.DEFAULT,
                txRowDensity = density,
                statementFields = statementFields ?: StatementField.DEFAULT
            )
            prefs = p
        }
    }

    fun setAccountsTagWiseView(enabled: Boolean) {
        if (_state.value.accountsTagWiseView == enabled) return
        _state.value = _state.value.copy(accountsTagWiseView = enabled)
        prefs?.edit()?.putBoolean(KEY_TAG_WISE, enabled)?.apply()
    }

    fun setMainTxFields(fields: Set<MainTransactionField>) {
        val safe = fields.ifEmpty { MainTransactionField.DEFAULT }
        if (_state.value.mainTxFields == safe) return
        _state.value = _state.value.copy(mainTxFields = safe)
        prefs?.edit()?.putStringSet(KEY_TX_FIELDS, safe.map { it.name }.toSet())?.apply()
    }

    fun setTxRowDensity(density: TxRowDensity) {
        if (_state.value.txRowDensity == density) return
        _state.value = _state.value.copy(txRowDensity = density)
        prefs?.edit()?.putString(KEY_TX_DENSITY, density.name)?.apply()
    }

    fun setStatementFields(fields: Set<StatementField>) {
        val safe = fields.ifEmpty { StatementField.DEFAULT }
        if (_state.value.statementFields == safe) return
        _state.value = _state.value.copy(statementFields = safe)
        prefs?.edit()?.putStringSet(KEY_STATEMENT_FIELDS, safe.map { it.name }.toSet())?.apply()
    }

    // ----- Generic persisted view state (filters, sort orders, chosen presets, expanded groups) -----
    // Every screen-level choice is stored here so it stays exactly as the user left it, across
    // screens and app restarts, until they change it themselves.

    fun readString(key: String): String? = prefs?.getString("vs_$key", null)

    fun writeString(key: String, value: String?) {
        val p = prefs ?: return
        if (value == null) p.edit().remove("vs_$key").apply() else p.edit().putString("vs_$key", value).apply()
    }
}
