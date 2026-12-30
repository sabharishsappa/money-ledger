package com.example.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import com.example.ui.theme.LedgerAccent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Account
import com.example.data.AccountNature
import com.example.data.LedgerTransaction
import com.example.data.ReportPeriodMode
import com.example.data.TransactionType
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
import com.example.util.LedgerFormatters
import com.example.viewmodel.CreditCardReportCalculator
import com.example.viewmodel.FilterState
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import com.example.viewmodel.NetWorthAccountSnapshot
import com.example.viewmodel.NetWorthPeriodPoint
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong

private enum class AvailableReport(val title: String) {
    INSIGHTS("Monthly Insights"),
    STATS("Stats"),
    NET_WORTH("Net Worth"),
    CREDIT_CARDS("Credit Cards"),
    MONTHLY_BUDGET("Monthly Budget"),
    INCOME_ANALYTICS("Income Analytics"),
    EXPENSE_ANALYTICS("Expense Analytics"),
    TAGGING_TRANSACTIONS("Transactions Details")
}

@Composable
fun ReportsScreen(
    bundle: LedgerDataBundle,
    filter: FilterState,
    viewModel: LedgerViewModel,
    onSelectAccount: (Account) -> Unit,
    onEditTransaction: (LedgerTransaction) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val symbol = bundle.settings.mainCurrencySymbol

    // Saveable so an opened report is still open after visiting an entry and coming back.
    var openedReport by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<AvailableReport?>(null) }
    var periodMode by com.example.ui.components.rememberPersistedEnum("reports_period_mode", ReportPeriodMode.MONTHLY)
    var showPeriodDropdown by remember { mutableStateOf(false) }
    var selectedIndex by remember { mutableIntStateOf(-1) }

    BackHandler(enabled = openedReport != null) {
        openedReport = null
    }

    val needNetWorthSeries = openedReport == null || openedReport == AvailableReport.NET_WORTH
    // Each figure is worked out the first time it is shown and then kept, so coming back from a
    // report to the list is instant.
    val seriesLazy = remember(
        bundle.accounts,
        bundle.accountGroups,
        bundle.mainGroups,
        bundle.transactionsSortedChronological,
        periodMode
    ) {
        lazy { viewModel.computeNetWorthSeries(bundle, periodMode) }
    }
    val series = if (needNetWorthSeries) seriesLazy.value else emptyList()
    val statsPreviewLazy = remember(
        bundle.transactions,
        bundle.categories,
        bundle.settings.weeklyStartDay,
        filter.statsPeriodType,
        filter.statsIsExpenseTab,
        filter.selectedYear,
        filter.selectedMonth,
        filter.statsWeekOffset,
        filter.customStartEpochDay,
        filter.customEndEpochDay
    ) {
        lazy { viewModel.computeStats(bundle, filter) }
    }
    val statsPreview = if (openedReport == null) statsPreviewLazy.value else Triple(0.0, 0.0, emptyList())
    // Credit Cards and Monthly Budget are no longer listed in Reports (budgets stay under More).
    val (incomeAnalyticsPreview, expenseAnalyticsPreview) = remember(bundle.transactions) {
        run {
            var inc = 0.0
            var exp = 0.0
            bundle.transactions.forEach { tx ->
                when (tx.txType()) {
                    TransactionType.INCOME -> inc += tx.amount
                    TransactionType.EXPENSE -> exp += tx.amount
                    TransactionType.TRANSFER -> Unit
                }
            }
            inc to exp
        }
    }

    LaunchedEffect(periodMode, series.size) {
        if (series.isNotEmpty()) {
            selectedIndex = series.lastIndex
        }
    }

    val safeSelectedIdx = if (selectedIndex in series.indices) {
        selectedIndex
    } else {
        (series.size - 1).coerceAtLeast(0)
    }
    val selectedPoint = series.getOrNull(safeSelectedIdx)
    val creditCardReport = if (openedReport != AvailableReport.CREDIT_CARDS) null else remember(bundle, periodMode, series) {
        CreditCardReportCalculator.computeSeries(bundle, periodMode, series)
    }
    val creditCardSummaries = remember(bundle, creditCardReport, safeSelectedIdx) {
        val period = creditCardReport?.periods?.getOrNull(safeSelectedIdx)
        if (creditCardReport == null || period == null) emptyList() else CreditCardReportCalculator.summarize(
            bundle, creditCardReport.cards, period.startEpochDay, period.endEpochDay
        )
    }
    val includedCount = bundle.netWorthIncludedAccounts.size
    val excludedCount = bundle.netWorthExcludedAccounts.size

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerBackground)
                .padding(
                    start = if (openedReport != null) 12.dp else 20.dp,
                    end = 16.dp,
                    top = if (openedReport != null) 8.dp else 10.dp,
                    bottom = if (openedReport != null) 6.dp else 10.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (openedReport != null) {
                Surface(
                    shape = CircleShape,
                    color = LedgerSurface,
                    border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable { openedReport = null }
                        .testTag("reports_detail_back_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to reports list",
                            tint = LedgerTextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (openedReport != null) 12.dp else 0.dp, end = 8.dp)
            ) {
                Text(
                    text = openedReport?.title ?: "Reports",
                    style = if (openedReport == null) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when (openedReport) {
                        null -> "6 reports available • Amounts in Lakhs"
                        AvailableReport.INSIGHTS -> "Savings, pace, movers & trends • In Lakhs"
                        AvailableReport.STATS -> "Income & expense breakdown • In Lakhs"
                        AvailableReport.NET_WORTH ->
                            series.lastOrNull()?.let { "Net Worth • Till ${it.fullLabel} (in Lakhs)" } ?: "Net Worth Summary (in Lakhs)"
                        AvailableReport.MONTHLY_BUDGET -> "Category spending limits • In Lakhs"
                        AvailableReport.INCOME_ANALYTICS -> "Monthly income columns by category • In Lakhs"
                        AvailableReport.EXPENSE_ANALYTICS -> "Monthly expense columns by category • In Lakhs"
                        AvailableReport.CREDIT_CARDS -> "Credit card spending, payments & dues"
                        AvailableReport.TAGGING_TRANSACTIONS -> "Transaction entries & selectable fields • In Lakhs"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Monthly / Yearly Dropdown Selector (shown inside Net Worth report)
            if (openedReport == AvailableReport.NET_WORTH || openedReport == AvailableReport.CREDIT_CARDS) {
                val chevronRot by animateFloatAsState(
                    targetValue = if (showPeriodDropdown) 180f else 0f,
                    animationSpec = LedgerMotion.quickSpring(),
                    label = "reports_dropdown_chevron"
                )
                Box {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LedgerSurfaceElevated,
                        border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showPeriodDropdown = true }
                            .testTag("reports_period_dropdown")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = periodMode.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = LedgerTextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Select report period",
                                tint = LedgerTextSecondary,
                                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = chevronRot }
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showPeriodDropdown,
                        onDismissRequest = { showPeriodDropdown = false },
                        containerColor = LedgerSurfaceElevated
                    ) {
                        ReportPeriodMode.entries.forEach { mode ->
                            val active = periodMode == mode
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = mode.label,
                                        color = if (active) LedgerAccent else LedgerTextPrimary,
                                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
                                    )
                                },
                                trailingIcon = if (active) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Selected",
                                            tint = LedgerAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    periodMode = mode
                                    showPeriodDropdown = false
                                },
                                modifier = Modifier.testTag("reports_mode_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }


        AnimatedContent(
            targetState = openedReport,
            transitionSpec = {
                val goingBack = targetState == null
                LedgerMotion.pushPopTransform(goingBack = goingBack)
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "reports_navigation_content"
        ) { report ->
            when (report) {
                null -> {
                    val latestNetWorth = series.lastOrNull()?.netWorth
                    val latestNetColor = when {
                        latestNetWorth == null -> LedgerTextSecondary
                        latestNetWorth.roundToLong() < 0L -> LedgerCoral
                        latestNetWorth.roundToLong() > 0L -> LedgerGreen
                        else -> LedgerTextPrimary
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item(key = "available_reports_list") {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth()
                            ) {
                                MonthlyInsightsPreviewCard(
                                    bundle = bundle,
                                    onOpen = { openedReport = AvailableReport.INSIGHTS },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                )
                                val statsPreviewAmount = if (filter.statsIsExpenseTab) {
                                    statsPreview.second
                                } else {
                                    statsPreview.first
                                }
                                val entryCount = bundle.transactions.size
                                val tiles = listOf(
                                    ReportTileSpec(
                                        icon = Icons.Filled.AutoAwesome, tint = LedgerAccent, title = "Monthly Insights",
                                        subtitle = "Savings rate, pace, movers & trend", preview = null, previewColor = LedgerAccent,
                                        tag = "reports_list_item_insights", onClick = { openedReport = AvailableReport.INSIGHTS }
                                    ),
                                    ReportTileSpec(
                                        icon = Icons.Filled.PieChart, tint = LedgerAmber, title = "Stats",
                                        subtitle = "Pie chart by category",
                                        preview = if (statsPreviewAmount > 0.0) LedgerFormatters.formatLakhs(statsPreviewAmount, symbol) else null,
                                        previewColor = if (filter.statsIsExpenseTab) LedgerCoral else LedgerBlue,
                                        tag = "reports_list_item_stats", onClick = { openedReport = AvailableReport.STATS }
                                    ),
                                    ReportTileSpec(
                                        icon = Icons.Filled.AccountBalance, tint = LedgerBlue, title = "Net Worth",
                                        subtitle = "Assets vs liabilities",
                                        preview = if (bundle.activeAccounts.isNotEmpty() && latestNetWorth != null) {
                                            LedgerFormatters.formatLakhs(latestNetWorth, symbol, showNegativeSign = true)
                                        } else null,
                                        previewColor = latestNetColor,
                                        tag = "reports_list_item_net_worth", onClick = { openedReport = AvailableReport.NET_WORTH }
                                    ),
                                    ReportTileSpec(
                                        icon = Icons.AutoMirrored.Filled.TrendingUp, tint = LedgerBlue, title = "Income Analytics",
                                        subtitle = "Monthly columns & trends",
                                        preview = if (incomeAnalyticsPreview > 0.0) LedgerFormatters.formatLakhs(incomeAnalyticsPreview, symbol) else null,
                                        previewColor = LedgerBlue,
                                        tag = "reports_list_item_income_analytics", onClick = { openedReport = AvailableReport.INCOME_ANALYTICS }
                                    ),
                                    ReportTileSpec(
                                        icon = Icons.AutoMirrored.Filled.TrendingDown, tint = LedgerCoral, title = "Expense Analytics",
                                        subtitle = "Monthly columns & trends",
                                        preview = if (expenseAnalyticsPreview > 0.0) LedgerFormatters.formatLakhs(expenseAnalyticsPreview, symbol) else null,
                                        previewColor = LedgerCoral,
                                        tag = "reports_list_item_expense_analytics", onClick = { openedReport = AvailableReport.EXPENSE_ANALYTICS }
                                    ),
                                    ReportTileSpec(
                                        icon = Icons.Filled.ReceiptLong, tint = LedgerAmber, title = "Transactions Details",
                                        subtitle = "Entries, grouping & fields",
                                        preview = if (entryCount > 0) "$entryCount ${if (entryCount == 1) "entry" else "entries"}" else null,
                                        previewColor = LedgerAmber,
                                        tag = "reports_list_item_transactions_details", onClick = { openedReport = AvailableReport.TAGGING_TRANSACTIONS }
                                    )
                                )
                                com.example.ui.components.SectionLabel(text = "All reports", trailing = "${tiles.size} reports")
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(LedgerSurface)
                                        .border(1.dp, LedgerBorder.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                                ) {
                                    tiles.forEachIndexed { i, spec ->
                                        ReportTile(spec = spec, modifier = Modifier.fillMaxWidth())
                                        if (i < tiles.lastIndex) HorizontalDivider(
                                            color = LedgerDivider.copy(alpha = 0.6f),
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(start = 62.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = "Select a report to view charts and detailed breakdowns.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LedgerTextMuted,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }

                AvailableReport.INSIGHTS -> {
                    MonthlyInsightsContent(
                        bundle = bundle,
                        initialYear = filter.selectedYear,
                        initialMonth = filter.selectedMonth,
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AvailableReport.STATS -> {
                    StatsScreen(
                        bundle = bundle,
                        filter = filter,
                        viewModel = viewModel,
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AvailableReport.MONTHLY_BUDGET -> {
                    MonthlyBudgetContent(
                        bundle = bundle,
                        viewModel = viewModel,
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AvailableReport.INCOME_ANALYTICS -> {
                    IncomeExpenseAnalyticsContent(
                        bundle = bundle,
                        isExpense = false,
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AvailableReport.EXPENSE_ANALYTICS -> {
                    IncomeExpenseAnalyticsContent(
                        bundle = bundle,
                        isExpense = true,
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AvailableReport.CREDIT_CARDS -> {
                    CreditCardReportContent(
                        hasCards = creditCardReport?.cards.orEmpty().isNotEmpty(),
                        periods = creditCardReport?.periods.orEmpty(),
                        selectedIndex = safeSelectedIdx,
                        summaries = creditCardSummaries,
                        symbol = symbol,
                        mode = periodMode,
                        onSelectIndex = { idx -> selectedIndex = idx },
                        onSelectAccount = onSelectAccount
                    )
                }

                AvailableReport.TAGGING_TRANSACTIONS -> {
                    TaggingTransactionsReportContent(
                        bundle = bundle,
                        onEditTransaction = onEditTransaction,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                AvailableReport.NET_WORTH -> {
                    if (bundle.activeAccounts.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Filled.AccountBalance,
                                    contentDescription = null,
                                    tint = LedgerTextMuted,
                                    modifier = Modifier.size(56.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No accounts for Net Worth",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = LedgerTextPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Create accounts in the Accounts tab and enable \"Include in Net Worth\" to view your balance history.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = LedgerTextSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Hero Net Worth KPI Card for Selected Period
                            if (selectedPoint != null) {
                                item(key = "net_worth_kpi", contentType = "kpi_card") {
                                    NetWorthHeroCard(
                                        point = selectedPoint,
                                        symbol = symbol,
                                        includedCount = includedCount,
                                        excludedCount = excludedCount,
                                        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                                    )
                                }
                            }

                            // Dual-Color Split Bar Chart (Assets vs Liabilities + Net Worth Line)
                            item(key = "net_worth_bar_chart", contentType = "chart_card") {
                                NetWorthChartCard(
                                    series = series,
                                    selectedIndex = safeSelectedIdx,
                                    symbol = symbol,
                                    mode = periodMode,
                                    onSelectIndex = { idx -> selectedIndex = idx },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                                )
                            }

                            // Period Breakdown Table (Monthly or Yearly rows)
                            item(key = "period_table_card", contentType = "table_card") {
                                NetWorthPeriodTableCard(
                                    series = series,
                                    selectedIndex = safeSelectedIdx,
                                    symbol = symbol,
                                    mode = periodMode,
                                    onSelectIndex = { idx -> selectedIndex = idx },
                                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                                )
                            }

                            // Main group -> Sub group -> Ledger breakdown of current balances
                            item(key = "net_worth_hierarchy", contentType = "hierarchy_card") {
                                val coralColor = LedgerCoral
                                val blueColor = LedgerBlue
                                val roots = remember(bundle.accountHierarchy, coralColor, blueColor) {
                                    bundle.accountHierarchy.mapNotNull { entry ->
                                        val subs = entry.subGroups.filter { it.accounts.isNotEmpty() }
                                        if (subs.isEmpty()) return@mapNotNull null
                                        val isLiab = entry.mainGroup.accountNature() == com.example.data.AccountNature.LIABILITY
                                        val natureColor = if (isLiab) coralColor else blueColor
                                        fun colorFor(v: Double) = if (v.roundToLong() < 0L) coralColor else natureColor
                                        val total = subs.sumOf { it.subtotal }
                                        com.example.ui.components.HierarchyNode(
                                            id = "mg_${entry.mainGroup.id}",
                                            name = entry.mainGroup.name,
                                            amount = total,
                                            amountColor = colorFor(total),
                                            accent = natureColor,
                                            subtitle = "${subs.size} sub ${if (subs.size == 1) "group" else "groups"}",
                                            children = subs.map { sec ->
                                                com.example.ui.components.HierarchyNode(
                                                    id = "sg_${sec.group.id}",
                                                    name = sec.group.name,
                                                    amount = sec.subtotal,
                                                    amountColor = colorFor(sec.subtotal),
                                                    accent = natureColor,
                                                    subtitle = "${sec.accounts.size} ${if (sec.accounts.size == 1) "ledger" else "ledgers"}",
                                                    children = sec.accounts.map { awb ->
                                                        com.example.ui.components.HierarchyNode(
                                                            id = "acc_${awb.account.id}",
                                                            name = awb.account.name,
                                                            amount = awb.balance,
                                                            amountColor = colorFor(awb.balance),
                                                            accent = natureColor
                                                        )
                                                    }
                                                )
                                            }
                                        )
                                    }
                                }
                                if (roots.isNotEmpty()) {
                                    com.example.ui.components.HierarchyBreakdownCard(
                                        title = "Current balances by group",
                                        roots = roots,
                                        symbol = symbol,
                                        onLedgerClick = { node ->
                                            if (node.id.startsWith("acc_")) {
                                                bundle.accounts.firstOrNull { it.id == node.id.removePrefix("acc_") }
                                                    ?.let(onSelectAccount)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportListItemRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    previewValue: String?,
    previewColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconTint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (previewValue != null) {
            Spacer(modifier = Modifier.width(8.dp))
            com.example.ui.components.FitText(
                text = previewValue,
                style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = previewColor,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = LedgerTextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun NetWorthHeroCard(
    point: NetWorthPeriodPoint,
    symbol: String,
    includedCount: Int,
    excludedCount: Int,
    modifier: Modifier = Modifier
) {
    val targetNetColor = when {
        point.netWorth.roundToLong() < 0L -> LedgerCoral
        point.netWorth.roundToLong() > 0L -> LedgerGreen
        else -> LedgerTextPrimary
    }
    val netColor by animateColorAsState(
        targetValue = targetNetColor,
        animationSpec = LedgerMotion.microTween(120),
        label = "net_worth_color"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurfaceElevated,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier.testTag("reports_net_worth_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Net Worth • ${point.fullLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Text(
                    text = if (excludedCount > 0) {
                        "$includedCount incl. • $excludedCount excl."
                    } else {
                        "$includedCount accounts"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            AnimatedContent(
                targetState = LedgerFormatters.formatLakhs(point.netWorth, symbol, showNegativeSign = true),
                transitionSpec = { LedgerMotion.fastFadeTransform() },
                label = "net_worth_value_anim"
            ) { formattedNet ->
                com.example.ui.components.FitText(
                    text = formattedNet,
                    style = TabularAmountStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                    color = netColor,
                    modifier = Modifier.testTag("reports_net_worth_value")
                ,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Start
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = LedgerDivider)
            Spacer(modifier = Modifier.height(9.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(LedgerBlue)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Assets", style = MaterialTheme.typography.labelSmall, color = LedgerTextSecondary)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(point.assets, symbol, showNegativeSign = true),
                        style = TabularAmountStyle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                        color = if (point.assets.roundToLong() < 0L) LedgerCoral else LedgerBlue,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(LedgerCoral)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Liabilities", style = MaterialTheme.typography.labelSmall, color = LedgerTextSecondary)
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(point.liabilities, symbol, showNegativeSign = true),
                        style = TabularAmountStyle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                        color = LedgerCoral,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                }
            }
        }
    }
}

@Composable
private fun NetWorthChartCard(
    series: List<NetWorthPeriodPoint>,
    selectedIndex: Int,
    symbol: String,
    mode: ReportPeriodMode,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Memoize axis scale calculation so recompositions don't scan series repeatedly
    val axisMetrics = remember(series) {
        val maxPosRaw = series.maxOfOrNull {
            maxOf(it.assets, -it.liabilities, it.netWorth, 0.0)
        } ?: 0.0
        val maxNegRaw = series.maxOfOrNull {
            maxOf(it.liabilities, -it.assets, -it.netWorth, 0.0)
        } ?: 0.0
        val nicePos = niceCeiling(maxPosRaw)
        val niceNeg = if (maxNegRaw > 0.5) niceCeiling(maxNegRaw) else 0.0
        val totalSpan = (nicePos + niceNeg).coerceAtLeast(1.0)
        val zeroRatioFromTop = (nicePos / totalSpan).toFloat().coerceIn(0.08f, 0.96f)
        listOf(nicePos, niceNeg, totalSpan, zeroRatioFromTop.toDouble())
    }
    val nicePos = axisMetrics[0]
    val niceNeg = axisMetrics[1]
    val totalSpan = axisMetrics[2]
    val zeroRatioFromTop = axisMetrics[3].toFloat()

    // Smooth chart growth animation when switching Monthly / Yearly
    val animProgress = remember { Animatable(0f) }
    val autoScrollKey = "${mode.name}_${series.size}_${series.lastOrNull()?.key}"
    LaunchedEffect(autoScrollKey) {
        animProgress.snapTo(0f)
        animProgress.animateTo(
            targetValue = 1f,
            animationSpec = LedgerMotion.chartTween(280)
        )
    }

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
    val trendPath = remember { Path() }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            val chartHeight = (maxWidth * 0.52f).coerceIn(176.dp, 232.dp)
            val yAxisWidth = if (maxWidth < 360.dp) 48.dp else 54.dp
            val scrollState = rememberScrollState()
            var lastAutoScrolledKey by remember { mutableStateOf("") }

            LaunchedEffect(autoScrollKey, scrollState.maxValue) {
                if (lastAutoScrolledKey != autoScrollKey && scrollState.maxValue < Int.MAX_VALUE) {
                    scrollState.scrollTo(scrollState.maxValue)
                    lastAutoScrolledKey = autoScrollKey
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                // Header & Legend
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Assets vs Liabilities",
                        style = MaterialTheme.typography.titleSmall,
                        color = LedgerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LegendPill(color = LedgerBlue, label = "Assets", isCircle = false)
                        LegendPill(color = LedgerCoral, label = "Liab.", isCircle = false)
                        LegendPill(color = LedgerAmber, label = "Net", isCircle = true)
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Latest on right • scroll horizontally for earlier ${if (mode == ReportPeriodMode.MONTHLY) "months" else "years"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeight + 26.dp)
                ) {
                    // Fixed Left Y-Axis Labels
                    Box(
                        modifier = Modifier
                            .width(yAxisWidth)
                            .height(chartHeight)
                            .padding(end = 6.dp)
                    ) {
                    Text(
                        text = LedgerFormatters.formatAxisLakhs(nicePos, symbol),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = LedgerTextMuted,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                    // Hide the bottom (negative) label when it would sit on top of the "0" label.
                    val roomBelowZero = chartHeight - chartHeight * zeroRatioFromTop
                    if (niceNeg > 0.0) {
                        Text(
                            text = "0",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextSecondary,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = (chartHeight * zeroRatioFromTop - 7.dp).coerceAtLeast(0.dp))
                        )
                        if (roomBelowZero >= 20.dp) Text(
                            text = LedgerFormatters.formatAxisLakhs(-niceNeg, symbol),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerCoral,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    } else {
                        Text(
                            text = LedgerFormatters.formatAxisLakhs(nicePos / 2.0, symbol),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextMuted,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                        Text(
                            text = "0",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextSecondary,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomEnd)
                        )
                    }
                }

                // Bar Chart Canvas + X-Axis Labels
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    // A whole number of slots fills the visible width, so no month label is cut in half
                    // at the edge when the chart is scrolled to the latest period.
                    val minSlot = if (mode == ReportPeriodMode.MONTHLY) 54.dp else 58.dp
                    val visibleSlots = (maxWidth / minSlot).toInt().coerceAtLeast(1)
                    val slotWidthDp = maxOf(maxWidth / visibleSlots, maxWidth / series.size.coerceAtLeast(1))
                    val totalChartWidth = slotWidthDp * series.size.coerceAtLeast(1)

                    val chartDividerColor = LedgerDivider
                    val chartHighlightColor = LedgerSurfaceHighlight
                    val chartBlueColor = LedgerBlue
                    val chartCoralColor = LedgerCoral
                    val chartBorderColor = LedgerBorder
                    val chartAmberColor = LedgerAmber
                    val chartSurfaceColor = LedgerSurface

                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .horizontalScroll(scrollState)
                    ) {
                        Canvas(
                            modifier = Modifier
                                .width(totalChartWidth)
                                .height(chartHeight)
                                .testTag("reports_net_worth_bar_canvas")
                                .pointerInput(series) {
                                    detectTapGestures { offset ->
                                        if (series.isNotEmpty()) {
                                            val slotPx = size.width.toFloat() / series.size
                                            val idx = (offset.x / slotPx).toInt().coerceIn(0, series.lastIndex)
                                            onSelectIndex(idx)
                                        }
                                    }
                                }
                        ) {
                            if (series.isEmpty()) return@Canvas
                            val progress = animProgress.value
                            val topPad = 10.dp.toPx()
                            val bottomPad = 10.dp.toPx()
                            val plotHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                            val zeroY = topPad + plotHeight * zeroRatioFromTop
                            val pxPerUnit = plotHeight / totalSpan.toFloat()
                            val slotPx = size.width / series.size
                            val barWidth = (slotPx * 0.48f).coerceIn(10.dp.toPx(), 28.dp.toPx())
                            val cornerPx = 5.5.dp.toPx()

                            // Horizontal Gridlines
                            drawLine(
                                color = chartDividerColor.copy(alpha = 0.6f),
                                start = Offset(0f, topPad),
                                end = Offset(size.width, topPad),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dashEffect
                            )
                            if (niceNeg <= 0.0) {
                                val midY = topPad + plotHeight * 0.5f
                                drawLine(
                                    color = chartDividerColor.copy(alpha = 0.5f),
                                    start = Offset(0f, midY),
                                    end = Offset(size.width, midY),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect
                                )
                            } else {
                                drawLine(
                                    color = chartDividerColor.copy(alpha = 0.6f),
                                    start = Offset(0f, topPad + plotHeight),
                                    end = Offset(size.width, topPad + plotHeight),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect
                                )
                            }

                            // Selected Period Column Highlight
                            if (selectedIndex in series.indices) {
                                val selX = selectedIndex * slotPx
                                drawRoundRect(
                                    color = chartHighlightColor.copy(alpha = 0.55f),
                                    topLeft = Offset(selX + 2.dp.toPx(), 0f),
                                    size = Size(slotPx - 4.dp.toPx(), size.height),
                                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                )
                            }

                            // Draw Assets (Blue) & Liabilities (Coral) split bars with smooth growth reveal
                            val netPoints = ArrayList<Offset>(series.size)
                            series.forEachIndexed { idx, pt ->
                                val centerX = idx * slotPx + slotPx / 2f
                                val barLeft = centerX - barWidth / 2f

                                val assetVal = pt.assets.toFloat() * progress
                                val liabVal = pt.liabilities.toFloat() * progress
                                val assetPx = abs(assetVal) * pxPerUnit
                                val liabPx = abs(liabVal) * pxPerUnit

                                val bothUp = assetVal > 0f && liabVal < 0f
                                val bothDown = assetVal < 0f && liabVal > 0f
                                val splitSideBySide = (bothUp || bothDown) && assetPx > 0.5f && liabPx > 0.5f
                                val subBarW = if (splitSideBySide) (barWidth - 2.dp.toPx()) / 2f else barWidth
                                val assetLeft = barLeft
                                val liabLeft = if (splitSideBySide) barLeft + subBarW + 2.dp.toPx() else barLeft

                                if (assetPx > 0.5f) {
                                    val topY = if (assetVal >= 0f) zeroY - assetPx else zeroY
                                    drawRoundRect(
                                        color = if (idx == selectedIndex) chartBlueColor else chartBlueColor.copy(alpha = 0.78f),
                                        topLeft = Offset(assetLeft, topY),
                                        size = Size(subBarW, assetPx),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    )
                                }

                                if (liabPx > 0.5f) {
                                    val topY = if (liabVal >= 0f) zeroY else zeroY - liabPx
                                    drawRoundRect(
                                        color = if (idx == selectedIndex) chartCoralColor else chartCoralColor.copy(alpha = 0.80f),
                                        topLeft = Offset(liabLeft, topY),
                                        size = Size(subBarW, liabPx),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    )
                                }

                                val netY = (zeroY - pt.netWorth.toFloat() * progress * pxPerUnit)
                                    .coerceIn(topPad, topPad + plotHeight)
                                netPoints.add(Offset(centerX, netY))
                            }

                            // Zero Baseline
                            drawLine(
                                color = chartBorderColor,
                                start = Offset(0f, zeroY),
                                end = Offset(size.width, zeroY),
                                strokeWidth = 1.4.dp.toPx()
                            )

                            // Net Worth Connecting Trend Line (Amber)
                            if (netPoints.size >= 2) {
                                trendPath.reset()
                                trendPath.moveTo(netPoints.first().x, netPoints.first().y)
                                for (i in 1 until netPoints.size) {
                                    trendPath.lineTo(netPoints[i].x, netPoints[i].y)
                                }
                                drawPath(
                                    path = trendPath,
                                    color = chartAmberColor,
                                    style = Stroke(
                                        width = 2.2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }

                            // Net Worth Data Point Dots
                            netPoints.forEachIndexed { idx, pt ->
                                val isSel = idx == selectedIndex
                                val outerR = if (isSel) 5.5.dp.toPx() else 3.8.dp.toPx()
                                val innerR = if (isSel) 3.4.dp.toPx() else 2.2.dp.toPx()
                                drawCircle(color = chartSurfaceColor, radius = outerR, center = pt)
                                drawCircle(color = chartAmberColor, radius = innerR, center = pt)
                            }
                        }

                        // X-Axis Labels Row
                        Row(modifier = Modifier.width(totalChartWidth).height(26.dp)) {
                            series.forEachIndexed { idx, pt ->
                                val isSel = idx == selectedIndex
                                Box(
                                    modifier = Modifier
                                        .width(slotWidthDp)
                                        .fillMaxHeight()
                                        .clickable { onSelectIndex(idx) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = pt.shortLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.5.sp,
                                            fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal
                                        ),
                                        color = if (isSel) LedgerAmber else LedgerTextSecondary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun LegendPill(
    color: Color,
    label: String,
    isCircle: Boolean
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(if (isCircle) CircleShape else RoundedCornerShape(2.dp))
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LedgerTextSecondary
        )
    }
}

@Composable
private fun NetWorthPeriodTableCard(
    series: List<NetWorthPeriodPoint>,
    selectedIndex: Int,
    symbol: String,
    mode: ReportPeriodMode,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val displayIndices = remember(series.size) { series.indices.reversed().toList() }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LedgerSurface,
        border = BorderStroke(1.dp, LedgerDivider.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Table Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurfaceElevated)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (mode == ReportPeriodMode.MONTHLY) "Month" else "Year",
                    style = MaterialTheme.typography.labelMedium,
                    color = LedgerTextSecondary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(0.85f)
                )
                Text(
                    text = "Assets",
                    style = MaterialTheme.typography.labelMedium,
                    color = LedgerBlue,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Liabilities",
                    style = MaterialTheme.typography.labelMedium,
                    color = LedgerCoral,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "Net Worth",
                    style = MaterialTheme.typography.labelMedium,
                    color = LedgerAmber,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1.1f)
                )
            }
            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.75f))

            // Display latest period first so users see current data immediately and scroll down for history
            displayIndices.forEachIndexed { rowPos, idx ->
                val pt = series[idx]
                val isSel = idx == selectedIndex
                val rowBg = if (isSel) LedgerSurfaceHighlight.copy(alpha = 0.65f) else Color.Transparent
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .background(rowBg)
                        .clickable { onSelectIndex(idx) }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                        .testTag("reports_period_row_${pt.key}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = pt.shortLabel,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal
                        ),
                        color = if (isSel) LedgerAmber else LedgerTextPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.85f)
                    )
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(pt.assets, symbol, includeSymbol = false, showNegativeSign = true),
                        style = TabularAmountStyle.copy(fontSize = 12.sp),
                        color = if (pt.assets.roundToLong() < 0L) LedgerCoral else LedgerBlue,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(pt.liabilities, symbol, includeSymbol = false, showNegativeSign = true),
                        style = TabularAmountStyle.copy(fontSize = 12.sp),
                        color = if (pt.liabilities.roundToLong() != 0L) LedgerCoral else LedgerTextMuted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                    com.example.ui.components.FitText(
                        text = LedgerFormatters.formatLakhs(pt.netWorth, symbol, showNegativeSign = true),
                        style = TabularAmountStyle.copy(
                            fontSize = 12.sp,
                            fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal
                        ),
                        color = if (pt.netWorth.roundToLong() < 0L) LedgerCoral else LedgerTextPrimary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1.1f)
                    )
                }
                if (rowPos < displayIndices.lastIndex) {
                    HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                }
            }
        }
    }
}

private fun niceCeiling(value: Double): Double {
    if (value <= 0.0) return 1000.0
    val exp = kotlin.math.floor(kotlin.math.log10(value))
    val base = 10.0.pow(exp)
    val fraction = value / base
    val niceFraction = when {
        fraction <= 1.0 -> 1.0
        fraction <= 2.0 -> 2.0
        fraction <= 5.0 -> 5.0
        else -> 10.0
    }
    return ceil(niceFraction * base)
}


private class ReportTileSpec(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tint: Color,
    val title: String,
    val subtitle: String,
    val preview: String?,
    val previewColor: Color,
    val tag: String,
    val onClick: () -> Unit
)

/** Compact one-line report row: icon, title + short hint, live figure and a chevron. */
@Composable
private fun ReportTile(spec: ReportTileSpec, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clickable(onClick = spec.onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(spec.tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.example.ui.components.LedgerAvatar(text = spec.title, color = spec.tint, icon = spec.icon, size = 38.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = LedgerTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = spec.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (spec.preview != null) {
            com.example.ui.components.FitText(
                text = spec.preview,
                style = TabularAmountStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
                color = spec.previewColor,
                modifier = Modifier.padding(start = 8.dp)
            ,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = LedgerTextMuted,
            modifier = Modifier.padding(start = 4.dp).size(20.dp)
        )
    }
}
