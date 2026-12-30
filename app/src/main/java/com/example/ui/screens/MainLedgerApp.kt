package com.example.ui.screens

import androidx.compose.foundation.layout.widthIn
import com.example.ui.theme.LedgerAccent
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
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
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
import com.example.backup.AutoJobKind
import com.example.backup.BackupNotices
import com.example.backup.SavedFileWriter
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
import com.example.util.LedgerBackupManager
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
        val prefillAccountId: String? = null
    ) : ActiveOverlay
    data class AccountDetail(val accountId: String) : ActiveOverlay
    data class Configuration(val route: ConfigRoute) : ActiveOverlay
}

/** One screen on the overlay back stack; [id] is unique so each entry keeps its own saved state. */
private data class OverlayEntry(val id: Long, val overlay: ActiveOverlay)

const val LOCAL_TESTING_USER_ID = "local_device_user"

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

    // ----- Navigation -----
    // Back always goes exactly one step: the open screens form a stack (an entry opened from an
    // account statement returns to that statement, settings return to the settings page they came
    // from), and on the main tabs Back returns to the previously visited tab before leaving the app.
    var tabHistory by remember { mutableStateOf(listOf(MainTab.TRANSACTIONS)) }
    val activeTab = tabHistory.last()
    fun selectTab(tab: MainTab) {
        if (tab != tabHistory.last()) tabHistory = (tabHistory - tab) + tab
    }

    val shellStateHolder = rememberSaveableStateHolder()
    var overlayStack by remember { mutableStateOf(listOf<OverlayEntry>()) }
    var nextOverlayId by remember { mutableLongStateOf(1L) }
    fun pushOverlay(target: ActiveOverlay) {
        overlayStack = overlayStack + OverlayEntry(nextOverlayId, target)
        nextOverlayId += 1
    }
    fun popOverlay() {
        val top = overlayStack.lastOrNull() ?: return
        overlayStack = overlayStack.dropLast(1)
        shellStateHolder.removeState("overlay_${top.id}")
    }
    fun replaceTopOverlay(target: ActiveOverlay) {
        popOverlay()
        pushOverlay(target)
    }
    fun clearOverlays() {
        overlayStack.forEach { shellStateHolder.removeState("overlay_${it.id}") }
        overlayStack = emptyList()
    }
    var createCategoryLedgerDialogState by remember { mutableStateOf<Pair<CategoryType, String?>?>(null) }

    // ----- Mass export / import (Entries Data, Accounts Master, Income & Expenses Master) -----
    var massImportPlan by remember { mutableStateOf<MassImportPlan?>(null) }
    var isMassImporting by remember { mutableStateOf(false) }

    // The save launchers live here, above every screen, so a picked file is still written after the
    // app was locked or rebuilt behind the system file picker.
    val massExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerExcelExporter.XLSX_MIME_TYPE)
    ) { uri -> if (uri != null) SavedFileWriter.save(context, uri, AutoJobKind.EXCEL) }

    val backupSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(LedgerBackupManager.BACKUP_MIME_TYPE)
    ) { uri -> if (uri != null) SavedFileWriter.save(context, uri, AutoJobKind.BACKUP) }

    LaunchedEffect(Unit) {
        BackupNotices.messages.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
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
                            error("No Entries Data, Accounts Master or Income & Expenses Master sheet found in this file.")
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
            com.example.ui.components.LedgerLoadingScreen()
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
            val massTransfer = remember {
                MassTransferActions(
                    export = {
                        massExportLauncher.launch(LedgerWorkbookUtil.defaultFileName())
                    },
                    import = { massImportOpenLauncher.launch(arrayOf("*/*")) },
                    saveBackup = { backupSaveLauncher.launch(LedgerBackupManager.defaultFileName()) }
                )
            }
          androidx.compose.runtime.CompositionLocalProvider(LocalMassTransfer provides massTransfer) {

            // Lowest-priority Back handlers: screens register their own (closing a search, a report,
            // a picker...) later, so those run first. These only act when nothing else handles Back.
            BackHandler(enabled = overlayStack.isNotEmpty()) { popOverlay() }
            BackHandler(enabled = overlayStack.isEmpty() && tabHistory.size > 1) {
                tabHistory = tabHistory.dropLast(1)
            }

            AnimatedContent(
                targetState = overlayStack.lastOrNull(),
                transitionSpec = {
                    val fromId = initialState?.id ?: 0L
                    val toId = targetState?.id ?: 0L
                    LedgerMotion.overlayTransform(entering = toId > fromId, exiting = toId < fromId)
                },
                label = "overlay_transition"
            ) { currentEntry ->
              shellStateHolder.SaveableStateProvider(key = currentEntry?.let { "overlay_${it.id}" } ?: "main_tabs") {
                when (val currentOverlay = currentEntry?.overlay ?: ActiveOverlay.None) {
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
                        onBack = { popOverlay() },
                        onSave = { existingId, tx, keepOpen ->
                            viewModel.saveTransaction(existingId, tx) { ok ->
                                if (ok && !keepOpen && overlayStack.lastOrNull()?.id == currentEntry?.id) {
                                    popOverlay()
                                }
                            }
                        },
                        onCopy = { copiedTx ->
                            replaceTopOverlay(
                                ActiveOverlay.AddEditTx(
                                    existing = null,
                                    draftTransaction = copiedTx,
                                    draftNonce = System.nanoTime()
                                )
                            )
                        },
                        onDelete = { id ->
                            if (id.isNotBlank()) {
                                viewModel.deleteTransaction(id) { ok ->
                                    if (ok && overlayStack.lastOrNull()?.id == currentEntry?.id) popOverlay()
                                }
                            } else {
                                popOverlay()
                            }
                        },
                        onManageAccounts = {
                            pushOverlay(ActiveOverlay.Configuration(ConfigRoute.ACCOUNTS_SETTING))
                        },
                        onManageCategories = { catType ->
                            pushOverlay(ActiveOverlay.Configuration(
                                if (catType == CategoryType.INCOME) ConfigRoute.INCOME_CATEGORIES
                                else ConfigRoute.EXPENSE_CATEGORIES
                            ))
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
                        onBack = { popOverlay() },
                        onEditTransaction = { tx ->
                            pushOverlay(ActiveOverlay.AddEditTx(tx))
                        },
                        onAddTransaction = {
                            pushOverlay(
                                ActiveOverlay.AddEditTx(
                                    existing = null,
                                    prefillAccountId = currentOverlay.accountId
                                )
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
                            clearOverlays()
                            if (appLockEnabled) {
                                isAppLocked = true
                            }
                        },
                        onBackToMain = { popOverlay() },
                        onEditTransaction = { tx ->
                            pushOverlay(ActiveOverlay.AddEditTx(tx))
                        },
                        onAddRecurringTransaction = {
                            pushOverlay(
                                ActiveOverlay.AddEditTx(
                                    existing = null,
                                    prefillRepeatFrequency = RepeatFrequency.MONTHLY.name
                                )
                            )
                        },
                        onExportExcel = {
                            massExportLauncher.launch(LedgerWorkbookUtil.defaultFileName())
                        },
                        onNotify = { msg ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                            }
                        },
                        onCreateCategoryLedger = { catType, catId ->
                            createCategoryLedgerDialogState = catType to catId
                        },
                        onPostEntryForCategoryLedger = { catType, catId, ledgerName ->
                            pushOverlay(ActiveOverlay.AddEditTx(
                                existing = null,
                                prefillType = if (catType == CategoryType.INCOME) {
                                    TransactionType.INCOME
                                } else {
                                    TransactionType.EXPENSE
                                },
                                prefillCategoryId = catId,
                                prefillSubcategory = ledgerName
                            ))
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
                                            onClick = { selectTab(tab) },
                                            icon = {
                                                Icon(
                                                    imageVector = tabIcon(tab, selected),
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label, fontSize = 11.sp) },
                                            colors = NavigationRailItemDefaults.colors(
                                                selectedIconColor = LedgerAccent,
                                                selectedTextColor = LedgerAccent,
                                                unselectedIconColor = LedgerTextMuted,
                                                unselectedTextColor = LedgerTextMuted,
                                                indicatorColor = LedgerAccent.copy(alpha = 0.16f)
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
                                        onAddTransaction = { pushOverlay(ActiveOverlay.AddEditTx(null)) },
                                        onEditTransaction = { tx -> pushOverlay(ActiveOverlay.AddEditTx(tx)) },
                                        onSelectAccount = { acc -> pushOverlay(ActiveOverlay.AccountDetail(acc.id)) },
                                        onOpenConfig = { route -> pushOverlay(ActiveOverlay.Configuration(route)) },
                                        onCreateCategoryLedger = { createCategoryLedgerDialogState = CategoryType.EXPENSE to null },
                                        onMassExport = {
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
                                        onSelectTab = { selectTab(it) }
                                    )
                                }
                            ) { innerPadding ->
                                MainTabContent(
                                    activeTab = activeTab,
                                    bundle = bundle,
                                    filterState = filterState,
                                    viewModel = viewModel,
                                    appLockEnabled = appLockEnabled,
                                    onAddTransaction = { pushOverlay(ActiveOverlay.AddEditTx(null)) },
                                    onEditTransaction = { tx -> pushOverlay(ActiveOverlay.AddEditTx(tx)) },
                                    onSelectAccount = { acc -> pushOverlay(ActiveOverlay.AccountDetail(acc.id)) },
                                    onOpenConfig = { route -> pushOverlay(ActiveOverlay.Configuration(route)) },
                                    onCreateCategoryLedger = { createCategoryLedgerDialogState = CategoryType.EXPENSE to null },
                                    onMassExport = {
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
            }

            // The tabs show messages in their own Scaffold. Screens opened on top of them (Settings,
            // Backup & Restore, an entry...) need this one, or their messages would never appear.
            if (overlayStack.isNotEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).imePadding(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    SnackbarHost(snackbarHostState)
                }
            }

            massImportPlan?.let { plan ->
                MassImportPreviewDialog(
                    plan = plan,
                    isImporting = isMassImporting,
                    onConfirm = {
                        isMassImporting = true
                        scope.launch {
                            val message = runMassImport(viewModel, plan)
                            isMassImporting = false
                            massImportPlan = null
                            snackbarHostState.showSnackbar(message)
                        }
                    },
                    onDismiss = { massImportPlan = null }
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
                onOpenWifiAccess = { onOpenConfig(ConfigRoute.WIFI_ACCESS) },
                onOpenBudgets = { onOpenConfig(ConfigRoute.BUDGET_SETTING) },
                onOpenPage = onOpenConfig,
                onMassExport = onMassExport,
                onMassImport = onMassImport,
                modifier = Modifier.fillMaxSize()
            )
        }
      }
    }
}

/**
 * Floating dock navigation: a rounded, softly elevated capsule that sits above the page with an
 * accent pill behind the active tab. Icons and labels animate with the selection.
 */
@Composable
private fun LedgerBottomBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(LedgerBackground)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = LedgerNavBar,
            border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.55f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val haptics = LocalHapticFeedback.current
                MainTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    val tint by animateColorAsState(
                        targetValue = if (selected) LedgerAccent else LedgerTextMuted,
                        animationSpec = LedgerMotion.microTween(140),
                        label = "bottom_bar_tint_${tab.name}"
                    )
                    val pillAlpha by animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = LedgerMotion.microTween(160),
                        label = "bottom_bar_pill_${tab.name}"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.08f else 1.0f,
                        animationSpec = LedgerMotion.quickSpring(),
                        label = "bottom_bar_scale_${tab.name}"
                    )

                    val interactionSource = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .clip(RoundedCornerShape(20.dp))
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
                            modifier = Modifier
                                .width(54.dp)
                                .height(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .graphicsLayer { alpha = pillAlpha }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(
                                                LedgerAccent.copy(alpha = 0.32f),
                                                com.example.ui.theme.LedgerAccentDeep.copy(alpha = 0.14f)
                                            )
                                        )
                                    )
                            )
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
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = tint,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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


/** Mass Excel export / import and full backup actions, reachable from Backup & Restore. */
class MassTransferActions(val export: () -> Unit, val import: () -> Unit, val saveBackup: () -> Unit)

val LocalMassTransfer = androidx.compose.runtime.staticCompositionLocalOf<MassTransferActions?> { null }
