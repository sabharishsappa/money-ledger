package com.example.ui.screens

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.ui.components.LedgerHaptics
import com.example.util.LedgerWorkbookUtil
import kotlinx.coroutines.flow.first
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AccountNature
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.LocalLedgerDatabase
import com.example.data.LocalRoomLedgerRepository
import com.example.data.MainTab
import com.example.data.RepeatFrequency
import com.example.data.TransactionType
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerNavBar
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.pressScale
import com.example.util.AppLockManager
import com.example.util.IncomeExpenseExcelUtil
import com.example.util.IncomeExpenseUploadPreview
import com.example.util.LedgerExcelExporter
import com.example.util.LedgerExcelImporter
import com.example.util.LedgerImportPreview
import com.example.util.LedgerMasterExcelUtil
import com.example.util.LedgerMasterUploadPreview
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import com.example.viewmodel.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface ActiveOverlay {
    data object None : ActiveOverlay
    data class AddEditTx(
        val existing: LedgerTransaction?,
        val draftTransaction: LedgerTransaction? = null,
        val draftNonce: Long = 0L,
        val prefillType: TransactionType? = null,
        val prefillCategoryId: String? = null,
        val prefillSubcategory: String? = null,
        val prefillRepeatFrequency: String? = null,
        val prefillAccountId: String? = null,
        /** Where Back / Save returns to (e.g. the account statement it was opened from). */
        val returnTo: ActiveOverlay = ActiveOverlay.None
    ) : ActiveOverlay
    data class AccountDetail(val accountId: String) : ActiveOverlay
    data class Configuration(val route: ConfigRoute) : ActiveOverlay
}

private const val LOCAL_TESTING_USER_ID = "local_device_user"

@Composable
fun AppNavigation() {
    LocalLedgerShell(currentUserId = LOCAL_TESTING_USER_ID)
}

