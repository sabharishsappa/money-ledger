package com.example.backup

import android.content.Context
import android.content.SharedPreferences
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

/** What happened to one automatic job so far. */
data class AutoJobStatus(
    val lastSuccessMillis: Long = 0L,
    /** When the job was switched on or its frequency changed. */
    val enabledAtMillis: Long = 0L,
    val lastAttemptMillis: Long = 0L,
    val lastMessage: String? = null,
    /** The last run failed, or saved the file somewhere other than the chosen place. */
    val needsAttention: Boolean = false
)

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
    val backupStatus: AutoJobStatus = AutoJobStatus(),
    val excelStatus: AutoJobStatus = AutoJobStatus()
) {
    fun frequencyOf(kind: AutoJobKind): AutoFrequency =
        if (kind == AutoJobKind.BACKUP) backupFrequency else excelFrequency

    fun statusOf(kind: AutoJobKind): AutoJobStatus =
        if (kind == AutoJobKind.BACKUP) backupStatus else excelStatus

    fun withStatus(kind: AutoJobKind, status: AutoJobStatus): AutoBackupSettings =
        if (kind == AutoJobKind.BACKUP) copy(backupStatus = status) else copy(excelStatus = status)

    /** Changes how often [kind] runs. The first run is then at the next chosen hour. */
    fun withFrequency(kind: AutoJobKind, frequency: AutoFrequency, now: Long): AutoBackupSettings {
        if (frequency == frequencyOf(kind)) return this
        val changed = if (kind == AutoJobKind.BACKUP) copy(backupFrequency = frequency) else copy(excelFrequency = frequency)
        return changed.withStatus(kind, statusOf(kind).copy(enabledAtMillis = now))
    }
}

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
            backupStatus = readStatus(p, AutoJobKind.BACKUP),
            excelStatus = readStatus(p, AutoJobKind.EXCEL)
        )
    }

    private fun readStatus(p: SharedPreferences, kind: AutoJobKind): AutoJobStatus {
        val k = kind.name.lowercase()
        return AutoJobStatus(
            lastSuccessMillis = p.getLong("${k}_last_success", 0L),
            enabledAtMillis = p.getLong("${k}_enabled_at", 0L),
            lastAttemptMillis = p.getLong("${k}_last_attempt", 0L),
            lastMessage = p.getString("${k}_last_message", null),
            needsAttention = p.getBoolean("${k}_needs_attention", false)
        )
    }

    // The settings screen and the two background jobs can all write, so updates take turns.
    @Synchronized
    fun update(context: Context, transform: (AutoBackupSettings) -> AutoBackupSettings): AutoBackupSettings {
        val next = transform(load(context))
        _state.value = next
        val editor = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("backup_frequency", next.backupFrequency.name)
            .putString("excel_frequency", next.excelFrequency.name)
            .putInt("hour", next.hourOfDay)
            .putString("folder_uri", next.folderUri)
            .putString("folder_label", next.folderLabel)
            .putInt("keep_count", next.keepCount)
            .putBoolean("drive_prompt", next.driveUploadPrompt)
        AutoJobKind.entries.forEach { kind ->
            val k = kind.name.lowercase()
            val status = next.statusOf(kind)
            editor.putLong("${k}_last_success", status.lastSuccessMillis)
                .putLong("${k}_enabled_at", status.enabledAtMillis)
                .putLong("${k}_last_attempt", status.lastAttemptMillis)
                .putString("${k}_last_message", status.lastMessage)
                .putBoolean("${k}_needs_attention", status.needsAttention)
        }
        editor.apply()
        return next
    }

    fun recordSuccess(context: Context, kind: AutoJobKind, message: String, needsAttention: Boolean, now: Long) =
        update(context) {
            it.withStatus(
                kind,
                it.statusOf(kind).copy(
                    lastSuccessMillis = now, lastAttemptMillis = now, lastMessage = message, needsAttention = needsAttention
                )
            )
        }

    /** Leaves the last success alone, so the job stays due and is tried again. */
    fun recordFailure(context: Context, kind: AutoJobKind, message: String, now: Long) =
        update(context) {
            it.withStatus(kind, it.statusOf(kind).copy(lastAttemptMillis = now, lastMessage = message, needsAttention = true))
        }
}
