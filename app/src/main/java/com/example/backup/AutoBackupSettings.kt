package com.example.backup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How often an automatic job runs. */
enum class AutoFrequency(val label: String, val intervalDays: Long) {
    OFF("Off", 0),
    DAILY("Daily", 1),
    WEEKLY("Weekly", 7),
    MONTHLY("Monthly", 30)
}

data class AutoBackupSettings(
    /** Full restorable backup (.json). */
    val backupFrequency: AutoFrequency = AutoFrequency.OFF,
    /** Mass Excel export (.xlsx: Entries Data, Accounts Master, Income & Expenses Master). */
    val excelFrequency: AutoFrequency = AutoFrequency.OFF,
    /** Hour of day (0-23) the jobs aim to run at. */
    val hourOfDay: Int = 21,
    /** Folder picked by the user (device storage, SD card, or a cloud folder such as Drive). */
    val folderUri: String? = null,
    val folderLabel: String? = null,
    /** How many automatic files of each kind to keep; older ones are removed. */
    val keepCount: Int = 10,
    /** After each automatic run, show a notification with a one-tap "Upload to Drive". */
    val driveUploadPrompt: Boolean = false,
    val lastRunMillis: Long = 0L,
    val lastRunMessage: String? = null
)

/** Stores the automatic backup / export choices. Survives restarts. */
object AutoBackupPrefs {
    private const val PREFS = "money_ledger_auto_backup"
    private val _state = MutableStateFlow(AutoBackupSettings())
    val state: StateFlow<AutoBackupSettings> = _state.asStateFlow()
    @Volatile private var loaded = false

    fun load(context: Context): AutoBackupSettings {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    _state.value = read(context)
                    loaded = true
                }
            }
        }
        return _state.value
    }

    /** Always re-reads from disk (the worker runs in the background, possibly in a fresh process). */
    fun read(context: Context): AutoBackupSettings {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun freq(key: String) = AutoFrequency.entries.firstOrNull { it.name == p.getString(key, null) } ?: AutoFrequency.OFF
        return AutoBackupSettings(
            backupFrequency = freq("backup_frequency"),
            excelFrequency = freq("excel_frequency"),
            hourOfDay = p.getInt("hour", 21).coerceIn(0, 23),
            folderUri = p.getString("folder_uri", null),
            folderLabel = p.getString("folder_label", null),
            keepCount = p.getInt("keep_count", 10).coerceIn(1, 60),
            driveUploadPrompt = p.getBoolean("drive_prompt", false),
            lastRunMillis = p.getLong("last_run", 0L),
            lastRunMessage = p.getString("last_message", null)
        )
    }

    fun update(context: Context, transform: (AutoBackupSettings) -> AutoBackupSettings): AutoBackupSettings {
        val next = transform(load(context))
        _state.value = next
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("backup_frequency", next.backupFrequency.name)
            .putString("excel_frequency", next.excelFrequency.name)
            .putInt("hour", next.hourOfDay)
            .putString("folder_uri", next.folderUri)
            .putString("folder_label", next.folderLabel)
            .putInt("keep_count", next.keepCount)
            .putBoolean("drive_prompt", next.driveUploadPrompt)
            .putLong("last_run", next.lastRunMillis)
            .putString("last_message", next.lastRunMessage)
            .apply()
        return next
    }

    fun recordRun(context: Context, message: String) {
        update(context) { it.copy(lastRunMillis = System.currentTimeMillis(), lastRunMessage = message) }
    }
}