@Composable
private fun LocalLedgerShell(
    currentUserId: String
) {
    val viewModel: LedgerViewModel = viewModel(
        key = "local_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dataSource = LocalRoomLedgerRepository(
                    LocalLedgerDatabase.getInstance(app).ledgerDao()
                )
                LedgerViewModel(dataSource, currentUserId)
            }
        }
    )

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var appLockEnabled by remember { mutableStateOf(AppLockManager.isAppLockEnabled(context)) }
    var isAppLocked by remember { mutableStateOf(appLockEnabled) }
    var lastBackgroundElapsed by remember { mutableLongStateOf(0L) }

    DisposableEffect(lifecycleOwner, appLockEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (appLockEnabled) {
                        lastBackgroundElapsed = SystemClock.elapsedRealtime()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (appLockEnabled && lastBackgroundElapsed > 0L) {
                        val elapsedMs = SystemClock.elapsedRealtime() - lastBackgroundElapsed
                        val requiredDelayMs = AppLockManager.autoLockDelaySeconds(context) * 1000L
                        if (elapsedMs >= requiredDelayMs) {
                            isAppLocked = true
                        }
                    }
                    lastBackgroundElapsed = 0L
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var activeTab by remember { mutableStateOf(MainTab.TRANSACTIONS) }
    var overlay by remember { mutableStateOf<ActiveOverlay>(ActiveOverlay.None) }
    var exportDialogBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var pendingSaveBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var importDialogBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var pendingImportBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var importPreviewState by remember { mutableStateOf<Pair<LedgerDataBundle, LedgerImportPreview>?>(null) }
    var isImporting by remember { mutableStateOf(false) }

    var ledgerUploadDialogBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var pendingLedgerTemplateBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var pendingLedgerUploadBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var ledgerUploadPreviewState by remember { mutableStateOf<Pair<LedgerDataBundle, LedgerMasterUploadPreview>?>(null) }
    var isUploadingLedgers by remember { mutableStateOf(false) }

    var incomeExpenseUploadDialogBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var pendingIncomeExpenseTemplateBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var pendingIncomeExpenseUploadBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var incomeExpenseUploadPreviewState by remember { mutableStateOf<Pair<LedgerDataBundle, IncomeExpenseUploadPreview>?>(null) }
    var isUploadingIncomeExpense by remember { mutableStateOf(false) }

    var createCategoryLedgerDialogState by remember { mutableStateOf<Pair<CategoryType, String?>?>(null) }

    val createExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerExcelExporter.XLSX_MIME_TYPE)
    ) { uri ->
        val targetBundle = pendingSaveBundle
        pendingSaveBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            LedgerExcelExporter.writeXlsx(targetBundle, out)
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (ok) "Excel report (.xlsx) saved" else "Failed to save Excel file"
                )
            }
        }
    }

    val createTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerExcelExporter.XLSX_MIME_TYPE)
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            LedgerExcelExporter.writeBlankTemplateXlsx(out)
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (ok) "Blank Excel template (.xlsx) saved" else "Failed to save template file"
                )
            }
        }
    }

    val createLedgerTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerExcelExporter.XLSX_MIME_TYPE)
    ) { uri ->
        val targetBundle = pendingLedgerTemplateBundle
        pendingLedgerTemplateBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            LedgerMasterExcelUtil.writeLedgerTemplateXlsx(targetBundle, out)
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (ok) "Ledgers template (.xlsx) saved" else "Failed to save ledgers template"
                )
            }
        }
    }

    val openImportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetBundle = pendingImportBundle
        pendingImportBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val displayName = resolveDocumentDisplayName(context, uri)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            LedgerExcelImporter.parseStream(stream, displayName, targetBundle).getOrThrow()
                        } ?: error("Unable to read the selected file.")
                    }
                }
                result.onSuccess { preview ->
                    importPreviewState = targetBundle to preview
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(
                        err.localizedMessage ?: "Could not parse the selected Excel file"
                    )
                }
            }
        }
    }

    val openLedgerUploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetBundle = pendingLedgerUploadBundle
        pendingLedgerUploadBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val displayName = resolveDocumentDisplayName(context, uri)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            LedgerMasterExcelUtil.parseStream(stream, displayName, targetBundle).getOrThrow()
                        } ?: error("Unable to read the selected file.")
                    }
                }
                result.onSuccess { preview ->
                    ledgerUploadPreviewState = targetBundle to preview
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(
                        err.localizedMessage ?: "Could not parse the selected ledgers file"
                    )
                }
            }
        }
    }

    val createIncomeExpenseTemplateLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerExcelExporter.XLSX_MIME_TYPE)
    ) { uri ->
        val targetBundle = pendingIncomeExpenseTemplateBundle
        pendingIncomeExpenseTemplateBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            IncomeExpenseExcelUtil.writeTemplateXlsx(targetBundle, out)
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (ok) "Income/Expense template (.xlsx) saved" else "Failed to save income/expense template"
                )
            }
        }
    }

    val openIncomeExpenseUploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetBundle = pendingIncomeExpenseUploadBundle
        pendingIncomeExpenseUploadBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val displayName = resolveDocumentDisplayName(context, uri)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            IncomeExpenseExcelUtil.parseStream(stream, displayName, targetBundle).getOrThrow()
                        } ?: error("Unable to read the selected file.")
                    }
                }
                result.onSuccess { preview ->
                    incomeExpenseUploadPreviewState = targetBundle to preview
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(
                        err.localizedMessage ?: "Could not parse the selected income/expense file"
                    )
                }
            }
        }
    }

    // ----- Mass export / import (one Excel file with Transactions, Ledgers, Income & Expense sheets) -----
    var pendingMassExportBundle by remember { mutableStateOf<LedgerDataBundle?>(null) }
    var massImportPlan by remember { mutableStateOf<MassImportPlan?>(null) }
    var isMassImporting by remember { mutableStateOf(false) }

    val massExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerExcelExporter.XLSX_MIME_TYPE)
    ) { uri ->
        val targetBundle = pendingMassExportBundle
        pendingMassExportBundle = null
        if (uri != null && targetBundle != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            LedgerWorkbookUtil.writeWorkbook(targetBundle, out)
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (ok) "Full export saved (Transactions, Ledgers, Income & Expense)" else "Failed to save the export file"
                )
            }
        }
    }

    val massImportOpenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val currentBundle = (viewModel.uiState.value as? UiState.Success)?.data
        if (uri != null && currentBundle != null) {
            scope.launch {
                val displayName = resolveDocumentDisplayName(context, uri)
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Unable to read the selected file.")
                        val split = LedgerWorkbookUtil.splitWorkbook(bytes)
                        if (split.isEmpty) {
                            error("No Transactions, Ledgers or Income & Expense sheet found in this file.")
                        }
                        buildMassImportPlan(displayName, split, currentBundle)
                    }
                }
                result.onSuccess { plan -> massImportPlan = plan }
                    .onFailure { err ->
                        snackbarHostState.showSnackbar(err.localizedMessage ?: "Could not read the selected file")
                    }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    fun shareExcel(bundle: LedgerDataBundle) {
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, LedgerExcelExporter.defaultFileName())
                    file.outputStream().use { out ->
                        LedgerExcelExporter.writeXlsx(bundle, out)
                    }
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                }.getOrNull()
            }
            if (uri != null) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = LedgerExcelExporter.XLSX_MIME_TYPE
                    putExtra(Intent.EXTRA_SUBJECT, "Money Ledger Excel Report")
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Excel Report (.xlsx)"))
            } else {
                snackbarHostState.showSnackbar("Failed to generate Excel file")
            }
        }
    }

    fun shareCsv(bundle: LedgerDataBundle) {
        val csv = viewModel.buildCsvExport(bundle)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, "Money Ledger Export")
            putExtra(Intent.EXTRA_TEXT, csv)
        }
        context.startActivity(Intent.createChooser(intent, "Share Ledger CSV"))
    }

    if (appLockEnabled && isAppLocked) {
        PinLockGateScreen(
            onUnlocked = {
                isAppLocked = false
                lastBackgroundElapsed = 0L
            }
        )
        return
    }

    when (val state = uiState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LedgerBackground),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = LedgerCoral)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Loading your ledger...", color = LedgerTextSecondary)
                }
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LedgerBackground)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Unable to load ledger",
                        style = MaterialTheme.typography.titleLarge,
                        color = LedgerTextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = LedgerTextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        is UiState.Success -> {
            val bundle = state.data

            AnimatedContent(
                targetState = overlay,
                transitionSpec = {
                    val enteringOverlay = initialState == ActiveOverlay.None && targetState != ActiveOverlay.None
                    val exitingOverlay = initialState != ActiveOverlay.None && targetState == ActiveOverlay.None
                    LedgerMotion.overlayTransform(entering = enteringOverlay, exiting = exitingOverlay)
                },
                label = "overlay_transition"
            ) { currentOverlay ->
                when (currentOverlay) {
                    is ActiveOverlay.AddEditTx -> {
                    AddEditTransactionScreen(
                        bundle = bundle,
                        existing = currentOverlay.existing,
                        draft = currentOverlay.draftTransaction,
                        draftKey = currentOverlay.draftNonce,
                        prefillType = currentOverlay.prefillType,
                        prefillCategoryId = currentOverlay.prefillCategoryId,
                        prefillSubcategory = currentOverlay.prefillSubcategory,
                        prefillRepeatFrequency = currentOverlay.prefillRepeatFrequency,
                        prefillAccountId = currentOverlay.prefillAccountId,
                        onBack = { overlay = currentOverlay.returnTo },
                        onSave = { existingId, tx, keepOpen ->
                            viewModel.saveTransaction(existingId, tx) { ok ->
                                if (ok && !keepOpen) {
                                    overlay = currentOverlay.returnTo
                                }
                            }
                        },
                        onCopy = { copiedTx ->
                            overlay = ActiveOverlay.AddEditTx(
                                existing = null,
                                draftTransaction = copiedTx,
                                draftNonce = System.nanoTime(),
                                returnTo = currentOverlay.returnTo
                            )
                        },
                        onDelete = { id ->
                            if (id.isNotBlank()) {
                                viewModel.deleteTransaction(id) { ok ->
                                    if (ok) overlay = currentOverlay.returnTo
                                }
                            } else {
                                overlay = currentOverlay.returnTo
                            }
                        },
                        onManageAccounts = {
                            overlay = ActiveOverlay.Configuration(ConfigRoute.ACCOUNTS_SETTING)
                        },
                        onManageCategories = { catType ->
                            overlay = ActiveOverlay.Configuration(
                                if (catType == CategoryType.INCOME) ConfigRoute.INCOME_CATEGORIES
                                else ConfigRoute.EXPENSE_CATEGORIES
                            )
                        },
                        onCreateCategoryLedger = { catId, ledgerName, onCreated ->
                            viewModel.addCategoryLedger(bundle, catId, ledgerName, onCreated)
                        }
                    )
                }

                is ActiveOverlay.AccountDetail -> {
                    AccountDetailScreen(
                        accountId = currentOverlay.accountId,
                        bundle = bundle,
                        viewModel = viewModel,
                        onBack = { overlay = ActiveOverlay.None },
                        onEditTransaction = { tx ->
                            overlay = ActiveOverlay.AddEditTx(tx, returnTo = currentOverlay)
                        },
                        onAddTransaction = {
                            overlay = ActiveOverlay.AddEditTx(
                                existing = null,
                                prefillAccountId = currentOverlay.accountId,
                                returnTo = currentOverlay
                            )
                        }
                    )
                }

                is ActiveOverlay.Configuration -> {
                    ConfigurationHostScreen(
                        initialRoute = currentOverlay.route,
                        bundle = bundle,
                        viewModel = viewModel,
                        appLockEnabled = appLockEnabled,
                        onAppLockStateChanged = { enabled, message ->
                            appLockEnabled = enabled
                            if (!enabled) {
                                isAppLocked = false
                                lastBackgroundElapsed = 0L
                            }
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onLockNow = {
                            overlay = ActiveOverlay.None
                            if (appLockEnabled) {
                                isAppLocked = true
                            }
                        },
                        onBackToMain = { overlay = ActiveOverlay.None },
                        onEditTransaction = { tx ->
                            overlay = ActiveOverlay.AddEditTx(tx)
                        },
                        onAddRecurringTransaction = {
                            overlay = ActiveOverlay.AddEditTx(
                                existing = null,
                                prefillRepeatFrequency = RepeatFrequency.MONTHLY.name
                            )
                        },
                        onExportExcel = {
                            exportDialogBundle = bundle
                        },
                        onNotify = { msg ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                            }
                        },
                        onMassUploadLedgers = {
                            ledgerUploadDialogBundle = bundle
                        },
                        onUploadIncomeExpense = {
                            incomeExpenseUploadDialogBundle = bundle
                        },
                        onCreateCategoryLedger = { catType, catId ->
                            createCategoryLedgerDialogState = catType to catId
                        },
                        onPostEntryForCategoryLedger = { catType, catId, ledgerName ->
                            overlay = ActiveOverlay.AddEditTx(
                                existing = null,
                                prefillType = if (catType == CategoryType.INCOME) {
                                    TransactionType.INCOME
                                } else {
                                    TransactionType.EXPENSE
                                },
                                prefillCategoryId = catId,
                                prefillSubcategory = ledgerName
                            )
                        }
                    )
                }

                ActiveOverlay.None -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(LedgerBackground)) {
                        val useRail = maxWidth >= 680.dp

                        if (useRail) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                            ) {
                                NavigationRail(
                                    containerColor = LedgerNavBar,
                                    modifier = Modifier.fillMaxHeight()
                                ) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    MainTab.entries.forEach { tab ->
                                        val selected = activeTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { activeTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = tabIcon(tab, selected),
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label, fontSize = 11.sp) },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = LedgerCoral,
                                                selectedTextColor = LedgerCoral,
                                                unselectedIconColor = LedgerTextMuted,
                                                unselectedTextColor = LedgerTextMuted,
                                                indicatorColor = LedgerCoral.copy(alpha = 0.14f)
                                            )
                                        )
                                    }
                                }
                                Scaffold(
                                    containerColor = LedgerBackground,
                                    snackbarHost = { SnackbarHost(snackbarHostState) },
                                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                                    modifier = Modifier.weight(1f)
                                ) { innerPadding ->
                                    MainTabContent(
                                        activeTab = activeTab,
                                        bundle = bundle,
                                        filterState = filterState,
                                        viewModel = viewModel,
                                        appLockEnabled = appLockEnabled,
                                        onAddTransaction = { overlay = ActiveOverlay.AddEditTx(null) },
                                        onEditTransaction = { tx -> overlay = ActiveOverlay.AddEditTx(tx) },
                                        onSelectAccount = { acc -> overlay = ActiveOverlay.AccountDetail(acc.id) },
                                        onOpenConfig = { route -> overlay = ActiveOverlay.Configuration(route) },
                                        onExportCsv = { exportDialogBundle = bundle },
                                        onImportExcel = { importDialogBundle = bundle },
                                        onMassUploadLedgers = { ledgerUploadDialogBundle = bundle },
                                        onUploadIncomeExpense = { incomeExpenseUploadDialogBundle = bundle },
                                        onCreateCategoryLedger = { createCategoryLedgerDialogState = CategoryType.EXPENSE to null },
                                        onMassExport = {
                                            pendingMassExportBundle = bundle
                                            massExportLauncher.launch(LedgerWorkbookUtil.defaultFileName())
                                        },
                                        onMassImport = {
                                            massImportOpenLauncher.launch(arrayOf("*/*"))
                                        },
                                        modifier = Modifier.padding(innerPadding)
                                    )
                                }
                            }
                        } else {
                            Scaffold(
                                containerColor = LedgerBackground,
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                contentWindowInsets = WindowInsets.statusBars,
                                bottomBar = {
                                    LedgerBottomBar(
                                        activeTab = activeTab,
                                        onSelectTab = { activeTab = it }
                                    )
                                }
                            ) { innerPadding ->
                                MainTabContent(
                                    activeTab = activeTab,
                                    bundle = bundle,
                                    filterState = filterState,
                                    viewModel = viewModel,
                                    appLockEnabled = appLockEnabled,
                                    onAddTransaction = { overlay = ActiveOverlay.AddEditTx(null) },
                                    onEditTransaction = { tx -> overlay = ActiveOverlay.AddEditTx(tx) },
                                    onSelectAccount = { acc -> overlay = ActiveOverlay.AccountDetail(acc.id) },
                                    onOpenConfig = { route -> overlay = ActiveOverlay.Configuration(route) },
                                    onExportCsv = { exportDialogBundle = bundle },
                                    onImportExcel = { importDialogBundle = bundle },
                                    onMassUploadLedgers = { ledgerUploadDialogBundle = bundle },
                                    onUploadIncomeExpense = { incomeExpenseUploadDialogBundle = bundle },
                                    onCreateCategoryLedger = { createCategoryLedgerDialogState = CategoryType.EXPENSE to null },
                                    onMassExport = {
                                        pendingMassExportBundle = bundle
                                        massExportLauncher.launch(LedgerWorkbookUtil.defaultFileName())
                                    },
                                    onMassImport = {
                                        massImportOpenLauncher.launch(arrayOf("*/*"))
                                    },
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                        }
                    }
                }
            }
            }

            exportDialogBundle?.let { targetBundle ->
                val rowCount = remember(targetBundle.transactions) {
                    LedgerExcelExporter.buildExportRows(targetBundle).size
                }
                AlertDialog(
                    onDismissRequest = { exportDialogBundle = null },
                    containerColor = LedgerSurface,
                    title = {
                        Text(
                            text = "Export to Excel (.xlsx)",
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "${targetBundle.transactions.size} entries ($rowCount rows) will be exported (From Account = Credit, To Account = Debit).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LedgerTextSecondary
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Columns: Date of Transaction • Type • From Account • From Tag • To Account • To Tag • Note 1 • Note 2 • Description • Amount • Fee • Repeat • Favorite",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextPrimary
                                    )
                                    Text(
                                        text = "• Expense: From Account (From Tag) → To Account = Expense Ledger (To Tag)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Income: From Account = Income Ledger (From Tag) → To Account (To Tag)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Transfer: From Account (From Tag) → To Account (To Tag) + Fee",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = {
                                    exportDialogBundle = null
                                    pendingSaveBundle = targetBundle
                                    createExcelLauncher.launch(LedgerExcelExporter.defaultFileName())
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LedgerCoral,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("export_save_excel_button")
                            ) {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save Excel File (.xlsx)", fontWeight = FontWeight.Medium)
                            }
                            OutlinedButton(
                                onClick = {
                                    exportDialogBundle = null
                                    shareExcel(targetBundle)
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("export_share_excel_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Share Excel File (.xlsx)", fontWeight = FontWeight.Medium)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                exportDialogBundle = null
                                shareCsv(targetBundle)
                            },
                            modifier = Modifier.testTag("export_share_csv_button")
                        ) {
                            Text("Share CSV", color = LedgerTextSecondary)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { exportDialogBundle = null }) {
                            Text("Cancel", color = LedgerTextMuted)
                        }
                    }
                )
            }

            importDialogBundle?.let { targetBundle ->
                AlertDialog(
                    onDismissRequest = { importDialogBundle = null },
                    containerColor = LedgerSurface,
                    title = {
                        Text(
                            text = "Import from Excel (.xlsx)",
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Select an Excel (.xlsx) or CSV file in the export format (1 row per transaction: From Account = Credit, To Account = Debit).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LedgerTextSecondary
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Columns: Date of Transaction • Type • From Account • From Tag • To Account • To Tag • Note 1 • Note 2 • Description • Amount • Fee • Repeat • Favorite",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextPrimary
                                    )
                                    Text(
                                        text = "• Blank template also includes a Field Guide sheet with examples",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Supports Type, From/To Tags, Note 1 & 2, Fee, Repeat rules, and Favorite",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Older 7-column and 9-column files remain fully compatible",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = {
                                    importDialogBundle = null
                                    pendingImportBundle = targetBundle
                                    openImportFileLauncher.launch(arrayOf("*/*"))
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LedgerCoral,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("import_choose_excel_button")
                            ) {
                                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Choose Excel / CSV File", fontWeight = FontWeight.Medium)
                            }
                            OutlinedButton(
                                onClick = {
                                    importDialogBundle = null
                                    createTemplateLauncher.launch(LedgerExcelExporter.templateFileName())
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("import_save_template_button")
                            ) {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save Blank Template (.xlsx)", fontWeight = FontWeight.Medium)
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { importDialogBundle = null }) {
                            Text("Cancel", color = LedgerTextMuted)
                        }
                    }
                )
            }

            importPreviewState?.let { (targetBundle, preview) ->
                AlertDialog(
                    onDismissRequest = { if (!isImporting) importPreviewState = null },
                    containerColor = LedgerSurface,
                    title = {
                        Text(
                            text = "Confirm Excel Import",
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "File: ${preview.fileName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerTextMuted
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "${preview.transactions.size} entries ready to import",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = LedgerGreen,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${preview.expenseCount} Expenses • ${preview.incomeCount} Income • ${preview.transferCount} Transfers",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LedgerTextSecondary
                                    )
                                }
                            }

                            if (preview.newAccountNames.isNotEmpty() ||
                                preview.newExpenseCategoryNames.isNotEmpty() ||
                                preview.newIncomeCategoryNames.isNotEmpty()
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LedgerSurfaceElevated,
                                    border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Will auto-create missing ledgers:",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LedgerBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (preview.newAccountNames.isNotEmpty()) {
                                            Text(
                                                text = "Accounts: ${preview.newAccountNames.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextSecondary
                                            )
                                        }
                                        if (preview.newExpenseCategoryNames.isNotEmpty()) {
                                            Text(
                                                text = "Expense Categories: ${preview.newExpenseCategoryNames.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextSecondary
                                            )
                                        }
                                        if (preview.newIncomeCategoryNames.isNotEmpty()) {
                                            Text(
                                                text = "Income Categories: ${preview.newIncomeCategoryNames.joinToString(", ")}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            if (preview.warnings.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LedgerSurfaceElevated,
                                    border = BorderStroke(1.dp, LedgerAmber.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${preview.warnings.size} row warning(s) skipped:",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LedgerAmber,
                                            fontWeight = FontWeight.Medium
                                        )
                                        preview.warnings.take(8).forEach { w ->
                                            Text(
                                                text = "• $w",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextMuted
                                            )
                                        }
                                        if (preview.warnings.size > 8) {
                                            Text(
                                                text = "+ ${preview.warnings.size - 8} more warning(s)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (!isImporting) {
                                    isImporting = true
                                    viewModel.importExcelTransactions(targetBundle, preview) {
                                        isImporting = false
                                        importPreviewState = null
                                    }
                                }
                            },
                            enabled = !isImporting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LedgerCoral,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("import_confirm_button")
                        ) {
                            if (isImporting) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Importing...")
                            } else {
                                Text("Import ${preview.transactions.size} Entries")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { if (!isImporting) importPreviewState = null },
                            enabled = !isImporting
                        ) {
                            Text("Cancel", color = LedgerTextMuted)
                        }
                    }
                )
            }

            ledgerUploadDialogBundle?.let { targetBundle ->
                AlertDialog(
                    onDismissRequest = { ledgerUploadDialogBundle = null },
                    containerColor = LedgerSurface,
                    title = {
                        Text(
                            text = "Mass Upload Ledgers",
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Upload an Excel (.xlsx) or CSV file to bulk-create ledgers with their groups and opening balances.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = LedgerTextSecondary
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Columns: Ledger Name • Main Group • Sub Group • Opening Balance • Include in Net Worth",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "• Main Group (e.g. Assets, Liabilities, Expenses, Income) is optional",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Sub Group (e.g. Bank Accounts, Cash, Credit Cards, Loans, or new) → creates Account ledger",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Existing Expense / Income Category in Sub Group → creates Expense/Income Ledger under it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                    Text(
                                        text = "• Opening Balance & Include in Net Worth are optional",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Button(
                                onClick = {
                                    ledgerUploadDialogBundle = null
                                    pendingLedgerUploadBundle = targetBundle
                                    openLedgerUploadLauncher.launch(arrayOf("*/*"))
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = LedgerCoral,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("mass_upload_choose_file_button")
                            ) {
                                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Choose Excel / CSV File", fontWeight = FontWeight.Medium)
                            }
                            OutlinedButton(
                                onClick = {
                                    ledgerUploadDialogBundle = null
                                    pendingLedgerTemplateBundle = targetBundle
                                    createLedgerTemplateLauncher.launch(LedgerMasterExcelUtil.templateFileName())
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.7f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerBlue),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("mass_upload_save_template_button")
                            ) {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save Blank Template (.xlsx)", fontWeight = FontWeight.Medium)
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { ledgerUploadDialogBundle = null }) {
                            Text("Cancel", color = LedgerTextMuted)
                        }
                    }
                )
            }

            ledgerUploadPreviewState?.let { (targetBundle, preview) ->
                var groupNatureOverrides by remember(preview) {
                    mutableStateOf(preview.newGroups.associate { it.name to it.inferredNature })
                }

                AlertDialog(
                    onDismissRequest = { if (!isUploadingLedgers) ledgerUploadPreviewState = null },
                    containerColor = LedgerSurface,
                    title = {
                        Text(
                            text = "Confirm Mass Upload",
                            color = LedgerTextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 380.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "File: ${preview.fileName}",
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerTextMuted
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "${preview.items.size} ledger(s) ready to upload",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = LedgerGreen,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${preview.accountCount} Accounts • ${preview.expenseCategoryCount} Expense Cat. • ${preview.incomeCategoryCount} Income Cat.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LedgerTextSecondary
                                    )
                                }
                            }

                            // New groups with Asset / Liability toggle
                            if (preview.newGroups.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LedgerSurfaceElevated,
                                    border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "New groups to create (tap to set Asset / Liability):",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LedgerBlue,
                                            fontWeight = FontWeight.Medium
                                        )
                                        preview.newGroups.forEach { proposal ->
                                            val selectedNature = groupNatureOverrides[proposal.name] ?: proposal.inferredNature
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = proposal.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = LedgerTextPrimary,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    AccountNature.entries.forEach { opt ->
                                                        val active = selectedNature == opt
                                                        val tint = if (opt == AccountNature.ASSET) LedgerBlue else LedgerCoral
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = if (active) tint.copy(alpha = 0.22f) else LedgerSurface,
                                                            border = BorderStroke(1.dp, if (active) tint else LedgerBorder),
                                                            modifier = Modifier.clickable {
                                                                groupNatureOverrides = groupNatureOverrides + (proposal.name to opt)
                                                            }
                                                        ) {
                                                            Text(
                                                                text = if (opt == AccountNature.ASSET) "Asset" else "Liab.",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = if (active) tint else LedgerTextMuted,
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Sample preview of ledgers to be uploaded
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Preview:",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LedgerTextSecondary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    preview.items.take(8).forEach { row ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = row.ledgerName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextPrimary,
                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                            )
                                            Text(
                                                text = row.groupName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextMuted
                                            )
                                        }
                                    }
                                    if (preview.items.size > 8) {
                                        Text(
                                            text = "+ ${preview.items.size - 8} more ledger(s)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LedgerTextMuted
                                        )
                                    }
                                }
                            }

                            if (preview.duplicateNames.isNotEmpty()) {
                                Text(
                                    text = "${preview.duplicateNames.size} existing ledger(s) skipped (already in your ledger).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextMuted
                                )
                            }

                            if (preview.warnings.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = LedgerSurfaceElevated,
                                    border = BorderStroke(1.dp, LedgerAmber.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${preview.warnings.size} row warning(s) skipped:",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = LedgerAmber,
                                            fontWeight = FontWeight.Medium
                                        )
                                        preview.warnings.take(6).forEach { w ->
                                            Text(
                                                text = "• $w",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (!isUploadingLedgers) {
                                    isUploadingLedgers = true
                                    viewModel.massUploadLedgers(
                                        bundle = targetBundle,
                                        preview = preview,
                                        groupNatureOverrides = groupNatureOverrides
                                    ) {
                                        isUploadingLedgers = false
                                        ledgerUploadPreviewState = null
                                    }
                                }
                            },
                            enabled = !isUploadingLedgers,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LedgerCoral,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("mass_upload_confirm_button")
                        ) {
                            if (isUploadingLedgers) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Uploading...")
                            } else {
                                Text("Upload ${preview.items.size} Ledgers")
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = { if (!isUploadingLedgers) ledgerUploadPreviewState = null },
                            enabled = !isUploadingLedgers
                        ) {
                            Text("Cancel", color = LedgerTextMuted)
                        }
                    }
                )
            }

            incomeExpenseUploadDialogBundle?.let { targetBundle ->
                UploadIncomeExpenseDialog(
                    onDismiss = { incomeExpenseUploadDialogBundle = null },
                    onChooseFile = {
                        incomeExpenseUploadDialogBundle = null
                        pendingIncomeExpenseUploadBundle = targetBundle
                        openIncomeExpenseUploadLauncher.launch(arrayOf("*/*"))
                    },
                    onSaveTemplate = {
                        incomeExpenseUploadDialogBundle = null
                        pendingIncomeExpenseTemplateBundle = targetBundle
                        createIncomeExpenseTemplateLauncher.launch(IncomeExpenseExcelUtil.templateFileName())
                    }
                )
            }

            incomeExpenseUploadPreviewState?.let { (targetBundle, preview) ->
                ConfirmIncomeExpenseUploadDialog(
                    preview = preview,
                    isUploading = isUploadingIncomeExpense,
                    onDismiss = { incomeExpenseUploadPreviewState = null },
                    onConfirm = {
                        if (!isUploadingIncomeExpense) {
                            isUploadingIncomeExpense = true
                            viewModel.uploadIncomeExpenseCategories(
                                bundle = targetBundle,
                                preview = preview
                            ) {
                                isUploadingIncomeExpense = false
                                incomeExpenseUploadPreviewState = null
                            }
                        }
                    }
                )
            }

            massImportPlan?.let { plan ->
                AlertDialog(
                    onDismissRequest = { if (!isMassImporting) massImportPlan = null },
                    containerColor = LedgerSurface,
                    title = { Text("Mass Import", color = LedgerTextPrimary) },
                    text = {
                        Column {
                            Text(plan.fileName, style = MaterialTheme.typography.labelSmall, color = LedgerTextMuted)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Ledgers sheet: ${plan.ledgerCount} new ledgers", color = LedgerTextPrimary)
                            Text("Income & Expense sheet: ${plan.incomeExpenseCount} new categories / ledgers", color = LedgerTextPrimary)
                            Text("Transactions sheet: ${plan.transactionCount} entries", color = LedgerTextPrimary)
                            if (plan.duplicateCount > 0) {
                                Text(
                                    "${plan.duplicateCount} entries already in the app will be skipped.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LedgerTextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Ledgers and categories are added first, then transactions. Existing items are kept.",
                                style = MaterialTheme.typography.bodySmall,
                                color = LedgerTextMuted
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            enabled = !isMassImporting,
                            onClick = {
                                isMassImporting = true
                                scope.launch {
                                    val message = runMassImport(viewModel, plan)
                                    isMassImporting = false
                                    massImportPlan = null
                                    snackbarHostState.showSnackbar(message)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = LedgerGreen)
                        ) {
                            Text(if (isMassImporting) "Importing…" else "Import", color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(enabled = !isMassImporting, onClick = { massImportPlan = null }) {
                            Text("Cancel", color = LedgerTextSecondary)
                        }
                    }
                )
            }

            createCategoryLedgerDialogState?.let { (initialType, initialCatId) ->
                CreateCategoryLedgerDialog(
                    bundle = bundle,
                    initialType = initialType,
                    initialCategoryId = initialCatId,
                    lockType = false,
                    onDismiss = { createCategoryLedgerDialogState = null },
                    onConfirm = { targetCatId, ledgerName ->
                        createCategoryLedgerDialogState = null
                        viewModel.addCategoryLedger(bundle, targetCatId, ledgerName)
                    }
                )
            }
        }
    }
}

private fun resolveDocumentDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Selected file"
}

@Composable
private fun MainTabContent(
    activeTab: MainTab,
    bundle: LedgerDataBundle,
    filterState: com.example.viewmodel.FilterState,
    viewModel: LedgerViewModel,
    appLockEnabled: Boolean,
    onAddTransaction: () -> Unit,
    onEditTransaction: (LedgerTransaction) -> Unit,
    onSelectAccount: (com.example.data.Account) -> Unit,
    onOpenConfig: (ConfigRoute) -> Unit,
    onExportCsv: () -> Unit,
    onImportExcel: () -> Unit,
    onMassUploadLedgers: () -> Unit,
    onUploadIncomeExpense: () -> Unit,
    onCreateCategoryLedger: () -> Unit,
    onMassExport: () -> Unit = {},
    onMassImport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Keeps each tab's scroll position and expanded groups when switching between tabs.
    val tabStateHolder = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = activeTab,
        transitionSpec = {
            LedgerMotion.tabSwitchTransform(forward = targetState.ordinal >= initialState.ordinal)
        },
        modifier = modifier,
        label = "main_tab_transition"
    ) { tab ->
      tabStateHolder.SaveableStateProvider(key = "main_tab_${tab.name}") {
        when (tab) {
            MainTab.TRANSACTIONS -> TransactionsScreen(
                bundle = bundle,
                filter = filterState,
                viewModel = viewModel,
                onAddTransaction = onAddTransaction,
                onEditTransaction = onEditTransaction,
                modifier = Modifier.fillMaxSize()
            )

            MainTab.ACCOUNTS -> AccountsScreen(
                bundle = bundle,
                viewModel = viewModel,
                onSelectAccount = onSelectAccount,
                onOpenAccountsSetting = { onOpenConfig(ConfigRoute.ACCOUNTS_SETTING) },
                onMassUploadLedgers = onMassUploadLedgers,
                onCreateCategoryLedger = onCreateCategoryLedger,
                modifier = Modifier.fillMaxSize()
            )

            MainTab.REPORTS -> ReportsScreen(
                bundle = bundle,
                filter = filterState,
                viewModel = viewModel,
                onSelectAccount = onSelectAccount,
                onEditTransaction = onEditTransaction,
                modifier = Modifier.fillMaxSize()
            )

            MainTab.MORE -> MoreScreen(
                bundle = bundle,
                appLockEnabled = appLockEnabled,
                onOpenConfiguration = { onOpenConfig(ConfigRoute.ROOT) },
                onOpenAppLock = { onOpenConfig(ConfigRoute.APP_LOCK) },
                onOpenAppearance = { onOpenConfig(ConfigRoute.APPEARANCE) },
                onOpenBackupRestore = { onOpenConfig(ConfigRoute.BACKUP_RESTORE) },
                onExportCsv = onExportCsv,
                onImportExcel = onImportExcel,
                onMassUploadLedgers = onMassUploadLedgers,
                onUploadIncomeExpense = onUploadIncomeExpense,
                onOpenBudgets = { onOpenConfig(ConfigRoute.BUDGET_SETTING) },
                onMassExport = onMassExport,
                onMassImport = onMassImport,
                modifier = Modifier.fillMaxSize()
            )
        }
      }
    }
}

@Composable
private fun LedgerBottomBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(LedgerNavBar)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        HorizontalDivider(color = LedgerDivider.copy(alpha = 0.68f), thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val haptics = LocalHapticFeedback.current
            MainTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val tint by animateColorAsState(
                    targetValue = if (selected) LedgerCoral else LedgerTextMuted,
                    animationSpec = LedgerMotion.microTween(120),
                    label = "bottom_bar_tint_${tab.name}"
                )
                val pillWidth by animateDpAsState(
                    targetValue = if (selected) 50.dp else 0.dp,
                    animationSpec = LedgerMotion.quickSpring(),
                    label = "bottom_bar_pill_${tab.name}"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.05f else 1.0f,
                    animationSpec = LedgerMotion.quickSpring(),
                    label = "bottom_bar_scale_${tab.name}"
                )

                val interactionSource = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pressScale(interactionSource, pressedScale = 0.94f)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current
                        ) {
                            if (!selected) LedgerHaptics.tick(haptics)
                            onSelectTab(tab)
                        }
                        .testTag("bottom_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier.height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pillWidth > 1.dp) {
                            Box(
                                modifier = Modifier
                                    .width(pillWidth)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(LedgerCoral.copy(alpha = 0.13f))
                            )
                        }
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = tab.label,
                            tint = tint,
                            modifier = Modifier
                                .size(21.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = tint,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: MainTab, selected: Boolean) = when (tab) {
    MainTab.TRANSACTIONS -> if (selected) Icons.Filled.Book else Icons.Outlined.Book
    MainTab.ACCOUNTS -> if (selected) Icons.Filled.AccountBalanceWallet else Icons.Outlined.AccountBalanceWallet
    MainTab.REPORTS -> if (selected) Icons.Filled.Assessment else Icons.Outlined.Assessment
    MainTab.MORE -> if (selected) Icons.Filled.MoreHoriz else Icons.Outlined.MoreHoriz
}


private data class MassImportPlan(
    val fileName: String,
    val split: LedgerWorkbookUtil.SplitWorkbook,
    val ledgerCount: Int,
    val incomeExpenseCount: Int,
    val transactionCount: Int,
    val duplicateCount: Int
)

private fun dedupeTransactions(preview: LedgerImportPreview, bundle: LedgerDataBundle): Pair<LedgerImportPreview, Int> {
    val byDay = bundle.transactions.groupBy { it.epochDay }
    val kept = preview.transactions.filterNot { t ->
        LedgerWorkbookUtil.isLikelyDuplicate(
            type = t.type,
            epochDay = t.epochDay,
            amount = t.amount,
            accountId = t.existingAccountId,
            toAccountId = t.existingToAccountId,
            note = t.note,
            existing = byDay
        )
    }
    return preview.copy(transactions = kept) to (preview.transactions.size - kept.size)
}

private fun buildMassImportPlan(
    fileName: String,
    split: LedgerWorkbookUtil.SplitWorkbook,
    bundle: LedgerDataBundle
): MassImportPlan {
    val ledgers = split.ledgers?.let {
        LedgerMasterExcelUtil.parseStream(java.io.ByteArrayInputStream(it), fileName, bundle).getOrNull()
    }
    val incomeExpense = split.incomeExpense?.let {
        IncomeExpenseExcelUtil.parseStream(java.io.ByteArrayInputStream(it), fileName, bundle).getOrNull()
    }
    val tx = split.transactions?.let {
        LedgerExcelImporter.parseStream(java.io.ByteArrayInputStream(it), fileName, bundle).getOrNull()
    }
    val dupCount = tx?.let { dedupeTransactions(it, bundle).second } ?: 0
    return MassImportPlan(
        fileName = fileName,
        split = split,
        ledgerCount = ledgers?.items?.size ?: 0,
        incomeExpenseCount = incomeExpense?.totalActionCount ?: 0,
        transactionCount = tx?.transactions?.size ?: 0,
        duplicateCount = dupCount
    )
}

/** Applies a Mass Import in order (ledgers, categories, transactions), re-reading data between steps. */
private suspend fun runMassImport(viewModel: LedgerViewModel, plan: MassImportPlan): String {
    fun latest(): LedgerDataBundle? = (viewModel.uiState.value as? UiState.Success)?.data

    suspend fun settle(previous: LedgerDataBundle) {
        kotlinx.coroutines.withTimeoutOrNull(5_000) {
            viewModel.uiState.first { st -> (st as? UiState.Success)?.data?.let { it !== previous } == true }
        }
    }

    suspend fun awaitResult(block: ((Boolean) -> Unit) -> Unit): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            block { ok -> if (cont.isActive) cont.resumeWith(Result.success(ok)) }
        }

    var ledgersAdded = 0
    var categoriesAdded = 0
    var txAdded = 0
    var txSkipped = 0
    var failed = false

    // 1. Ledgers
    plan.split.ledgers?.let { bytes ->
        val b = latest() ?: return "Data is still loading. Please try again."
        val preview = withContext(Dispatchers.IO) {
            LedgerMasterExcelUtil.parseStream(java.io.ByteArrayInputStream(bytes), plan.fileName, b).getOrNull()
        }
        if (preview != null && preview.items.isNotEmpty()) {
            val ok = awaitResult { cb -> viewModel.massUploadLedgers(b, preview, onComplete = cb) }
            if (ok) {
                ledgersAdded = preview.items.size
                settle(b)
            } else failed = true
        }
    }

    // 2. Income & Expense categories / ledgers
    plan.split.incomeExpense?.let { bytes ->
        val b = latest() ?: return "Data is still loading. Please try again."
        val preview = withContext(Dispatchers.IO) {
            IncomeExpenseExcelUtil.parseStream(java.io.ByteArrayInputStream(bytes), plan.fileName, b).getOrNull()
        }
        if (preview != null && preview.totalActionCount > 0) {
            val ok = awaitResult { cb -> viewModel.uploadIncomeExpenseCategories(b, preview, onComplete = cb) }
            if (ok) {
                categoriesAdded = preview.totalActionCount
                settle(b)
            } else failed = true
        }
    }

    // 3. Transactions (skipping ones already in the app)
    plan.split.transactions?.let { bytes ->
        val b = latest() ?: return "Data is still loading. Please try again."
        val parsed = withContext(Dispatchers.IO) {
            LedgerExcelImporter.parseStream(java.io.ByteArrayInputStream(bytes), plan.fileName, b).getOrNull()
        }
        if (parsed != null) {
            val (preview, skipped) = dedupeTransactions(parsed, b)
            txSkipped = skipped
            if (preview.transactions.isNotEmpty()) {
                val ok = awaitResult { cb -> viewModel.importExcelTransactions(b, preview, onComplete = cb) }
                if (ok) txAdded = preview.transactions.size else failed = true
            }
        }
    }

    val summary = "Imported $ledgersAdded ledgers, $categoriesAdded categories/ledgers, $txAdded transactions" +
        if (txSkipped > 0) " ($txSkipped duplicates skipped)" else ""
    return if (failed) "Import finished with errors. $summary" else summary
}
