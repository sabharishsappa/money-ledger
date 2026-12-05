package com.example.util

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.data.Account
import com.example.data.AccountGroup
import com.example.data.AccountNature
import com.example.data.Budget
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.FinanceNote
import com.example.data.LedgerTransaction
import com.example.data.MainAccountGroup
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.data.UserSettings
import com.example.viewmodel.LedgerDataBundle
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class LedgerBackupSnapshot(
    val schemaVersion: Int,
    val createdAtMillis: Long,
    val settings: UserSettings,
    val mainGroups: List<MainAccountGroup>,
    val accountGroups: List<AccountGroup>,
    val accounts: List<Account>,
    val categories: List<Category>,
    val transactions: List<LedgerTransaction>,
    val budgets: List<Budget>,
    val notes: List<FinanceNote>
)

@Immutable
data class LedgerBackupPreview(
    val sourceLabel: String,
    val snapshot: LedgerBackupSnapshot
)

@Immutable
data class LocalBackupSnapshotInfo(
    val fileName: String,
    val filePath: String,
    val createdAtMillis: Long,
    val sizeBytes: Long,
    val accountCount: Int,
    val transactionCount: Int,
    val categoryCount: Int,
    val budgetCount: Int,
    val noteCount: Int
)

object LedgerBackupManager {
    const val BACKUP_MIME_TYPE = "application/json"
    private const val APP_ID_TAG = "MoneyLedger"
    private const val CURRENT_SCHEMA_VERSION = 1
    private const val PREFS_NAME = "money_ledger_backup_prefs"
    private const val KEY_LAST_BACKUP_MILLIS = "last_backup_millis"
    private const val KEY_LAST_BACKUP_LABEL = "last_backup_label"
    private const val LOCAL_BACKUP_DIR = "backups"

