package com.example.backup

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.LocalLedgerDatabase
import com.example.data.LocalRoomLedgerRepository
import com.example.domain.LedgerService
import com.example.ui.screens.LOCAL_TESTING_USER_ID
import com.example.util.LedgerBackupManager
import com.example.util.LedgerExcelExporter
import com.example.util.LedgerWorkbookUtil
import com.example.viewmodel.LedgerDataBundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What an automatic run produces. */
enum class AutoJobKind(val filePrefix: String, val extension: String, val mimeType: String, val label: String) {
    BACKUP("MoneyLedger_AutoBackup_", "json", LedgerBackupManager.BACKUP_MIME_TYPE, "Backup"),
    EXCEL("MoneyLedger_AutoExport_", "xlsx", LedgerExcelExporter.XLSX_MIME_TYPE, "Excel export")
}

/**
 * Runs one scheduled backup or Excel export in the background (WorkManager keeps it scheduled
 * across restarts and reboots). Reads the data straight from the local database.
 */
class AutoBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val kind = AutoJobKind.entries.firstOrNull { it.name == inputData.getString(KEY_KIND) } ?: return Result.failure()
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        return try {
            val message = AutoBackupRunner.run(context, kind, onlyIfDue = !manual)
            if (manual && message != null) BackupNotices.post(message)
            AutoBackupScheduler.schedule(context, kind, AutoBackupPrefs.load(context))
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Throwable: a very large ledger can run out of memory, which must be reported too.
            Log.w("AutoBackup", "${kind.label} failed", e)
            val message = "${kind.label} failed: ${e.localizedMessage ?: "unknown error"}"
            AutoBackupPrefs.recordFailure(context, kind, message, System.currentTimeMillis())
            when {
                manual -> {
                    BackupNotices.post(message)
                    Result.failure()
                }
                runAttemptCount < 2 -> Result.retry()
                else -> {
                    AutoBackupRunner.postFailureNotification(context, kind, message)
                    AutoBackupScheduler.schedule(context, kind, AutoBackupPrefs.load(context))
                    Result.failure()
                }
            }
        }
    }

    companion object {
        const val KEY_KIND = "kind"
        const val KEY_MANUAL = "manual"
    }
}

object AutoBackupRunner {
    private const val TAG = "AutoBackup"
    private const val CHANNEL_ID = "auto_backup"
    private const val DOWNLOADS_SUBFOLDER = "MoneyLedger"

    suspend fun loadBundle(context: Context): LedgerDataBundle = withContext(Dispatchers.IO) {
        val repo = LocalRoomLedgerRepository(LocalLedgerDatabase.getInstance(context).ledgerDao())
        LedgerService(repo, LOCAL_TESTING_USER_ID).snapshot()
    }

    /** One job at a time, so a missed run and a scheduled run can't both write the same backup. */
    private val runLock = Mutex()

