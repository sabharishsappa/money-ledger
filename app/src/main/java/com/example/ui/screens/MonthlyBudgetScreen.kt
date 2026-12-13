package com.example.ui.screens

import com.example.ui.theme.LedgerAccent
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.data.Budget
import com.example.data.Category
import com.example.data.CategoryType
import com.example.data.LedgerTransaction
import com.example.data.TransactionType
import com.example.ui.components.ConfirmDestructiveDialog
import com.example.ui.components.horizontalPeriodSwipe
import com.example.ui.theme.LedgerAmber
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerGreen
import com.example.ui.theme.LedgerMotion
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerSurfaceHighlight
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.BudgetPdfExporter
import com.example.util.BudgetPdfReportInput
import com.example.util.IndianNumberVisualTransformation
import com.example.util.LedgerFormatters
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Budget row id used for the overall "Total Expenses" limit (not a real category). */
const val TOTAL_EXPENSES_BUDGET_ID = "__total_expenses__"

fun totalExpensesBudgetCategory(): Category =
    Category(id = TOTAL_EXPENSES_BUDGET_ID, name = "Total Expenses", type = CategoryType.EXPENSE.name, colorHex = "#8C7BFF")

@Immutable
data class BudgetTarget(
    val category: Category,
    val subcategory: String? = null
) {
    val normalizedSubcategory: String?
        get() = subcategory?.trim()?.takeIf { it.isNotEmpty() }

    val isLedgerLevel: Boolean
        get() = normalizedSubcategory != null

    val displayTitle: String
        get() = normalizedSubcategory ?: category.name

    val uniqueKey: String
        get() = Budget.buildDocId(category.id, normalizedSubcategory)
}

@Immutable
data class CategoryBudgetProgress(
    val category: Category,
    val subcategory: String? = null,
    val budget: Budget,
    val spent: Double,
    val transactions: List<LedgerTransaction>
) {
    val normalizedSubcategory: String?
        get() = subcategory?.trim()?.takeIf { it.isNotEmpty() }

    val isLedgerLevel: Boolean
        get() = normalizedSubcategory != null

    val displayTitle: String
        get() = normalizedSubcategory ?: category.name

    val uniqueKey: String
        get() = budget.id.ifBlank { Budget.buildDocId(category.id, normalizedSubcategory) }

    val ratio: Float
        get() = if (budget.monthlyLimit > 0.0) (spent / budget.monthlyLimit).toFloat() else 0f

    val percentInt: Int
        get() = (ratio * 100f).roundToInt()

    val remaining: Double
        get() = budget.monthlyLimit - spent

    val isOverBudget: Boolean
        get() = spent > budget.monthlyLimit + 0.004

    val isNearLimit: Boolean
        get() = !isOverBudget && ratio >= 0.80f
}

@Immutable
data class UnbudgetedLedgerSpend(
    val name: String,
    val spent: Double,
    val entryCount: Int
)

@Immutable
data class UnbudgetedCategorySpend(
    val category: Category,
    val isGroupBudgeted: Boolean,
    val spent: Double,
    val entryCount: Int,
    val unbudgetedLedgers: List<UnbudgetedLedgerSpend>
)

@Immutable
data class MonthlyBudgetSummary(
    val totalBudgeted: Double,
    val totalSpentInBudgeted: Double,
    val totalMonthExpense: Double,
    val budgetedItems: List<CategoryBudgetProgress>,
    val unbudgetedItems: List<UnbudgetedCategorySpend>,
    val overBudgetCount: Int,
    val nearLimitCount: Int,
    val totalBudget: Budget? = null
) {
    val overallRatio: Float
        get() = if (totalBudgeted > 0.0) (totalSpentInBudgeted / totalBudgeted).toFloat() else 0f

    val overallPercentInt: Int
        get() = (overallRatio * 100f).roundToInt()

    val remaining: Double
        get() = totalBudgeted - totalSpentInBudgeted

    val isOverBudget: Boolean
        get() = totalBudgeted > 0.0 && totalSpentInBudgeted > totalBudgeted + 0.004

    val isNearLimit: Boolean
        get() = totalBudgeted > 0.0 && !isOverBudget && overallRatio >= 0.80f
}

@Composable
fun budgetStatusColor(ratio: Float, isOverBudget: Boolean): Color = when {
    isOverBudget -> LedgerCoral
    ratio >= 0.80f -> LedgerAmber
    else -> LedgerBlue
}

