package com.example.ui.screens

import com.example.ui.theme.LedgerAccent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.ui.components.ConfirmDestructiveDialog
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerSurfaceHighlight
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.util.LedgerBackupManager
import com.example.util.LedgerBackupPreview
import com.example.util.LocalBackupSnapshotInfo
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun BackupRestoreScreen(
    bundle: LedgerDataBundle,
    viewModel: LedgerViewModel,
    onBack: () -> Unit,
    onExportExcel: () -> Unit,
    onNotify: (String) -> Unit
) {
    BackHandler { onBack() }
    val massTransfer = LocalMassTransfer.current

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localSnackbarHostState = remember { SnackbarHostState() }

    fun showMessage(msg: String) {
        onNotify(msg)
        scope.launch {
            localSnackbarHostState.currentSnackbarData?.dismiss()
            localSnackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    var lastBackupInfo by remember { mutableStateOf(LedgerBackupManager.getLastBackupInfo(context)) }
    var localSnapshots by remember { mutableStateOf<List<LocalBackupSnapshotInfo>>(emptyList()) }
    var isWorking by remember { mutableStateOf(false) }
    var pendingRestorePreview by remember { mutableStateOf<LedgerBackupPreview?>(null) }
    var pendingDeleteSnapshot by remember { mutableStateOf<LocalBackupSnapshotInfo?>(null) }

    suspend fun refreshLocalSnapshots() {
        localSnapshots = withContext(Dispatchers.IO) {
            LedgerBackupManager.listLocalSnapshots(context)
        }
        lastBackupInfo = LedgerBackupManager.getLastBackupInfo(context)
    }

    LaunchedEffect(Unit) {
        refreshLocalSnapshots()
    }

    // SAF Launcher: Save full backup (.json) to user-selected folder / Google Drive / Downloads
    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerBackupManager.BACKUP_MIME_TYPE)
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isWorking = true
                val now = System.currentTimeMillis()
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            LedgerBackupManager.writeBackup(bundle, out, now)
                        } ?: error("Unable to open destination file.")
                        LedgerBackupManager.recordBackupCompleted(context, "Saved to Device", now)
                    }
                }
                isWorking = false
                if (res.isSuccess) {
                    lastBackupInfo = LedgerBackupManager.getLastBackupInfo(context)
                    showMessage("Full backup file saved")
                } else {
                    showMessage(res.exceptionOrNull()?.localizedMessage ?: "Failed to save backup file")
                }
            }
        }
    }

    // SAF Launcher: Pick a backup file (.json) from device storage / Google Drive to restore
    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isWorking = true
                val label = resolveBackupFileName(context, uri)
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            LedgerBackupManager.parseBackupStream(stream, label).getOrThrow()
                        } ?: error("Unable to read the selected backup file.")
                    }
                }
                isWorking = false
                res.onSuccess { preview ->
                    pendingRestorePreview = preview
                }.onFailure { err ->
                    showMessage(err.localizedMessage ?: "Invalid backup file")
                }
            }
        }
    }

    fun shareBackupFile(sourceFile: File? = null) {
        scope.launch {
            isWorking = true
            val now = System.currentTimeMillis()
            val shareUri = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val target = if (sourceFile != null && sourceFile.exists()) {
                        val copy = File(dir, sourceFile.name)
                        sourceFile.copyTo(copy, overwrite = true)
                        copy
                    } else {
                        val file = File(dir, LedgerBackupManager.defaultFileName(now))
                        file.outputStream().use { out ->
                            LedgerBackupManager.writeBackup(bundle, out, now)
                        }
                        LedgerBackupManager.recordBackupCompleted(context, "Shared Backup", now)
                        file
                    }
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        target
                    )
                }.getOrNull()
            }
            isWorking = false
            lastBackupInfo = LedgerBackupManager.getLastBackupInfo(context)
            if (shareUri != null) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = LedgerBackupManager.BACKUP_MIME_TYPE
                    putExtra(Intent.EXTRA_SUBJECT, "Money Ledger Full Backup")
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Full Backup"))
            } else {
                showMessage("Failed to prepare backup file for sharing")
            }
        }
    }

    fun uploadBackupToDrive() {
        scope.launch {
            isWorking = true
            val now = System.currentTimeMillis()
            val intent = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, LedgerBackupManager.defaultFileName(now))
                    file.outputStream().use { out -> LedgerBackupManager.writeBackup(bundle, out, now) }
                    LedgerBackupManager.recordBackupCompleted(context, "Google Drive", now)
                    com.example.backup.AutoBackupRunner.driveUploadIntent(context, file, com.example.backup.AutoJobKind.BACKUP)
                }.getOrNull()
            }
            isWorking = false
            lastBackupInfo = LedgerBackupManager.getLastBackupInfo(context)
            if (intent != null) {
                runCatching { context.startActivity(intent) }
                    .onFailure { showMessage("Could not open Google Drive") }
            } else {
                showMessage("Failed to prepare backup file")
            }
        }
    }

    fun createQuickLocalSnapshot() {
        scope.launch {
            isWorking = true
            val res = withContext(Dispatchers.IO) {
                LedgerBackupManager.createLocalSnapshot(context, bundle)
            }
            refreshLocalSnapshots()
            isWorking = false
            if (res.isSuccess) {
                showMessage("Local backup snapshot saved")
            } else {
                showMessage(res.exceptionOrNull()?.localizedMessage ?: "Failed to create local snapshot")
            }
        }
    }

    Scaffold(
        containerColor = LedgerBackground,
        snackbarHost = { SnackbarHost(localSnackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LedgerBackground)
            .padding(innerPadding)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("backup_screen_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = LedgerTextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 2.dp)) {
                Text(
                    text = "Backup & Restore",
                    style = MaterialTheme.typography.titleLarge,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Full app backup (accounts, entries, budgets & notes)",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isWorking) {
                CircularProgressIndicator(
                    color = LedgerCoral,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        HorizontalDivider(color = LedgerDivider)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Current Ledger Backup Status Card
            item(key = "backup_status_hero") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerDivider),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .testTag("backup_status_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(LedgerBlue.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Backup,
                                    contentDescription = null,
                                    tint = LedgerBlue,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Complete Data Backup",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = LedgerTextPrimary
                                )
                                val (lastMillis, lastLabel) = lastBackupInfo
                                Text(
                                    text = if (lastMillis > 0L) {
                                        val via = lastLabel?.let { " ($it)" }.orEmpty()
                                        "Last backup: ${LedgerBackupManager.formatTimestamp(lastMillis)}$via"
                                    } else {
                                        "No backup created yet"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (lastMillis > 0L) LedgerGreen else LedgerAmber
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = LedgerDivider.copy(alpha = 0.7f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            BackupStatPill(label = "Accounts", count = bundle.accounts.size)
                            BackupStatPill(label = "Entries", count = bundle.transactions.size)
                            BackupStatPill(label = "Categories", count = bundle.categories.size)
                            BackupStatPill(label = "Budgets", count = bundle.budgets.size)
                            BackupStatPill(label = "Notes", count = bundle.notes.size)
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Saves every account group, opening balance, category, ledger, tag, repeat rule, budget, note, and setting in one restorable file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = LedgerTextSecondary
                        )
                    }
                }
            }

            // Create Backup Section
            item(key = "create_backup_section") {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Create Backup",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = LedgerTextSecondary,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LedgerSurface,
                        border = BorderStroke(1.dp, LedgerDivider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BackupActionRow(
                                icon = Icons.Filled.FileDownload,
                                accent = LedgerBlue,
                                title = "Save Backup to Device",
                                subtitle = "Export full .json backup to Downloads, SD card, or Drive",
                                enabled = !isWorking,
                                onClick = {
                                    saveBackupLauncher.launch(LedgerBackupManager.defaultFileName())
                                },
                                modifier = Modifier.testTag("backup_save_device_button")
                            )
                            HorizontalDivider(
                                color = LedgerDivider,
                                modifier = Modifier.padding(start = 62.dp)
                            )
                            BackupActionRow(
                                icon = Icons.Filled.CloudUpload,
                                accent = LedgerBlue,
                                title = "Upload Backup to Google Drive",
                                subtitle = "Opens Google Drive with a fresh backup file",
                                enabled = !isWorking,
                                onClick = { uploadBackupToDrive() },
                                modifier = Modifier.testTag("backup_drive_button")
                            )
                            HorizontalDivider(
                                color = LedgerDivider,
                                modifier = Modifier.padding(start = 62.dp)
                            )
                            BackupActionRow(
                                icon = Icons.Filled.Share,
                                accent = LedgerGreen,
                                title = "Share Backup File",
                                subtitle = "Send backup to Google Drive, Email, WhatsApp, or cloud",
                                enabled = !isWorking,
                                onClick = { shareBackupFile(null) },
                                modifier = Modifier.testTag("backup_share_button")
                            )
                            HorizontalDivider(
                                color = LedgerDivider,
                                modifier = Modifier.padding(start = 62.dp)
                            )
                            BackupActionRow(
                                icon = Icons.Filled.Save,
                                accent = LedgerAmber,
                                title = "Quick Local Snapshot",
                                subtitle = "Keep an instant on-device copy below for quick rollback",
                                enabled = !isWorking,
                                onClick = { createQuickLocalSnapshot() },
                                modifier = Modifier.testTag("backup_quick_snapshot_button")
                            )
                        }
                    }
                }
            }

            // Automatic (scheduled) backups and Excel exports
            item(key = "auto_backup_section") {
                AutoBackupSection(onNotify = { showMessage(it) })
            }

            // Restore Backup Section
            item(key = "restore_backup_section") {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Restore Data",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = LedgerTextSecondary,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LedgerSurface,
                        border = BorderStroke(1.dp, LedgerDivider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BackupActionRow(
                            icon = Icons.Filled.CloudUpload,
                            accent = LedgerCoral,
                            title = "Restore from Backup File",
                            subtitle = "Pick a Money Ledger .json backup file to preview & restore",
                            enabled = !isWorking,
                            onClick = {
                                openBackupLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*")
                                )
                            },
                            modifier = Modifier.testTag("backup_restore_file_button")
                        )
                    }
                }
            }

            // Local Snapshots Section
            if (localSnapshots.isNotEmpty()) {
                item(key = "local_snapshots_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .padding(top = 4.dp, start = 2.dp, end = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = null,
                                tint = LedgerTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Local Snapshots (${localSnapshots.size})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = LedgerTextSecondary
                            )
                        }
                        Text(
                            text = "Stored in app",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                    }
                }

                items(localSnapshots, key = { it.filePath }) { snap ->
                    LocalSnapshotCard(
                        info = snap,
                        enabled = !isWorking,
                        onRestore = {
                            scope.launch {
                                isWorking = true
                                val res = withContext(Dispatchers.IO) {
                                    LedgerBackupManager.readLocalSnapshot(snap.filePath)
                                }
                                isWorking = false
                                res.onSuccess { preview ->
                                    pendingRestorePreview = preview
                                }.onFailure { err ->
                                    showMessage(err.localizedMessage ?: "Unable to read snapshot")
                                }
                            }
                        },
                        onShare = { shareBackupFile(File(snap.filePath)) },
                        onDelete = { pendingDeleteSnapshot = snap },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                    )
                }
            }

            // Spreadsheet Export Link (clearly distinct from Full Backup)
            item(key = "excel_export_note") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LedgerSurface,
                    border = BorderStroke(1.dp, LedgerDivider),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                ) {
                    BackupActionRow(
                        icon = Icons.Filled.TableChart,
                        accent = LedgerGreen,
                        title = "Mass Export (.xlsx)",
                        subtitle = "Entries and Accounts sheets in one Excel file",
                        enabled = !isWorking,
                        onClick = { massTransfer?.export?.invoke() ?: onExportExcel() },
                        modifier = Modifier.testTag("backup_export_excel_shortcut")
                    )
                }
            }
            item(key = "excel_import_row") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LedgerSurface,
                    border = BorderStroke(1.dp, LedgerDivider),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                ) {
                    BackupActionRow(
                        icon = Icons.Filled.TableChart,
                        accent = LedgerAmber,
                        title = "Mass Import (.xlsx)",
                        subtitle = "Import a Mass Export file: accounts first, then entries",
                        enabled = !isWorking && massTransfer != null,
                        onClick = { massTransfer?.import?.invoke() },
                        modifier = Modifier.testTag("backup_mass_import_row")
                    )
                }
            }

            item(key = "backup_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
    }

    // Restore Preview & Confirmation Dialog
    pendingRestorePreview?.let { preview ->
        val snap = preview.snapshot
        AlertDialog(
            onDismissRequest = { if (!isWorking) pendingRestorePreview = null },
            containerColor = LedgerSurface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = LedgerAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Restore Full Backup?",
                        color = LedgerTextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "File: ${preview.sourceLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = LedgerTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Created: ${LedgerBackupManager.formatTimestamp(snap.createdAtMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerDivider),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            BackupPreviewCountRow("Accounts / Ledgers", snap.accounts.size)
                            BackupPreviewCountRow("Transactions", snap.transactions.size)
                            BackupPreviewCountRow("Categories", snap.categories.size)
                            BackupPreviewCountRow("Budgets", snap.budgets.size)
                            BackupPreviewCountRow("Notes", snap.notes.size)
                            BackupPreviewCountRow("Currency", "${snap.settings.mainCurrencyCode} (${snap.settings.mainCurrencySymbol})")
                        }
                    }

                    Text(
                        text = "Restoring will replace all current accounts, transactions, categories, budgets, and notes on this device with the backup above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerCoral
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isWorking = true
                        viewModel.restoreBackup(snap) { ok ->
                            isWorking = false
                            pendingRestorePreview = null
                            if (ok) {
                                showMessage(
                                    "Backup restored (${snap.accounts.size} accounts, ${snap.transactions.size} entries)"
                                )
                            } else {
                                showMessage("Failed to restore backup")
                            }
                        }
                    },
                    enabled = !isWorking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LedgerAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("confirm_restore_backup_button")
                ) {
                    Text(if (isWorking) "Restoring..." else "Restore Now", fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRestorePreview = null },
                    enabled = !isWorking
                ) {
                    Text("Cancel", color = LedgerTextSecondary)
                }
            }
        )
    }

    // Delete Local Snapshot Confirmation Dialog
    pendingDeleteSnapshot?.let { snap ->
        ConfirmDestructiveDialog(
            title = "Delete Local Snapshot?",
            message = "Delete snapshot \"${snap.fileName}\"? This will not affect your current live ledger data.",
            confirmLabel = "Delete",
            confirmTestTag = "confirm_delete_snapshot_button",
            onConfirm = {
                val targetPath = snap.filePath
                pendingDeleteSnapshot = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        LedgerBackupManager.deleteLocalSnapshot(targetPath)
                    }
                    refreshLocalSnapshots()
                    showMessage("Snapshot deleted")
                }
            },
            onDismiss = { pendingDeleteSnapshot = null }
        )
    }
}