    /**
     * Runs a job now and returns a short description of where the file went, or null when
     * [onlyIfDue] is set and another run has already covered it.
     */
    suspend fun run(context: Context, kind: AutoJobKind, onlyIfDue: Boolean = false): String? = runLock.withLock {
        withContext(Dispatchers.IO) {
            val settings = AutoBackupPrefs.load(context)
            val now = System.currentTimeMillis()
            if (onlyIfDue) {
                val due = AutoBackupSchedule.dueAt(settings.frequencyOf(kind), settings.hourOfDay, settings.statusOf(kind), now)
                if (due == null || due > now) return@withContext null
            }
            val bundle = loadBundle(context)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(now))
            val fileName = "${kind.filePrefix}$stamp.${kind.extension}"

            // 1. Always keep a private copy inside the app (survives even if the folder goes away).
            // Written under a temporary name first, so a run that is cut short never leaves half a backup.
            val privateDir = privateDir(context, kind).apply { mkdirs() }
            val privateFile = File(privateDir, fileName)
            val partial = File(privateDir, "$fileName.part")
            try {
                partial.outputStream().use { writeFile(bundle, kind, it, now) }
                privateFile.delete()
                if (!partial.renameTo(privateFile)) error("Could not save the file on this phone")
            } finally {
                partial.delete()
            }
            // An empty ledger (fresh install, cleared data) must not push out older real backups.
            val keep = if (bundle.accounts.isEmpty() && bundle.transactions.isEmpty()) Int.MAX_VALUE else settings.keepCount
            pruneDir(privateDir, kind, keep)

            // 2. The chosen folder, or Downloads/MoneyLedger when no folder was picked or it can't be used.
            val folder = settings.folderLabel ?: "the chosen folder"
            val folderError = settings.folderUri?.let { uri ->
                runCatching { writeToTree(context, Uri.parse(uri), fileName, kind, privateFile, keep) }.exceptionOrNull()
            }
            folderError?.let { Log.w(TAG, "Could not write to the chosen folder", it) }
            val folderNote = if (folderError != null) ". Couldn't write to $folder, please choose it again" else ""
            val savedToFolder = settings.folderUri != null && folderError == null
            val downloadsError = if (savedToFolder) null else {
                runCatching { writeToDownloads(context, fileName, kind, privateFile, keep) }.exceptionOrNull()
            }
            downloadsError?.let { Log.w(TAG, "Could not write to Downloads", it) }

            val message = when {
                savedToFolder -> "${kind.label} saved to $folder"
                downloadsError == null -> "${kind.label} saved to Downloads/$DOWNLOADS_SUBFOLDER$folderNote"
                // A backup kept in the app can still be restored from Local Snapshots. An Excel file can't be opened there.
                kind == AutoJobKind.BACKUP -> "${kind.label} saved inside the app only. Choose a folder to keep a copy outside it"
                else -> error("choose a folder to save to")
            }
            if (kind == AutoJobKind.BACKUP) LedgerBackupManager.recordBackupCompleted(context, "Auto Backup", now)
            AutoBackupPrefs.recordSuccess(
                context, kind, message,
                needsAttention = folderError != null || downloadsError != null,
                now = now
            )
            if (settings.driveUploadPrompt) postDriveNotification(context, kind, privateFile)
            message
        }
    }

    fun writeFile(bundle: LedgerDataBundle, kind: AutoJobKind, out: OutputStream, now: Long) = when (kind) {
        AutoJobKind.BACKUP -> LedgerBackupManager.writeBackup(bundle, out, now)
        AutoJobKind.EXCEL -> LedgerWorkbookUtil.writeWorkbook(bundle, out)
    }

    private fun privateDir(context: Context, kind: AutoJobKind) =
        File(context.filesDir, if (kind == AutoJobKind.BACKUP) "backups" else "auto_exports")

    private fun pruneDir(dir: File, kind: AutoJobKind, keep: Int) {
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        dir.listFiles { f -> f.isFile && f.name.startsWith(kind.filePrefix) }
            ?.sortedByDescending { it.name }
            ?.drop(keep)
            ?.forEach { it.delete() }
    }

    private fun writeToTree(
        context: Context,
        treeUri: Uri,
        fileName: String,
        kind: AutoJobKind,
        source: File,
        keep: Int
    ) {
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val created = DocumentsContract.createDocument(resolver, parent, kind.mimeType, fileName)
            ?: error("Could not create a file in the chosen folder")
        try {
            resolver.openOutputStream(created, "w")?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: error("Could not write to the chosen folder")
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw e
        }

        // Remove older automatic files of this kind (only ones this app named), keep the newest.
        runCatching {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            val found = mutableListOf<Pair<String, String>>()
            resolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (name.startsWith(kind.filePrefix)) found += id to name
                }
            }
            found.sortedByDescending { it.second }.drop(keep).forEach { (id, _) ->
                DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, id))
            }
        }
    }

    private fun writeToDownloads(
        context: Context,
        fileName: String,
        kind: AutoJobKind,
        source: File,
        keep: Int
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) error("Pick a folder to save automatic files on this Android version")
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBFOLDER"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, kind.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            // Hidden from other apps until it is completely written.
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: error("Could not create file in Downloads")
        try {
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                ?: error("Could not write to Downloads")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }

        runCatching {
            val found = mutableListOf<Pair<Long, String>>()
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                arrayOf("$relativePath%", "${kind.filePrefix}%"),
                null
            )?.use { c ->
                while (c.moveToNext()) found += c.getLong(0) to (c.getString(1) ?: "")
            }
            found.sortedByDescending { it.second }.drop(keep).forEach { (id, _) ->
                resolver.delete(android.content.ContentUris.withAppendedId(collection, id), null, null)
            }
        }
    }

    /** Opens Google Drive's "Upload to Drive" screen with [file] (falls back to the share sheet). */
    fun driveUploadIntent(context: Context, file: File, kind: AutoJobKind): Intent {
        // Shared straight from where it is kept: a copy in the cache could be cleared by Android
        // before the notification is tapped.
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = kind.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val drive = Intent(send).setPackage(DRIVE_PACKAGE)
        return if (drive.resolveActivity(context.packageManager) != null) {
            drive
        } else {
            Intent.createChooser(send, "Upload ${kind.label}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    const val DRIVE_PACKAGE = "com.google.android.apps.docs"

    /** Null when the user hasn't allowed notifications. */
    private fun notificationManager(context: Context): NotificationManagerCompat? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Automatic backups", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        return NotificationManagerCompat.from(context)
    }

    @SuppressLint("MissingPermission") // checked in notificationManager()
    fun postFailureNotification(context: Context, kind: AutoJobKind, message: String) {
        val nm = notificationManager(context) ?: return
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val pending = PendingIntent.getActivity(
            context, 10 + kind.ordinal, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Automatic ${kind.label.replaceFirstChar { it.lowercase() }} didn't finish")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(4110 + kind.ordinal, notification) }
    }

    @SuppressLint("MissingPermission") // checked in notificationManager()
    private fun postDriveNotification(context: Context, kind: AutoJobKind, file: File) {
        val nm = notificationManager(context) ?: return
        val intent = driveUploadIntent(context, file, kind).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pending = PendingIntent.getActivity(
            context,
            kind.ordinal,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("${kind.label} ready")
            .setContentText("Tap to upload ${file.name} to Google Drive")
            .setContentIntent(pending)
            .addAction(0, "Upload to Drive", pending)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(4100 + kind.ordinal, notification) }
    }
}