fun computeMonthlyBudgetSummary(
    bundle: LedgerDataBundle,
    year: Int,
    monthZeroBased: Int
): MonthlyBudgetSummary {
    val (monthStart, monthEnd) = LedgerFormatters.monthEpochBounds(year, monthZeroBased)
    val monthExpenses = bundle.transactions.filter { tx ->
        tx.txType() == TransactionType.EXPENSE && tx.epochDay in monthStart..monthEnd
    }

    val txByCategory = monthExpenses.groupBy { it.categoryId.orEmpty() }
    val expenseCategories = bundle.categories
        .filter { it.categoryType() == CategoryType.EXPENSE }
        .sortedBy { it.sortOrder }

    val activeBudgets = bundle.budgets.filter { it.monthlyLimit > 0.0 }
    val groupBudgetByCatId = activeBudgets
        .filter { !it.isLedgerBudget() }
        .associateBy { it.categoryId }
    val ledgerBudgetsByCatId = activeBudgets
        .filter { it.isLedgerBudget() }
        .groupBy { it.categoryId }

    val budgetedList = mutableListOf<CategoryBudgetProgress>()
    val unbudgetedList = mutableListOf<UnbudgetedCategorySpend>()

    expenseCategories.forEach { cat ->
        val catTxs = txByCategory[cat.id].orEmpty().sortedByDescending { it.epochDay }
        val groupSpent = catTxs.sumOf { it.amount }
        val groupBudget = groupBudgetByCatId[cat.id]

        if (groupBudget != null) {
            budgetedList.add(
                CategoryBudgetProgress(
                    category = cat,
                    subcategory = null,
                    budget = groupBudget,
                    spent = groupSpent,
                    transactions = catTxs
                )
            )
        }

        // Collect all known ledgers (configured subcategories + tx subcategories + saved ledger budgets)
        val catLedgerBudgets = ledgerBudgetsByCatId[cat.id].orEmpty()
        val ledgerBudgetByLower = catLedgerBudgets.associateBy {
            it.normalizedSubcategory().orEmpty().lowercase()
        }

        val canonicalLedgers = linkedMapOf<String, String>()
        cat.subcategories.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty()) canonicalLedgers.putIfAbsent(trimmed.lowercase(), trimmed)
        }
        catTxs.forEach { tx ->
            val trimmed = tx.subcategory?.trim().orEmpty()
            if (trimmed.isNotEmpty()) canonicalLedgers.putIfAbsent(trimmed.lowercase(), trimmed)
        }
        catLedgerBudgets.forEach { b ->
            val trimmed = b.normalizedSubcategory().orEmpty()
            if (trimmed.isNotEmpty()) canonicalLedgers.putIfAbsent(trimmed.lowercase(), trimmed)
        }

        val unbudgetedLedgers = mutableListOf<UnbudgetedLedgerSpend>()
        canonicalLedgers.forEach { (lowerKey, displayName) ->
            val subTxs = catTxs.filter { it.subcategory?.trim().equals(displayName, ignoreCase = true) }
            val subSpent = subTxs.sumOf { it.amount }
            val subBudget = ledgerBudgetByLower[lowerKey]
            if (subBudget != null) {
                budgetedList.add(
                    CategoryBudgetProgress(
                        category = cat,
                        subcategory = displayName,
                        budget = subBudget,
                        spent = subSpent,
                        transactions = subTxs
                    )
                )
            } else {
                unbudgetedLedgers.add(
                    UnbudgetedLedgerSpend(
                        name = displayName,
                        spent = subSpent,
                        entryCount = subTxs.size
                    )
                )
            }
        }

        if (groupBudget == null || unbudgetedLedgers.isNotEmpty()) {
            unbudgetedList.add(
                UnbudgetedCategorySpend(
                    category = cat,
                    isGroupBudgeted = groupBudget != null,
                    spent = groupSpent,
                    entryCount = catTxs.size,
                    unbudgetedLedgers = unbudgetedLedgers.sortedWith(
                        compareByDescending<UnbudgetedLedgerSpend> { it.spent }
                            .thenBy { it.name.lowercase() }
                    )
                )
            )
        }
    }

    // Show highest usage % first so items near/over limit are immediately visible
    val sortedBudgeted = budgetedList.sortedWith(
        compareByDescending<CategoryBudgetProgress> { it.ratio }
            .thenByDescending { it.spent }
            .thenBy { it.category.name.lowercase() }
            .thenBy { it.isLedgerLevel }
            .thenBy { it.displayTitle.lowercase() }
    )

    // Show unbudgeted expense groups first, then partially budgeted groups with available ledgers
    val sortedUnbudgeted = unbudgetedList.sortedWith(
        compareBy<UnbudgetedCategorySpend> { it.isGroupBudgeted }
            .thenByDescending { it.spent }
            .thenBy { it.category.sortOrder }
    )

    // Avoid double-counting overall hero totals when both a group budget and child ledger budgets exist
    var totalBudgeted = 0.0
    var totalSpentInBudgeted = 0.0
    sortedBudgeted.groupBy { it.category.id }.values.forEach { itemsForCat ->
        val groupItem = itemsForCat.firstOrNull { !it.isLedgerLevel }
        if (groupItem != null) {
            totalBudgeted += groupItem.budget.monthlyLimit
            totalSpentInBudgeted += groupItem.spent
        } else {
            totalBudgeted += itemsForCat.sumOf { it.budget.monthlyLimit }
            totalSpentInBudgeted += itemsForCat.sumOf { it.spent }
        }
    }

    // A Total Expenses budget, when set, is the overall limit for the whole month.
    val totalBudget = activeBudgets.firstOrNull { it.categoryId == TOTAL_EXPENSES_BUDGET_ID }
    val monthTotal = monthExpenses.sumOf { it.amount }
    if (totalBudget != null) {
        totalBudgeted = totalBudget.monthlyLimit
        totalSpentInBudgeted = monthTotal
    }

    return MonthlyBudgetSummary(
        totalBudget = totalBudget,
        totalBudgeted = totalBudgeted,
        totalSpentInBudgeted = totalSpentInBudgeted,
        totalMonthExpense = monthExpenses.sumOf { it.amount },
        budgetedItems = sortedBudgeted,
        unbudgetedItems = sortedUnbudgeted,
        overBudgetCount = sortedBudgeted.count { it.isOverBudget },
        nearLimitCount = sortedBudgeted.count { it.isNearLimit }
    )
}

