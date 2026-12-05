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
    var createCategoryLedgerDialogState by remember { mutableStateOf<Pair<CategoryType, String?>?>(null) }

    // ----- Mass export / import (one Excel file with Entries and Accounts sheets) -----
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
                    if (ok) "Full export saved (Entries and Accounts sheets)" else "Failed to save the export file"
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
                            error("No Entries or Accounts sheet found in this file.")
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
                            pendingMassExportBundle = bundle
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

            massImportPlan?.let { plan ->
                AlertDialog(
                    onDismissRequest = { if (!isMassImporting) massImportPlan = null },
                    containerColor = LedgerSurface,
                    title = { Text("Mass Import", color = LedgerTextPrimary) },
                    text = {
                        Column {
                            Text(plan.fileName, style = MaterialTheme.typography.labelSmall, color = LedgerTextMuted)
                            Spacer(modifier = Modifier.height(10.dp))
                            if (plan.split.accounts != null) {
                                Text("Accounts sheet: ${plan.accountRows.size} rows (Assets, Liabilities, Expenses, Income)", color = LedgerTextPrimary)
                                if (plan.accountRowsSkipped > 0) {
                                    Text(
                                        "${plan.accountRowsSkipped} rows without a valid Category or Sub Group will be skipped.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LedgerTextSecondary
                                    )
                                }
                            }
                            if (plan.split.ledgers != null) {
                                Text("Ledgers sheet: ${plan.ledgerCount} new ledgers", color = LedgerTextPrimary)
                            }
                            if (plan.split.incomeExpense != null) {
                                Text("Income & Expense sheet: ${plan.incomeExpenseCount} new categories / ledgers", color = LedgerTextPrimary)
                            }
                            Text("Entries sheet: ${plan.transactionCount} entries", color = LedgerTextPrimary)
                            if (plan.duplicateCount > 0) {
                                Text(
                                    "${plan.duplicateCount} entries already in the app will be skipped.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LedgerTextSecondary
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Accounts are added first, then entries. Anything already in the app is kept, not duplicated.",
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
    val accountRows: List<LedgerWorkbookUtil.AccountsSheetRow>,
    val accountRowsSkipped: Int,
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
    val (accountRows, accountRowsSkipped) = split.accounts?.let { LedgerWorkbookUtil.parseAccountsSheet(it) }
        ?: (emptyList<LedgerWorkbookUtil.AccountsSheetRow>() to 0)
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
        accountRows = accountRows,
        accountRowsSkipped = accountRowsSkipped,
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

    var accountRowsApplied = 0
    var ledgersAdded = 0
    var categoriesAdded = 0
    var txAdded = 0
    var txSkipped = 0
    var failed = false

    // 1. Accounts sheet (all four categories in one sheet)
    if (plan.accountRows.isNotEmpty()) {
        val b = latest() ?: return "Data is still loading. Please try again."
        val ok = awaitResult { cb -> viewModel.importAccountsSheet(b, plan.accountRows, onComplete = cb) }
        if (ok) {
            accountRowsApplied = plan.accountRows.size
            settle(b)
        } else failed = true
    }

    // 1b. Older exports: Ledgers sheet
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

    val summary = buildList {
        if (accountRowsApplied > 0) add("$accountRowsApplied account rows")
        if (ledgersAdded > 0) add("$ledgersAdded ledgers")
        if (categoriesAdded > 0) add("$categoriesAdded categories/ledgers")
        add("$txAdded entries")
    }.joinToString(prefix = "Imported ") +
        if (txSkipped > 0) " ($txSkipped duplicates skipped)" else ""
    return if (failed) "Import finished with errors. $summary" else summary
}
