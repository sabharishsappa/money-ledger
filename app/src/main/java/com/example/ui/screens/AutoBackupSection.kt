package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.backup.AutoBackupPrefs
import com.example.backup.AutoBackupSchedule
import com.example.backup.AutoBackupScheduler
import com.example.backup.AutoBackupSettings
import com.example.backup.AutoFrequency
import com.example.backup.AutoJobKind
import com.example.backup.AutoJobStatus
import com.example.ui.theme.LedgerAmber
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

/**
 * "Automatic backups" card on Backup & Restore: schedule a full backup and/or an Excel export
 * (daily / weekly / monthly at a chosen hour), pick where files go (any folder on the device,
 * SD card or a cloud folder the system picker offers), and optionally get a one-tap
 * "Upload to Drive" notification after each run.
 */
@Composable
internal fun AutoBackupSection(onNotify: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AutoBackupPrefs.load(context) }
    val settings by AutoBackupPrefs.state.collectAsStateWithLifecycle()

    // Checked again on return, so the row goes away once the user has allowed it.
    var isBatteryLimited by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        val power = context.getSystemService(PowerManager::class.java)
        isBatteryLimited = power != null && !power.isIgnoringBatteryOptimizations(context.packageName)
        onPauseOrDispose { }
    }

    fun update(transform: (AutoBackupSettings) -> AutoBackupSettings) {
        val next = AutoBackupPrefs.update(context, transform)
        AutoBackupScheduler.apply(context, next)
    }

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            // Without lasting access every later automatic run would fail, so say so now instead.
            val lasting = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (!lasting) {
                onNotify("This folder can't be used for automatic files. Please choose another one")
                return@rememberLauncherForActivityResult
            }
            val label = runCatching {
                DocumentsContract.getTreeDocumentId(uri).substringAfter(':').ifBlank { "Selected folder" }
                    .let { path -> if (path.length > 40) "…" + path.takeLast(39) else path }
            }.getOrDefault("Selected folder")
            update { it.copy(folderUri = uri.toString(), folderLabel = label) }
            onNotify("Automatic files will be saved to $label")
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        update { it.copy(driveUploadPrompt = granted) }
        if (!granted) onNotify("Allow notifications to get the Upload to Drive prompt")
    }

    Column(
        modifier = modifier.fillMaxWidth().widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Automatic Backups & Exports",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = LedgerTextSecondary,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = LedgerSurface,
            border = BorderStroke(1.dp, LedgerDivider),
            modifier = Modifier.fillMaxWidth().testTag("auto_backup_card")
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                ScheduleRow(
                    icon = Icons.Filled.Backup,
                    accent = LedgerBlue,
                    title = "Full backup (.json)",
                    subtitle = "Restorable copy of everything",
                    selected = settings.backupFrequency,
                    onSelect = { f -> update { it.withFrequency(AutoJobKind.BACKUP, f, System.currentTimeMillis()) } },
                    status = settings.backupStatus,
                    nextRunMillis = nextRun(settings, AutoJobKind.BACKUP),
                    onRunNow = {
                        AutoBackupScheduler.runNow(context, AutoJobKind.BACKUP)
                        onNotify("Backup started")
                    },
                    testTagPrefix = "auto_backup_freq"
                )
                HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 62.dp))
                ScheduleRow(
                    icon = Icons.Filled.TableChart,
                    accent = LedgerGreen,
                    title = "Excel export (.xlsx)",
                    subtitle = "Entries, Accounts & Income/Expense masters",
                    selected = settings.excelFrequency,
                    onSelect = { f -> update { it.withFrequency(AutoJobKind.EXCEL, f, System.currentTimeMillis()) } },
                    status = settings.excelStatus,
                    nextRunMillis = nextRun(settings, AutoJobKind.EXCEL),
                    onRunNow = {
                        AutoBackupScheduler.runNow(context, AutoJobKind.EXCEL)
                        onNotify("Excel export started")
                    },
                    testTagPrefix = "auto_excel_freq"
                )
                HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 62.dp))

                // Time of day
                var showHourMenu by remember { mutableStateOf(false) }
                SettingLine(
                    icon = Icons.Filled.Schedule,
                    accent = LedgerAmber,
                    title = "Run at",
                    subtitle = "Android may shift this a little to save battery"
                ) {
                    Box {
                        TextButton(onClick = { showHourMenu = true }) {
                            Text(formatHour(settings.hourOfDay), color = LedgerAmber, fontWeight = FontWeight.Medium)
                        }
                        DropdownMenu(
                            expanded = showHourMenu,
                            onDismissRequest = { showHourMenu = false },
                            containerColor = LedgerSurfaceElevated
                        ) {
                            (0..23).forEach { h ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            formatHour(h),
                                            color = if (h == settings.hourOfDay) LedgerAmber else LedgerTextPrimary
                                        )
                                    },
                                    onClick = {
                                        showHourMenu = false
                                        update { it.copy(hourOfDay = h) }
                                    }
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 62.dp))

                // Destination folder
                SettingLine(
                    icon = Icons.Filled.Folder,
                    accent = LedgerBlue,
                    title = "Save to",
                    subtitle = settings.folderLabel?.let { "Folder: $it" }
                        ?: "Downloads/MoneyLedger (tap Choose for device, SD card or Drive folder)"
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (settings.folderUri != null) {
                            TextButton(onClick = { update { it.copy(folderUri = null, folderLabel = null) } }) {
                                Text("Reset", color = LedgerTextSecondary)
                            }
                        }
                        TextButton(
                            onClick = { folderLauncher.launch(null) },
                            modifier = Modifier.testTag("auto_backup_choose_folder")
                        ) {
                            Text("Choose", color = LedgerBlue, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 62.dp))

                // Drive prompt
                SettingLine(
                    icon = Icons.Filled.CloudUpload,
                    accent = LedgerCoral,
                    title = "Upload to Google Drive",
                    subtitle = "After each automatic run, a notification opens Drive with the file"
                ) {
                    Switch(
                        checked = settings.driveUploadPrompt,
                        onCheckedChange = { on ->
                            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                update { it.copy(driveUploadPrompt = on) }
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = LedgerCoral,
                            uncheckedThumbColor = LedgerTextSecondary,
                            uncheckedTrackColor = LedgerSurfaceHighlight,
                            uncheckedBorderColor = LedgerBorder
                        ),
                        modifier = Modifier.testTag("auto_backup_drive_switch")
                    )
                }

                val anyOn = settings.backupFrequency != AutoFrequency.OFF || settings.excelFrequency != AutoFrequency.OFF
                if (anyOn && isBatteryLimited) {
                    HorizontalDivider(color = LedgerDivider, modifier = Modifier.padding(start = 62.dp))
                    SettingLine(
                        icon = Icons.Filled.BatterySaver,
                        accent = LedgerAmber,
                        title = "Run on time",
                        subtitle = "Battery saving can delay backups. Find Money Ledger in the list and allow it"
                    ) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }.onFailure { onNotify("Open your phone's battery settings to allow Money Ledger") }
                            },
                            modifier = Modifier.testTag("auto_backup_battery")
                        ) {
                            Text("Allow", color = LedgerAmber, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Text(
                    text = "Keeps the newest ${settings.keepCount} automatic files of each kind. A missed run is done the next time you open the app.",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
                )
            }
        }
    }
}