@Composable
private fun BackupStatPill(
    label: String,
    count: Int
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
            fontWeight = FontWeight.Medium,
            color = LedgerTextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = LedgerTextMuted
        )
    }
}

@Composable
private fun BackupActionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color.Transparent,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LocalSnapshotCard(
    info: LocalBackupSnapshotInfo,
    enabled: Boolean,
    onRestore: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerDivider),
        modifier = modifier.testTag("local_snapshot_card_${info.fileName}")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = LedgerBackupManager.formatTimestamp(info.createdAtMillis),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${info.accountCount} accounts • ${info.transactionCount} entries • ${LedgerBackupManager.formatFileSize(info.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onShare,
                    enabled = enabled,
                    modifier = Modifier.size(40.dp).testTag("snapshot_share_${info.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share snapshot",
                        tint = LedgerBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    enabled = enabled,
                    modifier = Modifier.size(40.dp).testTag("snapshot_delete_${info.fileName}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete snapshot",
                        tint = LedgerCoral,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onRestore,
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerBlue),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .testTag("snapshot_restore_${info.fileName}")
            ) {
                Icon(
                    imageVector = Icons.Filled.Restore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Restore This Snapshot", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun BackupPreviewCountRow(label: String, value: Any) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = LedgerTextSecondary
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = LedgerTextPrimary
        )
    }
}

private fun resolveBackupFileName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected backup"
}

