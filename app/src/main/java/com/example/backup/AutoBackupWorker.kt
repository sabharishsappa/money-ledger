package com.example.backup

import android.Manifest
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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.LocalLedgerDatabase
import com.example.data.LocalRoomLedgerRepository
import com.example.ui.screens.LOCAL_TESTING_USER_ID
import com.example.util.LedgerBackupManager
import com.example.util.LedgerExcelExporter
import com.example.util.LedgerWorkbookUtil
import com.example.viewmodel.LedgerDataBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
        val kind = AutoJobKind.entries.firstOrNull { it.name == inputData.getString(KEY_KIND) } ?: return Result.failure()
        return runCatching { AutoBackupRunner.run(applicationContext, kind) }
            .fold(
                onSuccess = { Result.success() },
                onFailure = { err ->
                    AutoBackupPrefs.recordRun(applicationContext, "${kind.label} failed: ${err.localizedMessage ?: "unknown error"}")
                    if (runAttemptCount < 2) Result.retry() else Result.failure()
                }
            )
    }

    companion object {
        const val KEY_KIND = "kind"
    }
}

object AutoBackupRunner {
    private const val CHANNEL_ID = "auto_backup"
    private const val DOWNLOADS_SUBFOLDER = "MoneyLedger"

    suspend fun loadBundle(context: Context): LedgerDataBundle = withContext(Dispatchers.IO) {
        val repo = LocalRoomLedgerRepository(LocalLedgerDatabase.getInstance(context).ledgerDao())
        val uid = LOCAL_TESTING_USER_ID
        LedgerDataBundle(
            settings = repo.observeSettings(uid).first(),
            mainGroups = repo.observeMainGroups(uid).first(),
            accountGroups = repo.observeAccountGroups(uid).first(),
            accounts = repo.observeAccounts(uid).first(),
            categories = repo.observeCategories(uid).first(),
            transactions = repo.observeTransactions(uid).first(),
            budgets = repo.observeBudgets(uid).first(),
            notes = repo.observeNotes(uid).first()
        )
    }

    /** Runs a job now. Returns a short description of where the file went. */
    suspend fun run(context: Context, kind: AutoJobKind): String = withContext(Dispatchers.IO) {
        val settings = AutoBackupPrefs.read(context)
        val bundle = loadBundle(context)
        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(now))
        val fileName = "${kind.filePrefix}$stamp.${kind.extension}"
        val writer: (OutputStream) -> Unit = { out ->
            when (kind) {
                AutoJobKind.BACKUP -> LedgerBackupManager.writeBackup(bundle, out, now)
                AutoJobKind.EXCEL -> LedgerWorkbookUtil.writeWorkbook(bundle, out)
            }
        }

        // 1. Always keep a private copy inside the app (survives even if the folder goes away).
        val privateDir = File(context.filesDir, if (kind == AutoJobKind.BACKUP) "backups" else "auto_exports").apply { mkdirs() }
        val privateFile = File(privateDir, fileName)
        privateFile.outputStream().use(writer)
        pruneDir(privateDir, kind, settings.keepCount)

        // 2. The chosen folder, or Downloads/MoneyLedger when no folder was picked.
        val destination = settings.folderUri?.let { uriString ->
            runCatching { writeToTree(context, Uri.parse(uriString), fileName, kind, writer, settings.keepCount) }
                .map { settings.folderLabel ?: "chosen folder" }
                .getOrNull()
        } ?: runCatching { writeToDownloads(context, fileName, kind, writer, settings.keepCount) }
            .map { "Downloads/$DOWNLOADS_SUBFOLDER" }
            .getOrElse { "app storage" }

        if (kind == AutoJobKind.BACKUP) LedgerBackupManager.recordBackupCompleted(context, "Auto Backup", now)
        val message = "${kind.label} saved to $destination"
        AutoBackupPrefs.recordRun(context, message)
        if (settings.driveUploadPrompt) postDriveNotification(context, kind, privateFile)
        message
    }

    private fun pruneDir(dir: File, kind: AutoJobKind, keep: Int) {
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
        writer: (OutputStream) -> Unit,
        keep: Int
    ) {
        val resolver = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val created = DocumentsContract.createDocument(resolver, parent, kind.mimeType, fileName)
            ?: error("Could not create a file in the chosen folder")
        resolver.openOutputStream(created, "w")?.use(writer) ?: error("Could not write to the chosen folder")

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
        writer: (OutputStream) -> Unit,
        keep: Int
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) error("Pick a folder to save automatic files on this Android version")
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBFOLDER"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, kind.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: error("Could not create file in Downloads")
        resolver.openOutputStream(uri)?.use(writer) ?: error("Could not write to Downloads")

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
        val shareDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val copy = File(shareDir, file.name)
        if (copy.absolutePath != file.absolutePath) file.copyTo(copy, overwrite = true)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = kind.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, copy.name)
            clipData = ClipData.newRawUri(copy.name, uri)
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

    private fun postDriveNotification(context: Context, kind: AutoJobKind, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Automatic backups", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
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
        runCatching { NotificationManagerCompat.from(context).notify(4100 + kind.ordinal, notification) }
    }
}