@Composable
fun MonthlyBudgetScreen(
    bundle: LedgerDataBundle,
    viewModel: LedgerViewModel,
    onBack: () -> Unit,
    onEditTransaction: (LedgerTransaction) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("budget_screen_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = LedgerTextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 2.dp)) {
                Text(
                    text = "Monthly Budget",
                    style = MaterialTheme.typography.titleLarge,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Set limits at Expense Group or Ledger level",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = LedgerDivider)

        MonthlyBudgetContent(
            bundle = bundle,
            viewModel = viewModel,
            onEditTransaction = onEditTransaction,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonthlyBudgetContent(
    bundle: LedgerDataBundle,
    viewModel: LedgerViewModel,
    onEditTransaction: (LedgerTransaction) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localSnackbarHostState = remember { SnackbarHostState() }

    val symbol = bundle.settings.mainCurrencySymbol
    val todayEpoch = remember { LedgerFormatters.todayEpochDay() }
    val currentYear = remember(todayEpoch) { LedgerFormatters.epochDayYear(todayEpoch) }
    val currentMonth = remember(todayEpoch) { LedgerFormatters.epochDayMonth(todayEpoch) }
    val currentDayOfMonth = remember(todayEpoch) { LedgerFormatters.dayOfMonthPadded(todayEpoch).toInt() }

    var selectedYear by remember { mutableIntStateOf(currentYear) }
    var selectedMonth by remember { mutableIntStateOf(currentMonth) }
    var expandedBudgetKey by remember { mutableStateOf<String?>(null) }
    var editingTarget by remember { mutableStateOf<BudgetTarget?>(null) }
    var showTargetPickerDialog by remember { mutableStateOf(false) }
    var showPdfExportDialog by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var pendingPdfInput by remember { mutableStateOf<BudgetPdfReportInput?>(null) }

    val isCurrentMonth = selectedYear == currentYear && selectedMonth == currentMonth
    val monthLabel = remember(selectedYear, selectedMonth) {
        LedgerFormatters.formatMonthYear(selectedYear, selectedMonth)
    }

    val summary = remember(bundle.transactions, bundle.categories, bundle.budgets, selectedYear, selectedMonth) {
        computeMonthlyBudgetSummary(bundle, selectedYear, selectedMonth)
    }

    val daysInSelectedMonth = remember(selectedYear, selectedMonth) {
        LedgerFormatters.daysInMonth(selectedYear, selectedMonth)
    }
    val remainingDaysInMonth = if (isCurrentMonth) {
        (daysInSelectedMonth - currentDayOfMonth + 1).coerceAtLeast(1)
    } else {
        0
    }

    val createPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BudgetPdfExporter.PDF_MIME_TYPE)
    ) { uri ->
        val input = pendingPdfInput
        pendingPdfInput = null
        if (uri != null && input != null) {
            isExportingPdf = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            BudgetPdfExporter.writeBudgetPdf(input, out)
                        } ?: error("Unable to open output stream")
                    }.isSuccess
                }
                isExportingPdf = false
                localSnackbarHostState.currentSnackbarData?.dismiss()
                localSnackbarHostState.showSnackbar(
                    message = if (ok) "${input.monthLabel} budget PDF saved" else "Failed to save PDF report",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    fun buildPdfInput(): BudgetPdfReportInput = BudgetPdfReportInput(
        year = selectedYear,
        monthZeroBased = selectedMonth,
        monthLabel = monthLabel,
        currencyCode = bundle.settings.mainCurrencyCode,
        currencySymbol = symbol,
        summary = summary,
        isCurrentMonth = isCurrentMonth,
        remainingDaysInMonth = remainingDaysInMonth
    )

    fun shareBudgetPdf(input: BudgetPdfReportInput) {
        isExportingPdf = true
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, BudgetPdfExporter.defaultFileName(input.year, input.monthZeroBased))
                    file.outputStream().use { out ->
                        BudgetPdfExporter.writeBudgetPdf(input, out)
                    }
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                }.getOrNull()
            }
            isExportingPdf = false
            if (uri != null) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = BudgetPdfExporter.PDF_MIME_TYPE
                    putExtra(Intent.EXTRA_SUBJECT, "Monthly Budget Report — ${input.monthLabel}")
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Monthly budget & spending progress report for ${input.monthLabel}."
                    )
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Share Budget Report (.pdf)"))
            } else {
                localSnackbarHostState.currentSnackbarData?.dismiss()
                localSnackbarHostState.showSnackbar(
                    message = "Failed to generate budget PDF report",
                    duration = SnackbarDuration.Short
                )
            }
        }
    }

    fun shiftMonth(delta: Int) {
        val totalMonths = selectedYear * 12 + selectedMonth + delta
        selectedYear = Math.floorDiv(totalMonths, 12)
        selectedMonth = Math.floorMod(totalMonths, 12)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .horizontalPeriodSwipe(
                    onSwipeNext = { shiftMonth(1) },
                    onSwipePrevious = { shiftMonth(-1) }
                )
        ) {
        // Month Selector Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { shiftMonth(-1) },
                modifier = Modifier.testTag("budget_prev_month_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous month",
                    tint = LedgerTextPrimary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = monthLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = LedgerTextPrimary,
                    modifier = Modifier.testTag("budget_month_label")
                )
                if (!isCurrentMonth) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LedgerCoral.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, LedgerCoral.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                selectedYear = currentYear
                                selectedMonth = currentMonth
                            }
                            .testTag("budget_jump_current_month")
                    ) {
                        Text(
                            text = "This Month",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = LedgerCoral,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = { shiftMonth(1) },
                modifier = Modifier.testTag("budget_next_month_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next month",
                    tint = LedgerTextPrimary
                )
            }
        }
        HorizontalDivider(color = LedgerDivider)

        // Action Bar: Quick Set Budget Limit + Export Month PDF Report
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { showTargetPickerDialog = true },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, LedgerCoral.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerCoral),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("budget_add_limit_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Set spending limit",
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Set Limit",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = { showPdfExportDialog = true },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LedgerBlue,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .testTag("budget_export_pdf_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.PictureAsPdf,
                    contentDescription = "Export PDF report",
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Export PDF",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = LedgerDivider)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Overall Monthly Budget Summary Card or Empty Onboarding Hero
            item(key = "budget_overview_card") {
                if (summary.budgetedItems.isEmpty() && summary.totalBudget == null) {
                    EmptyBudgetHeroCard(
                        monthLabel = monthLabel,
                        totalMonthExpense = summary.totalMonthExpense,
                        symbol = symbol,
                        canQuickAdd = summary.unbudgetedItems.isNotEmpty(),
                        onQuickAdd = {
                            showTargetPickerDialog = true
                        },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                    )
                } else {
                    OverallBudgetHeroCard(
                        monthLabel = monthLabel,
                        summary = summary,
                        symbol = symbol,
                        isCurrentMonth = isCurrentMonth,
                        remainingDaysInMonth = remainingDaysInMonth,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                    )
                }
            }

            // Level 1: Total Expenses budget
            item(key = "budget_total_expenses_row") {
                TotalExpensesBudgetRow(
                    totalBudget = summary.totalBudget,
                    spent = summary.totalMonthExpense,
                    symbol = symbol,
                    onClick = { editingTarget = BudgetTarget(totalExpensesBudgetCategory()) },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                )
            }

            // Active Budgets (Expense Group & Ledger Level)
            if (summary.budgetedItems.isNotEmpty()) {
                item(key = "budgeted_section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Active Budgets (${summary.budgetedItems.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = LedgerTextSecondary
                        )
                        if (summary.overBudgetCount > 0) {
                            Text(
                                text = "${summary.overBudgetCount} over limit",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = LedgerCoral
                            )
                        } else if (summary.nearLimitCount > 0) {
                            Text(
                                text = "${summary.nearLimitCount} near limit",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = LedgerAmber
                            )
                        } else {
                            Text(
                                text = "All on track",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = LedgerGreen
                            )
                        }
                    }
                }

                items(summary.budgetedItems, key = { it.uniqueKey }) { item ->
                    val isExpanded = expandedBudgetKey == item.uniqueKey
                    CategoryBudgetProgressCard(
                        item = item,
                        bundle = bundle,
                        symbol = symbol,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            expandedBudgetKey = if (isExpanded) null else item.uniqueKey
                        },
                        onEditLimit = {
                            editingTarget = BudgetTarget(
                                category = item.category,
                                subcategory = item.normalizedSubcategory
                            )
                        },
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                    )
                }
            }

            // Unbudgeted Expense Groups & Ledgers Section
            if (summary.unbudgetedItems.isNotEmpty()) {
                item(key = "unbudgeted_section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .padding(top = 4.dp, start = 2.dp, end = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (summary.budgetedItems.isEmpty()) {
                                "Expense Groups & Ledgers"
                            } else {
                                "Set Limits (Group or Ledger)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = LedgerTextSecondary
                        )
                        Text(
                            text = "${summary.unbudgetedItems.size} groups",
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted
                        )
                    }
                }

                item(key = "unbudgeted_categories_list") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LedgerSurface,
                        border = BorderStroke(1.dp, LedgerDivider),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            summary.unbudgetedItems.forEachIndexed { index, unbudgeted ->
                                UnbudgetedCategoryRow(
                                    item = unbudgeted,
                                    symbol = symbol,
                                    monthLabel = monthLabel,
                                    onSetGroupLimit = {
                                        editingTarget = BudgetTarget(
                                            category = unbudgeted.category,
                                            subcategory = null
                                        )
                                    },
                                    onSetLedgerLimit = { ledgerName ->
                                        editingTarget = BudgetTarget(
                                            category = unbudgeted.category,
                                            subcategory = ledgerName
                                        )
                                    }
                                )
                                if (index < summary.unbudgetedItems.lastIndex) {
                                    HorizontalDivider(
                                        color = LedgerDivider,
                                        modifier = Modifier.padding(start = 14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "budget_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
        }

        SnackbarHost(
            hostState = localSnackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
        )
    }

    // Set / Edit Monthly Budget Limit Dialog (supports both Expense Group & Expense Ledger)
    editingTarget?.let { target ->
        val existingBudget = bundle.budgets.firstOrNull { b ->
            b.categoryId == target.category.id &&
                b.normalizedSubcategory().equals(target.normalizedSubcategory, ignoreCase = true)
        }
        val spentThisMonth = if (target.category.id == TOTAL_EXPENSES_BUDGET_ID) summary.totalMonthExpense else summary.budgetedItems
            .firstOrNull {
                it.category.id == target.category.id &&
                    it.normalizedSubcategory.equals(target.normalizedSubcategory, ignoreCase = true)
            }?.spent
            ?: if (target.isLedgerLevel) {
                summary.unbudgetedItems
                    .firstOrNull { it.category.id == target.category.id }
                    ?.unbudgetedLedgers
                    ?.firstOrNull { it.name.equals(target.normalizedSubcategory, ignoreCase = true) }
                    ?.spent ?: 0.0
            } else {
                summary.unbudgetedItems.firstOrNull { it.category.id == target.category.id }?.spent ?: 0.0
            }

        SetBudgetLimitDialog(
            target = target,
            existingBudget = existingBudget,
            spentThisMonth = spentThisMonth,
            monthLabel = monthLabel,
            symbol = symbol,
            onDismiss = { editingTarget = null },
            onSave = { newLimit ->
                viewModel.saveBudget(
                    categoryId = target.category.id,
                    monthlyLimit = newLimit,
                    subcategory = target.normalizedSubcategory
                )
                editingTarget = null
            },
            onRemove = {
                if (existingBudget != null) {
                    viewModel.deleteBudget(existingBudget.id)
                }
                editingTarget = null
            }
        )
    }

    if (showTargetPickerDialog) {
        BudgetTargetPickerDialog(
            bundle = bundle,
            summary = summary,
            monthLabel = monthLabel,
            symbol = symbol,
            onDismiss = { showTargetPickerDialog = false },
            onSelectTarget = { chosenTarget ->
                showTargetPickerDialog = false
                editingTarget = chosenTarget
            }
        )
    }

    if (showPdfExportDialog) {
        BudgetPdfExportDialog(
            monthLabel = monthLabel,
            summary = summary,
            symbol = symbol,
            isExporting = isExportingPdf,
            onDismiss = { if (!isExportingPdf) showPdfExportDialog = false },
            onSavePdf = {
                val input = buildPdfInput()
                showPdfExportDialog = false
                pendingPdfInput = input
                createPdfLauncher.launch(BudgetPdfExporter.defaultFileName(input.year, input.monthZeroBased))
            },
            onSharePdf = {
                val input = buildPdfInput()
                showPdfExportDialog = false
                shareBudgetPdf(input)
            }
        )
    }
}

@Composable
private fun TotalExpensesBudgetRow(
    totalBudget: Budget?,
    spent: Double,
    symbol: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val limit = totalBudget?.monthlyLimit ?: 0.0
    val ratio = if (limit > 0.0) (spent / limit).toFloat() else 0f
    val over = limit > 0.0 && spent > limit + 0.004
    val color = if (totalBudget == null) LedgerAccent else budgetStatusColor(ratio, over)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
        modifier = modifier.testTag("budget_total_expenses_row")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Total Expenses",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = LedgerTextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (totalBudget == null) {
                        "Set overall limit"
                    } else {
                        "${LedgerFormatters.formatLakhs(spent, symbol)} / ${LedgerFormatters.formatLakhs(limit, symbol)}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = color
                )
            }
            if (totalBudget != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(LedgerSurfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio.coerceIn(0f, 1f))
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(color)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyBudgetHeroCard(
    monthLabel: String,
    totalMonthExpense: Double,
    symbol: String,
    canQuickAdd: Boolean,
    onQuickAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerDivider),
        modifier = modifier.testTag("budget_empty_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(LedgerCoral.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = LedgerCoral,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Plan Your Monthly Budget",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = LedgerTextPrimary
                    )
                    Text(
                        text = if (totalMonthExpense > 0.0) {
                            "Spent ${LedgerFormatters.formatLakhs(totalMonthExpense, symbol)} in $monthLabel"
                        } else {
                            "No spending limits configured yet"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Set monthly limits for entire Expense Groups or individual Expense Ledgers to track usage and catch overspending early.",
                style = MaterialTheme.typography.bodySmall,
                color = LedgerTextSecondary
            )
            if (canQuickAdd) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onQuickAdd,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LedgerAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("budget_set_first_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Set First Budget", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun OverallBudgetHeroCard(
    monthLabel: String,
    summary: MonthlyBudgetSummary,
    symbol: String,
    isCurrentMonth: Boolean,
    remainingDaysInMonth: Int,
    modifier: Modifier = Modifier
) {
    val statusColor = budgetStatusColor(summary.overallRatio, summary.isOverBudget)
    val animatedProgress by animateFloatAsState(
        targetValue = summary.overallRatio.coerceIn(0f, 1f),
        animationSpec = LedgerMotion.smoothSpring(),
        label = "overall_budget_progress"
    )
    val statusText = when {
        summary.isOverBudget -> "Over Budget"
        summary.isNearLimit -> "Approaching Limit"
        else -> "On Track"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.72f)),
        modifier = modifier.testTag("budget_overall_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total Budget • $monthLabel",
                    style = MaterialTheme.typography.labelLarge,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.36f))
                ) {
                    Text(
                        text = "$statusText • ${summary.overallPercentInt}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.example.ui.components.FitText(
                    text = LedgerFormatters.formatLakhs(summary.totalSpentInBudgeted, symbol),
                    style = TabularAmountStyle.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
                    color = LedgerTextPrimary,
                    modifier = Modifier.testTag("budget_overall_spent")
                ,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start
                )
                com.example.ui.components.FitText(
                    text = "of ${LedgerFormatters.formatLakhs(summary.totalBudgeted, symbol)}",
                    style = TabularAmountStyle.copy(fontSize = 14.sp),
                    color = LedgerTextSecondary,
                    modifier = Modifier.padding(bottom = 3.dp)
                ,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { animatedProgress },
                color = statusColor,
                trackColor = LedgerSurfaceHighlight,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .testTag("budget_overall_progress_bar")
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = LedgerDivider)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (summary.isOverBudget) "Over Limit By" else "Remaining",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(
                            kotlin.math.abs(summary.remaining),
                            symbol
                        ),
                        style = TabularAmountStyle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                        color = if (summary.isOverBudget) LedgerCoral else LedgerGreen,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isCurrentMonth && !summary.isOverBudget) {
                            "Safe / Day (${remainingDaysInMonth}d)"
                        } else {
                            "Month Total Spend"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val secondaryVal = if (isCurrentMonth && !summary.isOverBudget) {
                        summary.remaining.coerceAtLeast(0.0) / remainingDaysInMonth.coerceAtLeast(1)
                    } else {
                        summary.totalMonthExpense
                    }
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(secondaryVal, symbol),
                        style = TabularAmountStyle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                        color = LedgerTextPrimary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryBudgetProgressCard(
    item: CategoryBudgetProgress,
    bundle: LedgerDataBundle,
    symbol: String,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEditLimit: () -> Unit,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryDotColor = LedgerFormatters.parseColorHex(item.category.colorHex)
    val barColor = budgetStatusColor(item.ratio, item.isOverBudget)
    val animatedProgress by animateFloatAsState(
        targetValue = item.ratio.coerceIn(0f, 1f),
        animationSpec = LedgerMotion.smoothSpring(),
        label = "cat_budget_progress_${item.uniqueKey}"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isOverBudget) LedgerCoral.copy(alpha = 0.42f) else LedgerDivider.copy(alpha = 0.72f)
        ),
        modifier = modifier.testTag("budget_category_card_${item.uniqueKey}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onEditLimit)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(categoryDotColor)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = item.displayTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = LedgerTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            val scopeColor = if (item.isLedgerLevel) LedgerAmber else LedgerBlue
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = scopeColor.copy(alpha = 0.13f)
                            ) {
                                Text(
                                    text = if (item.isLedgerLevel) "Ledger" else "Group",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Normal,
                                    color = scopeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (item.isLedgerLevel) {
                            Text(
                                text = item.category.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = LedgerTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = barColor.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = if (item.isOverBudget) "${item.percentInt}% • Over" else "${item.percentInt}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = barColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = barColor,
                    trackColor = LedgerSurfaceHighlight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .testTag("budget_progress_bar_${item.uniqueKey}")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.ui.components.FitText(
                        text = "${LedgerFormatters.formatLakhs(item.spent, symbol)} / ${LedgerFormatters.formatLakhs(item.budget.monthlyLimit, symbol)}",
                        style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal),
                        color = LedgerTextPrimary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                    com.example.ui.components.FitText(
                        text = if (item.isOverBudget) {
                            "Over by ${LedgerFormatters.formatLakhs(-item.remaining, symbol)}"
                        } else {
                            "${LedgerFormatters.formatLakhs(item.remaining, symbol)} left"
                        },
                        style = TabularAmountStyle.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                        color = if (item.isOverBudget) LedgerCoral else LedgerTextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                }
            }

            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.7f))

            // Footer Actions: Edit Limit | Entries Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurfaceElevated.copy(alpha = 0.45f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onEditLimit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("budget_edit_btn_${item.uniqueKey}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        tint = LedgerTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Edit Limit",
                        style = MaterialTheme.typography.labelMedium,
                        color = LedgerTextSecondary
                    )
                }

                TextButton(
                    onClick = onToggleExpand,
                    enabled = item.transactions.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("budget_entries_toggle_${item.uniqueKey}")
                ) {
                    Text(
                        text = if (item.transactions.isEmpty()) {
                            "No entries"
                        } else {
                            "${item.transactions.size} ${if (item.transactions.size == 1) "entry" else "entries"}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.transactions.isEmpty()) LedgerTextMuted else LedgerBlue
                    )
                    if (item.transactions.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (isExpanded) "Hide entries" else "Show entries",
                            tint = LedgerBlue,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Expandable Entries List
            AnimatedVisibility(
                visible = isExpanded && item.transactions.isNotEmpty(),
                enter = LedgerMotion.expandEnter(),
                exit = LedgerMotion.shrinkExit()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    item.transactions.forEach { tx ->
                        HorizontalDivider(color = LedgerDivider.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEditTransaction(tx) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = tx.note.ifBlank { tx.subcategory ?: item.category.name },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LedgerTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildString {
                                    append(LedgerFormatters.formatShortDate(tx.epochDay))
                                    val accName = bundle.accountName(tx.accountId)
                                    if (accName.isNotBlank()) {
                                        append(" • ")
                                        append(accName)
                                    }
                                    if (!tx.subcategory.isNullOrBlank() && tx.note.isNotBlank() && !item.isLedgerLevel) {
                                        append(" • ")
                                        append(tx.subcategory)
                                    }
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            com.example.ui.components.FitText(
                                text = LedgerFormatters.formatLakhs(tx.amount, symbol),
                                style = TabularAmountStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Normal),
                                color = LedgerCoral,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Start
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnbudgetedCategoryRow(
    item: UnbudgetedCategorySpend,
    symbol: String,
    monthLabel: String,
    onSetGroupLimit: () -> Unit,
    onSetLedgerLimit: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onSetGroupLimit)
                .padding(vertical = 2.dp)
                .testTag("budget_set_limit_${item.category.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(LedgerFormatters.parseColorHex(item.category.colorHex).copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(LedgerFormatters.parseColorHex(item.category.colorHex))
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = item.category.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.spent > 0.0) {
                        "Spent ${LedgerFormatters.formatLakhs(item.spent, symbol)} in $monthLabel"
                    } else {
                        "No expenses in $monthLabel"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.spent > 0.0) LedgerCoral.copy(alpha = 0.85f) else LedgerTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (item.isGroupBudgeted) LedgerBlue.copy(alpha = 0.12f) else LedgerSurfaceElevated,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (item.isGroupBudgeted) LedgerBlue.copy(alpha = 0.45f) else LedgerBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (item.isGroupBudgeted) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = null,
                        tint = if (item.isGroupBudgeted) LedgerBlue else LedgerCoral,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (item.isGroupBudgeted) "Group Set" else "Group Limit",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (item.isGroupBudgeted) LedgerBlue else LedgerTextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (item.unbudgetedLedgers.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item.unbudgetedLedgers.forEach { ledger ->
                    Surface(
                        onClick = { onSetLedgerLimit(ledger.name) },
                        shape = RoundedCornerShape(8.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerDivider),
                        modifier = Modifier.testTag("budget_set_ledger_${item.category.id}_${ledger.name}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = "Set limit for ${ledger.name}",
                                tint = LedgerAmber,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = ledger.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ledger.spent > 0.0) {
                                com.example.ui.components.FitText(
                                    text = LedgerFormatters.formatLakhs(ledger.spent, symbol),
                                    style = TabularAmountStyle.copy(fontSize = 11.sp),
                                    color = LedgerTextMuted,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Start
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetBudgetLimitDialog(
    target: BudgetTarget,
    existingBudget: Budget?,
    spentThisMonth: Double,
    monthLabel: String,
    symbol: String,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
    onRemove: () -> Unit
) {
    var limitText by remember(target.uniqueKey, existingBudget) {
        val initial = existingBudget?.monthlyLimit?.takeIf { it > 0.0 }
        mutableStateOf(
            if (initial != null) {
                if (initial % 1.0 == 0.0) initial.toLong().toString() else initial.toString()
            } else ""
        )
    }
    var showRemoveConfirm by remember { mutableStateOf(false) }

    val quickPresets = remember(spentThisMonth) {
        val base = mutableListOf<Long>()
        if (spentThisMonth > 0.0) {
            val roundedUp = (ceil(spentThisMonth / 500.0) * 500.0).toLong().coerceAtLeast(500L)
            base.add(roundedUp)
        }
        listOf(1000L, 2500L, 5000L, 10000L, 25000L).forEach { v ->
            if (v !in base && base.size < 4) base.add(v)
        }
        base.sorted()
    }

    val parsedAmount = limitText.trim().toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(LedgerFormatters.parseColorHex(target.category.colorHex))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${target.displayTitle} Budget",
                        color = LedgerTextPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (target.isLedgerLevel) {
                            "Expense Ledger • ${target.category.name}"
                        } else {
                            "Expense Group"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Spent in $monthLabel: ${LedgerFormatters.formatWholeAmount(spentThisMonth, symbol)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LedgerTextSecondary
                )
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isDigit() || it == '.' }
                        if (filtered.count { it == '.' } <= 1) limitText = filtered.take(12)
                    },
                    label = { Text("Monthly Spending Limit") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    visualTransformation = IndianNumberVisualTransformation,
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("budget_limit_input")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPresets.forEach { preset ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = LedgerSurfaceElevated,
                            border = BorderStroke(1.dp, LedgerBorder),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { limitText = preset.toString() }
                        ) {
                            Text(
                                text = LedgerFormatters.formatWholeAmount(preset.toDouble(), symbol),
                                style = MaterialTheme.typography.labelMedium,
                                color = LedgerTextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                if (parsedAmount > 0.0) {
                    val projectedDiff = parsedAmount - spentThisMonth
                    val isOverNow = projectedDiff < -0.004
                    Text(
                        text = if (isOverNow) {
                            "Already over this limit by ${LedgerFormatters.formatWholeAmount(-projectedDiff, symbol)} in $monthLabel"
                        } else {
                            "Remaining headroom in $monthLabel: ${LedgerFormatters.formatWholeAmount(projectedDiff, symbol)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isOverNow) LedgerCoral else LedgerGreen
                    )
                }
                if (existingBudget != null) {
                    OutlinedButton(
                        onClick = { showRemoveConfirm = true },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, LedgerCoral.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerCoral),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("budget_remove_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Remove Budget Limit", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(parsedAmount) },
                enabled = parsedAmount > 0.0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LedgerAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("budget_save_button")
            ) {
                Text("Save", fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )

    if (showRemoveConfirm) {
        ConfirmDestructiveDialog(
            title = "Remove Budget Limit?",
            message = "Remove the monthly spending limit for \"${target.displayTitle}\"?",
            confirmLabel = "Remove",
            confirmTestTag = "confirm_remove_budget_button",
            onConfirm = {
                showRemoveConfirm = false
                onRemove()
            },
            onDismiss = { showRemoveConfirm = false }
        )
    }
}

private enum class BudgetPickerScope(val label: String) {
    ALL("All"),
    GROUPS("Groups"),
    LEDGERS("Ledgers")
}

private data class BudgetPickerOption(
    val target: BudgetTarget,
    val spentThisMonth: Double,
    val existingLimit: Double?
)

@Composable
private fun BudgetTargetPickerDialog(
    bundle: LedgerDataBundle,
    summary: MonthlyBudgetSummary,
    monthLabel: String,
    symbol: String,
    onDismiss: () -> Unit,
    onSelectTarget: (BudgetTarget) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var scopeFilter by com.example.ui.components.rememberPersistedEnum("budget_picker_scope", BudgetPickerScope.ALL)

    val options = remember(bundle.categories, bundle.budgets, summary, searchQuery, scopeFilter) {
        val activeBudgetMap = bundle.budgets
            .filter { it.monthlyLimit > 0.0 }
            .associateBy { Budget.buildDocId(it.categoryId, it.subcategory) }

        val spentMap = buildMap<String, Double> {
            summary.budgetedItems.forEach { put(it.uniqueKey, it.spent) }
            summary.unbudgetedItems.forEach { unb ->
                putIfAbsent(Budget.buildDocId(unb.category.id, null), unb.spent)
                unb.unbudgetedLedgers.forEach { led ->
                    putIfAbsent(Budget.buildDocId(unb.category.id, led.name), led.spent)
                }
            }
        }

        val allTargets = mutableListOf<BudgetPickerOption>()
        bundle.categories
            .filter { it.categoryType() == CategoryType.EXPENSE }
            .sortedBy { it.sortOrder }
            .forEach { cat ->
                val groupTarget = BudgetTarget(category = cat, subcategory = null)
                allTargets.add(
                    BudgetPickerOption(
                        target = groupTarget,
                        spentThisMonth = spentMap[groupTarget.uniqueKey] ?: 0.0,
                        existingLimit = activeBudgetMap[groupTarget.uniqueKey]?.monthlyLimit
                    )
                )
                val knownSubcategories = linkedMapOf<String, String>()
                cat.subcategories.forEach { raw ->
                    val clean = raw.trim()
                    if (clean.isNotEmpty()) knownSubcategories.putIfAbsent(clean.lowercase(), clean)
                }
                summary.budgetedItems
                    .filter { it.category.id == cat.id && it.isLedgerLevel }
                    .forEach { item ->
                        val clean = item.normalizedSubcategory.orEmpty()
                        if (clean.isNotEmpty()) knownSubcategories.putIfAbsent(clean.lowercase(), clean)
                    }
                summary.unbudgetedItems
                    .firstOrNull { it.category.id == cat.id }
                    ?.unbudgetedLedgers
                    ?.forEach { led ->
                        val clean = led.name.trim()
                        if (clean.isNotEmpty()) knownSubcategories.putIfAbsent(clean.lowercase(), clean)
                    }

                knownSubcategories.values.forEach { sub ->
                    val ledgerTarget = BudgetTarget(category = cat, subcategory = sub)
                    allTargets.add(
                        BudgetPickerOption(
                            target = ledgerTarget,
                            spentThisMonth = spentMap[ledgerTarget.uniqueKey] ?: 0.0,
                            existingLimit = activeBudgetMap[ledgerTarget.uniqueKey]?.monthlyLimit
                        )
                    )
                }
            }

        val q = searchQuery.trim().lowercase()
        allTargets.filter { opt ->
            val scopeMatch = when (scopeFilter) {
                BudgetPickerScope.ALL -> true
                BudgetPickerScope.GROUPS -> !opt.target.isLedgerLevel
                BudgetPickerScope.LEDGERS -> opt.target.isLedgerLevel
            }
            val queryMatch = q.isEmpty() ||
                opt.target.displayTitle.lowercase().contains(q) ||
                opt.target.category.name.lowercase().contains(q)
            scopeMatch && queryMatch
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Column {
                Text(
                    text = "Select Category or Ledger",
                    color = LedgerTextPrimary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Choose an Expense Group or Ledger for $monthLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it.take(48) },
                    placeholder = { Text("Search category or ledger...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = LedgerTextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = LedgerTextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("budget_picker_search")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BudgetPickerScope.entries.forEach { scope ->
                        val selected = scopeFilter == scope
                        Surface(
                            onClick = { scopeFilter = scope },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected) LedgerCoral.copy(alpha = 0.16f) else LedgerSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) LedgerCoral else LedgerBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = scope.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                                    color = if (selected) LedgerCoral else LedgerTextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (options.isEmpty()) {
                    Text(
                        text = "No matching expense groups or ledgers found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextMuted,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(options, key = { it.target.uniqueKey }) { opt ->
                            val dotColor = LedgerFormatters.parseColorHex(opt.target.category.colorHex)
                            Surface(
                                onClick = { onSelectTarget(opt.target) },
                                shape = RoundedCornerShape(10.dp),
                                color = LedgerSurfaceElevated,
                                border = BorderStroke(1.dp, LedgerDivider),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("budget_picker_item_${opt.target.uniqueKey}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = opt.target.displayTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = LedgerTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(if (opt.target.isLedgerLevel) "Ledger • ${opt.target.category.name}" else "Expense Group")
                                                if (opt.spentThisMonth > 0.0) {
                                                    append(" • Spent ${LedgerFormatters.formatWholeAmount(opt.spentThisMonth, symbol)}")
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = LedgerTextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (opt.existingLimit != null) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = LedgerBlue.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = LedgerFormatters.formatWholeAmount(opt.existingLimit, symbol),
                                                style = TabularAmountStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                                color = LedgerBlue,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = "Set limit",
                                            tint = LedgerCoral,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = LedgerTextSecondary)
            }
        }
    )
}

@Composable
private fun BudgetPdfExportDialog(
    monthLabel: String,
    summary: MonthlyBudgetSummary,
    symbol: String,
    isExporting: Boolean,
    onDismiss: () -> Unit,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(LedgerBlue.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        tint = LedgerBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Export Budget PDF",
                        color = LedgerTextPrimary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "$monthLabel • External Review Report",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextSecondary
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Generate a formatted A4 PDF containing $monthLabel budget limits, actual spending, progress status, and unbudgeted expense reconciliation.",
                    style = MaterialTheme.typography.bodySmall,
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
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PdfPreviewRow("Period", monthLabel, LedgerTextPrimary)
                        PdfPreviewRow("Active Limits", "${summary.budgetedItems.size} categories / ledgers", LedgerTextPrimary)
                        PdfPreviewRow(
                            "Total Budgeted",
                            LedgerFormatters.formatLakhs(summary.totalBudgeted, symbol),
                            LedgerTextPrimary
                        )
                        PdfPreviewRow(
                            "Spent (Budgeted)",
                            "${LedgerFormatters.formatLakhs(summary.totalSpentInBudgeted, symbol)} (${summary.overallPercentInt}%)",
                            budgetStatusColor(summary.overallRatio, summary.isOverBudget)
                        )
                        PdfPreviewRow(
                            "Alerts",
                            "${summary.overBudgetCount} over limit • ${summary.nearLimitCount} near limit",
                            if (summary.overBudgetCount > 0) LedgerCoral else LedgerTextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = onSavePdf,
                    enabled = !isExporting,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LedgerAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("budget_save_pdf_button")
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save PDF Report (.pdf)", fontWeight = FontWeight.Medium)
                }

                OutlinedButton(
                    onClick = onSharePdf,
                    enabled = !isExporting,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, LedgerBlue.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LedgerBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("budget_share_pdf_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share PDF Report (.pdf)", fontWeight = FontWeight.Medium)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isExporting) {
                Text("Cancel", color = LedgerTextMuted)
            }
        }
    )
}

@Composable
private fun PdfPreviewRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = LedgerTextMuted
        )
        com.example.ui.components.FitText(
            text = value,
            style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            color = valueColor,
            textAlign = androidx.compose.ui.text.style.TextAlign.Start
        )
    }
}