private fun nextRun(settings: AutoBackupSettings, kind: AutoJobKind): Long? {
    val now = System.currentTimeMillis()
    val due = AutoBackupSchedule.dueAt(settings.frequencyOf(kind), settings.hourOfDay, settings.statusOf(kind), now)
    return due?.let { AutoBackupSchedule.nextRunAt(it, settings.hourOfDay, now) }
}

private fun formatHour(h: Int): String {
    val suffix = if (h < 12) "AM" else "PM"
    val h12 = when (val m = h % 12) { 0 -> 12; else -> m }
    return "$h12:00 $suffix"
}

@Composable
private fun ScheduleRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    selected: AutoFrequency,
    onSelect: (AutoFrequency) -> Unit,
    status: AutoJobStatus,
    nextRunMillis: Long?,
    onRunNow: () -> Unit,
    testTagPrefix: String
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, accent)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = LedgerTextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = LedgerTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onRunNow) { Text("Run now", color = accent, fontSize = 12.sp) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .padding(start = 48.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AutoFrequency.entries.forEach { f ->
                val isSel = f == selected
                Surface(
                    onClick = { onSelect(f) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSel) accent.copy(alpha = 0.15f) else LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, if (isSel) accent.copy(alpha = 0.6f) else LedgerBorder.copy(alpha = 0.6f)),
                    modifier = Modifier.heightIn(min = 32.dp).testTag("${testTagPrefix}_${f.name.lowercase()}")
                ) {
                    Text(
                        text = f.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSel) accent else LedgerTextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        val statusModifier = Modifier.padding(start = 48.dp, top = 6.dp)
        if (nextRunMillis != null) {
            Text(
                text = "Next: ${LedgerBackupManager.formatTimestamp(nextRunMillis)}",
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextSecondary,
                modifier = statusModifier.testTag("${testTagPrefix}_next")
            )
        }
        status.lastMessage?.let { message ->
            Text(
                text = "Last: ${LedgerBackupManager.formatTimestamp(status.lastAttemptMillis)} · $message",
                style = MaterialTheme.typography.labelSmall,
                color = if (status.needsAttention) LedgerCoral else LedgerTextMuted,
                modifier = statusModifier.testTag("${testTagPrefix}_last")
            )
        }
    }
}

@Composable
private fun SettingLine(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon, accent)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = LedgerTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = LedgerTextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
private fun IconBadge(icon: ImageVector, accent: Color) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
    }
}