    fun defaultFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "MoneyLedger_Backup_${fmt.format(Date(nowMillis))}.json"
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return "Never"
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    fun formatFileSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    }

    fun getLastBackupInfo(context: Context): Pair<Long, String?> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val millis = prefs.getLong(KEY_LAST_BACKUP_MILLIS, 0L)
        val label = prefs.getString(KEY_LAST_BACKUP_LABEL, null)
        return millis to label
    }

    fun recordBackupCompleted(context: Context, label: String, nowMillis: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_BACKUP_MILLIS, nowMillis)
            .putString(KEY_LAST_BACKUP_LABEL, label)
            .apply()
    }

    fun buildBackupJson(bundle: LedgerDataBundle, nowMillis: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        root.put("app", APP_ID_TAG)
        root.put("schemaVersion", CURRENT_SCHEMA_VERSION)
        root.put("createdAtMillis", nowMillis)

        val settingsObj = JSONObject().apply {
            val s = bundle.settings
            put("mainCurrencyCode", s.mainCurrencyCode)
            put("mainCurrencySymbol", s.mainCurrencySymbol)
            put("subcategoryEnabled", s.subcategoryEnabled)
            put("startScreen", s.startScreen)
            put("monthlyStartDate", s.monthlyStartDate)
            put("weeklyStartDay", s.weeklyStartDay)
        }
        root.put("settings", settingsObj)

        val mainGroupsArr = JSONArray()
        bundle.mainGroups.forEach { mg ->
            mainGroupsArr.put(
                JSONObject().apply {
                    put("id", mg.id)
                    put("name", mg.name)
                    put("nature", mg.accountNature().name)
                    put("sortOrder", mg.sortOrder)
                    put("archived", mg.archived)
                }
            )
        }
        root.put("mainGroups", mainGroupsArr)

        val groupsArr = JSONArray()
        bundle.accountGroups.forEach { grp ->
            groupsArr.put(
                JSONObject().apply {
                    put("id", grp.id)
                    put("mainGroupId", grp.resolvedMainGroupId())
                    put("name", grp.name)
                    put("groupType", grp.nature().name)
                    put("sortOrder", grp.sortOrder)
                    put("archived", grp.archived)
                }
            )
        }
        root.put("accountGroups", groupsArr)

        val accountsArr = JSONArray()
        bundle.accounts.forEach { acc ->
            accountsArr.put(
                JSONObject().apply {
                    put("id", acc.id)
                    put("groupId", acc.groupId)
                    put("name", acc.name)
                    put("initialBalance", acc.initialBalance)
                    put("accountType", acc.nature().name)
                    if (!acc.note.isNullOrBlank()) put("note", acc.note)
                    put("sortOrder", acc.sortOrder)
                    put("archived", acc.archived)
                    put("includeInNetWorth", acc.includeInNetWorth)
                }
            )
        }
        root.put("accounts", accountsArr)

        val categoriesArr = JSONArray()
        bundle.categories.forEach { cat ->
            categoriesArr.put(
                JSONObject().apply {
                    put("id", cat.id)
                    put("name", cat.name)
                    put("type", cat.categoryType().name)
                    put("colorHex", cat.colorHex)
                    val subs = JSONArray()
                    cat.subcategories.forEach { subs.put(it) }
                    put("subcategories", subs)
                    put("sortOrder", cat.sortOrder)
                    put("mainGroup", cat.mainGroup)
                }
            )
        }
        root.put("categories", categoriesArr)

        val txArr = JSONArray()
        bundle.transactions.forEach { tx ->
            txArr.put(
                JSONObject().apply {
                    put("id", tx.id)
                    put("type", tx.txType().name)
                    put("amount", tx.amount)
                    put("feeAmount", tx.feeAmount)
                    put("epochDay", tx.epochDay)
                    put("timestampMillis", tx.timestampMillis)
                    put("accountId", tx.accountId)
                    if (!tx.toAccountId.isNullOrBlank()) put("toAccountId", tx.toAccountId)
                    if (!tx.categoryId.isNullOrBlank()) put("categoryId", tx.categoryId)
                    if (!tx.subcategory.isNullOrBlank()) put("subcategory", tx.subcategory)
                    put("note", tx.note)
                    put("note2", tx.note2)
                    if (!tx.tagging.isNullOrBlank()) put("tagging", tx.tagging)
                    if (!tx.toTagging.isNullOrBlank()) put("toTagging", tx.toTagging)
                    if (!tx.description.isNullOrBlank()) put("description", tx.description)
                    put("favorite", tx.favorite)
                    put("repeatFrequency", tx.normalizedRepeatFrequency())
                }
            )
        }
        root.put("transactions", txArr)

        val budgetsArr = JSONArray()
        bundle.budgets.forEach { b ->
            budgetsArr.put(
                JSONObject().apply {
                    put("id", b.id.ifBlank { Budget.buildDocId(b.categoryId, b.subcategory) })
                    put("categoryId", b.categoryId)
                    val sub = b.normalizedSubcategory()
                    if (sub != null) put("subcategory", sub)
                    put("monthlyLimit", b.monthlyLimit)
                }
            )
        }
        root.put("budgets", budgetsArr)

        val notesArr = JSONArray()
        bundle.notes.forEach { n ->
            notesArr.put(
                JSONObject().apply {
                    put("id", n.id)
                    put("title", n.title)
                    put("content", n.content)
                    put("pinned", n.pinned)
                    put("updatedAtMillis", n.updatedAt?.toDate()?.time ?: nowMillis)
                }
            )
        }
        root.put("notes", notesArr)

        return root.toString(2)
    }

    fun writeBackup(bundle: LedgerDataBundle, outputStream: OutputStream, nowMillis: Long = System.currentTimeMillis()) {
        val json = buildBackupJson(bundle, nowMillis)
        outputStream.write(json.toByteArray(Charsets.UTF_8))
        outputStream.flush()
    }

    fun parseBackupStream(inputStream: InputStream, sourceLabel: String): Result<LedgerBackupPreview> = runCatching {
        val bytes = inputStream.readBytes()
        require(bytes.isNotEmpty()) { "The selected backup file is empty." }
        val text = bytes.toString(Charsets.UTF_8).trimStart('\uFEFF').trim()
        parseBackupString(text, sourceLabel).getOrThrow()
    }

    fun parseBackupString(jsonText: String, sourceLabel: String): Result<LedgerBackupPreview> = runCatching {
        val root = JSONObject(jsonText)
        val appTag = root.optString("app", "")
        val hasExpectedArrays = root.has("accounts") && root.has("transactions") && root.has("categories")
        require(appTag == APP_ID_TAG || hasExpectedArrays) {
            "Not a valid Money Ledger backup file."
        }
        val schemaVersion = root.optInt("schemaVersion", 1)
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "Unsupported backup version ($schemaVersion). Please update the app."
        }
        val createdAtMillis = root.optLong("createdAtMillis", System.currentTimeMillis())

        val sObj = root.optJSONObject("settings")
        val settings = UserSettings(
            mainCurrencyCode = sObj?.optString("mainCurrencyCode", "INR")?.takeIf { it.isNotBlank() } ?: "INR",
            mainCurrencySymbol = sObj?.optString("mainCurrencySymbol", "₹")?.takeIf { it.isNotBlank() } ?: "₹",
            subcategoryEnabled = sObj?.optBoolean("subcategoryEnabled", true) ?: true,
            startScreen = sObj?.optString("startScreen", "DAILY")?.takeIf { it.isNotBlank() } ?: "DAILY",
            monthlyStartDate = (sObj?.optLong("monthlyStartDate", 1L) ?: 1L).coerceIn(1L, 28L),
            weeklyStartDay = sObj?.optString("weeklyStartDay", "MONDAY")?.takeIf { it.isNotBlank() } ?: "MONDAY",
            seeded = true
        )

        val mainGroups = mutableListOf<MainAccountGroup>()
        root.optJSONArray("mainGroups")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim().take(60)
                if (id.isEmpty() || name.isEmpty()) continue
                mainGroups.add(
                    MainAccountGroup(
                        id = id,
                        name = name,
                        nature = AccountNature.safeValueOf(obj.optString("nature")).name,
                        sortOrder = obj.optLong("sortOrder", i.toLong()).coerceIn(0L, 10000L),
                        archived = obj.optBoolean("archived", false)
                    )
                )
            }
        }

        val accountGroups = mutableListOf<AccountGroup>()
        root.optJSONArray("accountGroups")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim().take(60)
                if (id.isEmpty() || name.isEmpty()) continue
                val nature = AccountNature.safeValueOf(obj.optString("groupType"))
                val mainId = obj.optString("mainGroupId").trim().ifEmpty {
                    if (nature == AccountNature.LIABILITY) MainAccountGroup.DEFAULT_LIABILITIES_ID
                    else MainAccountGroup.DEFAULT_ASSETS_ID
                }
                accountGroups.add(
                    AccountGroup(
                        id = id,
                        mainGroupId = mainId,
                        name = name,
                        groupType = nature.name,
                        sortOrder = obj.optLong("sortOrder", i.toLong()).coerceIn(0L, 10000L),
                        archived = obj.optBoolean("archived", false)
                    )
                )
            }
        }

        val accounts = mutableListOf<Account>()
        root.optJSONArray("accounts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim().take(80)
                if (id.isEmpty() || name.isEmpty()) continue
                accounts.add(
                    Account(
                        id = id,
                        groupId = obj.optString("groupId").trim(),
                        name = name,
                        initialBalance = obj.optDouble("initialBalance", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        accountType = AccountNature.safeValueOf(obj.optString("accountType")).name,
                        note = obj.optNullableString("note")?.take(300),
                        sortOrder = obj.optLong("sortOrder", i.toLong()).coerceIn(0L, 10000L),
                        archived = obj.optBoolean("archived", false),
                        includeInNetWorth = obj.optBoolean("includeInNetWorth", true)
                    )
                )
            }
        }

        val categories = mutableListOf<Category>()
        root.optJSONArray("categories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim().take(60)
                if (id.isEmpty() || name.isEmpty()) continue
                val subs = mutableListOf<String>()
                obj.optJSONArray("subcategories")?.let { subArr ->
                    for (j in 0 until subArr.length()) {
                        val s = subArr.optString(j).trim().take(60)
                        if (s.isNotEmpty() && subs.none { it.equals(s, ignoreCase = true) }) {
                            subs.add(s)
                        }
                    }
                }
                val rawColor = obj.optString("colorHex", "#F06458")
                val safeColor = if (Regex("^#[0-9A-Fa-f]{6}$").matches(rawColor)) rawColor else "#F06458"
                categories.add(
                    Category(
                        id = id,
                        name = name,
                        type = CategoryType.safeValueOf(obj.optString("type")).name,
                        colorHex = safeColor,
                        subcategories = subs,
                        sortOrder = obj.optLong("sortOrder", i.toLong()).coerceIn(0L, 10000L),
                        mainGroup = obj.optString("mainGroup", "").trim().take(60)
                    )
                )
            }
        }

        val transactions = mutableListOf<LedgerTransaction>()
        root.optJSONArray("transactions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val accountId = obj.optString("accountId").trim()
                val amount = obj.optDouble("amount", 0.0).takeIf { it.isFinite() } ?: 0.0
                if (id.isEmpty() || accountId.isEmpty() || amount <= 0.0) continue
                val txType = TransactionType.safeValueOf(obj.optString("type"))
                val toAccountId = obj.optNullableString("toAccountId")
                if (txType == TransactionType.TRANSFER && toAccountId.isNullOrBlank()) continue
                transactions.add(
                    LedgerTransaction(
                        id = id,
                        type = txType.name,
                        amount = amount,
                        feeAmount = (obj.optDouble("feeAmount", 0.0).takeIf { it.isFinite() } ?: 0.0).coerceAtLeast(0.0),
                        epochDay = obj.optLong("epochDay", LedgerFormatters.todayEpochDay()),
                        timestampMillis = obj.optLong("timestampMillis", 0L).coerceAtLeast(0L),
                        accountId = accountId,
                        toAccountId = toAccountId,
                        categoryId = obj.optNullableString("categoryId"),
                        subcategory = obj.optNullableString("subcategory")?.take(60),
                        note = obj.optString("note", "").trim().take(140),
                        note2 = obj.optString("note2", "").trim().take(140),
                        tagging = obj.optNullableString("tagging")?.take(60),
                        toTagging = obj.optNullableString("toTagging")?.take(60),
                        description = obj.optNullableString("description")?.take(500),
                        favorite = obj.optBoolean("favorite", false),
                        repeatFrequency = RepeatFrequency.normalize(obj.optString("repeatFrequency"))
                    )
                )
            }
        }

        val budgets = mutableListOf<Budget>()
        root.optJSONArray("budgets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val categoryId = obj.optString("categoryId").trim()
                val limit = obj.optDouble("monthlyLimit", 0.0).takeIf { it.isFinite() } ?: 0.0
                if (categoryId.isEmpty() || limit <= 0.0) continue
                val sub = obj.optNullableString("subcategory")?.take(60)
                val id = obj.optString("id").trim().ifEmpty { Budget.buildDocId(categoryId, sub) }
                budgets.add(
                    Budget(
                        id = id,
                        categoryId = categoryId,
                        subcategory = sub,
                        monthlyLimit = limit
                    )
                )
            }
        }

        val notes = mutableListOf<FinanceNote>()
        root.optJSONArray("notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val title = obj.optString("title").trim().take(100)
                if (id.isEmpty() || title.isEmpty()) continue
                val updatedMillis = obj.optLong("updatedAtMillis", createdAtMillis).coerceAtLeast(0L)
                notes.add(
                    FinanceNote(
                        id = id,
                        title = title,
                        content = obj.optString("content", "").trim().take(2000),
                        pinned = obj.optBoolean("pinned", false),
                        updatedAt = Timestamp(Date(updatedMillis))
                    )
                )
            }
        }

        LedgerBackupPreview(
            sourceLabel = sourceLabel,
            snapshot = LedgerBackupSnapshot(
                schemaVersion = schemaVersion,
                createdAtMillis = createdAtMillis,
                settings = settings,
                mainGroups = mainGroups,
                accountGroups = accountGroups,
                accounts = accounts,
                categories = categories,
                transactions = transactions,
                budgets = budgets,
                notes = notes
            )
        )
    }

    // --- Local On-Device Backup Snapshots (app-private filesDir/backups) ---

    private fun localBackupDir(context: Context): File =
        File(context.filesDir, LOCAL_BACKUP_DIR).apply { mkdirs() }

    fun createLocalSnapshot(context: Context, bundle: LedgerDataBundle): Result<LocalBackupSnapshotInfo> = runCatching {
        val now = System.currentTimeMillis()
        val fileName = defaultFileName(now)
        val file = File(localBackupDir(context), fileName)
        file.outputStream().use { out -> writeBackup(bundle, out, now) }
        recordBackupCompleted(context, "Local Snapshot", now)
        LocalBackupSnapshotInfo(
            fileName = file.name,
            filePath = file.absolutePath,
            createdAtMillis = now,
            sizeBytes = file.length(),
            accountCount = bundle.accounts.size,
            transactionCount = bundle.transactions.size,
            categoryCount = bundle.categories.size,
            budgetCount = bundle.budgets.size,
            noteCount = bundle.notes.size
        )
    }

    fun listLocalSnapshots(context: Context): List<LocalBackupSnapshotInfo> {
        val dir = localBackupDir(context)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json", ignoreCase = true) }
            ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                runCatching {
                    val preview = file.inputStream().use { parseBackupStream(it, file.name).getOrThrow() }
                    val snap = preview.snapshot
                    LocalBackupSnapshotInfo(
                        fileName = file.name,
                        filePath = file.absolutePath,
                        createdAtMillis = snap.createdAtMillis.takeIf { it > 0L } ?: file.lastModified(),
                        sizeBytes = file.length(),
                        accountCount = snap.accounts.size,
                        transactionCount = snap.transactions.size,
                        categoryCount = snap.categories.size,
                        budgetCount = snap.budgets.size,
                        noteCount = snap.notes.size
                    )
                }.getOrNull()
            }
    }

    fun readLocalSnapshot(filePath: String): Result<LedgerBackupPreview> = runCatching {
        val file = File(filePath)
        require(file.exists() && file.isFile) { "Snapshot file no longer exists." }
        file.inputStream().use { parseBackupStream(it, file.name).getOrThrow() }
    }

    fun deleteLocalSnapshot(filePath: String): Boolean = runCatching {
        val file = File(filePath)
        if (file.exists()) file.delete() else false
    }.getOrDefault(false)

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key, "").trim().takeIf { it.isNotEmpty() }
    }
}
