package com.example.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import com.example.util.LedgerBackupManager
import com.example.util.LedgerBackupPreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** Results of backup and export work, shown by whichever screen is open when they arrive. */
object BackupNotices {
    private val channel = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = channel.receiveAsFlow()
    fun post(message: String) {
        channel.trySend(message)
    }
}

/**
 * Saves and reads the files picked in the system file picker.
 *
 * This lives outside the screens on purpose. The picker covers the app, and coming back can lock it
 * (PIN) or rebuild it; work tied to a screen was cancelled at that moment, which left an empty file
 * behind and no message.
 */
object SavedFileWriter {
    private const val TAG = "SavedFileWriter"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _restorePreview = MutableStateFlow<LedgerBackupPreview?>(null)
    /** A backup file that was read and now waits for the user to confirm the restore. */
    val restorePreview: StateFlow<LedgerBackupPreview?> = _restorePreview.asStateFlow()

    fun setRestorePreview(preview: LedgerBackupPreview?) {
        _restorePreview.value = preview
    }

    /** Writes a fresh backup or Excel export to [uri], the file the user just created. */
    fun save(context: Context, uri: Uri, kind: AutoJobKind) {
        val app = context.applicationContext
        scope.launch {
            _isSaving.value = true
            val message = try {
                saveNow(app, uri, kind)
                if (kind == AutoJobKind.BACKUP) "Full backup file saved" else "Excel export saved"
            } catch (e: Throwable) {
                Log.w(TAG, "Could not save ${kind.label}", e)
                "${kind.label} could not be saved: ${e.localizedMessage ?: "unknown error"}"
            }
            _isSaving.value = false
            BackupNotices.post(message)
        }
    }

    internal suspend fun saveNow(context: Context, uri: Uri, kind: AutoJobKind) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var opened = false
        try {
            // Built completely before the file is opened, so a problem here can't leave half a file.
            val bytes = ByteArrayOutputStream()
                .also { AutoBackupRunner.writeFile(AutoBackupRunner.loadBundle(context), kind, it, now) }
                .toByteArray()
            openForReplace(context, uri).also { opened = true }.use { it.write(bytes) }
        } catch (e: Throwable) {
            // The picker already created the file; don't leave an empty or half one that looks like a
            // backup. An older file the user chose to replace is kept if it wasn't touched yet.
            if (opened || sizeOf(context, uri) == 0L) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            }
            throw e
        }
        if (kind == AutoJobKind.BACKUP) LedgerBackupManager.recordBackupCompleted(context, "Saved to Device", now)
    }

    private fun sizeOf(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    }.getOrNull()

    /**
     * "wt" empties the file first. Plain "w" keeps the old contents on newer Android versions, so
     * saving over a longer file left the old ending in place and the file could not be opened.
     */
    private fun openForReplace(context: Context, uri: Uri): OutputStream {
        val resolver = context.contentResolver
        return runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "w")
            ?: error("the file could not be opened")
    }

    /** Reads a picked backup file; the result appears in [restorePreview]. */
    fun readForRestore(context: Context, uri: Uri, label: String) {
        val app = context.applicationContext
        scope.launch {
            _isSaving.value = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { LedgerBackupManager.parseBackupStream(it, label).getOrThrow() }
                        ?: error("Unable to read the selected backup file.")
                }
            }
            _isSaving.value = false
            result.onSuccess { _restorePreview.value = it }
                .onFailure { BackupNotices.post(it.localizedMessage ?: "Invalid backup file") }
        }
    }
}
