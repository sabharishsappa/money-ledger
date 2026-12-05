package com.example.ui.screens

import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import android.graphics.Paint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.ui.components.horizontalPeriodSwipe
import com.example.ui.theme.LedgerMotion
import com.example.data.StatsPeriodType
import com.example.ui.theme.LedgerBackground
import com.example.ui.theme.LedgerBorder
import com.example.ui.theme.LedgerCoral
import com.example.ui.theme.LedgerBlue
import com.example.ui.theme.LedgerDivider
import com.example.ui.theme.LedgerSurface
import com.example.ui.theme.LedgerSurfaceElevated
import com.example.ui.theme.LedgerTextMuted
import com.example.ui.theme.LedgerTextPrimary
import com.example.ui.theme.LedgerTextSecondary
import com.example.ui.theme.TabularAmountStyle
import com.example.util.LedgerFormatters
import com.example.viewmodel.CategoryStatSlice
import com.example.viewmodel.FilterState
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    bundle: LedgerDataBundle,
    filter: FilterState,
    viewModel: LedgerViewModel,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val symbol = bundle.settings.mainCurrencySymbol
    val (totalIncome, totalExpense, slices) = remember(
        bundle.transactions,
        bundle.categories,
        filter.selectedYear,
        filter.selectedMonth,
        filter.statsPeriodType,
        filter.statsWeekOffset,
        filter.customStartEpochDay,
        filter.customEndEpochDay,
        filter.statsIsExpenseTab
    ) {
        viewModel.computeStats(bundle, filter)
    }

    var showPeriodDropdown by remember { mutableStateOf(false) }
    var showCustomPeriodDialog by remember { mutableStateOf(false) }
    var inspectedSlice by remember { mutableStateOf<CategoryStatSlice?>(null) }
    // Main group (Income / Expenses) -> Sub group (category) -> Ledger (subcategory), each collapsible.
    var mainGroupExpanded by rememberSaveable { mutableStateOf(true) }
    var collapsedMainGroups by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
    ) { mutableStateOf(setOf<String>()) }
    // Level 2: group the category slices by their Main Group.
    val slicesByMainGroup = remember(slices, bundle.categories) {
        val catById = bundle.categories.associateBy { it.id }
        slices.groupBy { catById[it.categoryId]?.mainGroupName() ?: com.example.data.Category.DEFAULT_MAIN_GROUP }
            .toList()
            .sortedByDescending { (_, list) -> list.sumOf { it.amount } }
    }
    var expandedCategoryIds by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })
    ) { mutableStateOf(setOf<String>()) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LedgerBackground)
    ) {
        // Top Period Bar: < Nov 2026 >  ...  [Monthly v]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { viewModel.previousStatsPeriod() },
                modifier = Modifier.testTag("stats_prev_period_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous period",
                    tint = LedgerTextPrimary
                )
            }
            Text(
                text = viewModel.statsPeriodHeaderLabel(filter, bundle.settings),
                style = MaterialTheme.typography.titleMedium,
                color = LedgerTextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 4.dp)
            )
            IconButton(
                onClick = { viewModel.nextStatsPeriod() },
                modifier = Modifier.testTag("stats_next_period_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next period",
                    tint = LedgerTextPrimary
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Box {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = LedgerSurfaceElevated,
                    border = BorderStroke(1.dp, LedgerBorder.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .clickable { showPeriodDropdown = true }
                        .testTag("stats_period_dropdown")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = filter.statsPeriodType.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = LedgerTextPrimary
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Select period",
                            tint = LedgerTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = showPeriodDropdown,
                    onDismissRequest = { showPeriodDropdown = false },
                    containerColor = LedgerSurfaceElevated
                ) {
                    StatsPeriodType.entries.forEach { period ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = period.label,
                                    color = if (filter.statsPeriodType == period) LedgerCoral else LedgerTextPrimary
                                )
                            },
                            onClick = {
                                showPeriodDropdown = false
                                if (period == StatsPeriodType.PERIOD) {
                                    showCustomPeriodDialog = true
                                } else {
                                    viewModel.setStatsPeriodType(period)
                                }
                            }
                        )
                    }
                }
            }
        }

        // Income vs Expenses Tab Row with continuous sliding coral underline
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(LedgerSurface)
        ) {
            val tabWidth = maxWidth / 2
            val indicatorOffset by animateDpAsState(
                targetValue = if (filter.statsIsExpenseTab) tabWidth else 0.dp,
                animationSpec = LedgerMotion.smoothSpring(),
                label = "stats_sliding_indicator"
            )
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    StatsTypeTab(
                        label = "Income ${LedgerFormatters.formatLakhs(totalIncome, symbol)}",
                        selected = !filter.statsIsExpenseTab,
                        onClick = { viewModel.setStatsIsExpenseTab(false) },
                        modifier = Modifier.weight(1f).testTag("stats_income_tab")
                    )
                    StatsTypeTab(
                        label = "Expenses ${LedgerFormatters.formatLakhs(totalExpense, symbol)}",
                        selected = filter.statsIsExpenseTab,
                        onClick = { viewModel.setStatsIsExpenseTab(true) },
                        modifier = Modifier.weight(1f).testTag("stats_expenses_tab")
                    )
                }
                Box(modifier = Modifier.fillMaxWidth().height(2.dp)) {
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(tabWidth)
                            .height(2.dp)
                            .background(LedgerCoral)
                    )
                }
            }
        }
        HorizontalDivider(color = LedgerDivider.copy(alpha = 0.72f), thickness = 1.dp)

        AnimatedContent(
            targetState = slices.isEmpty() to filter.statsIsExpenseTab,
            transitionSpec = {
                if (targetState.second != initialState.second) {
                    LedgerMotion.tabSwitchTransform(forward = targetState.second)
                } else {
                    LedgerMotion.fastFadeTransform()
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .horizontalPeriodSwipe(
                    onSwipeNext = { viewModel.nextStatsPeriod() },
                    onSwipePrevious = { viewModel.previousStatsPeriod() }
                ),
            label = "stats_body_transition"
        ) { (isEmpty, isExpense) ->
            if (isEmpty) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.PieChart,
                            contentDescription = null,
                            tint = LedgerTextMuted,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (isExpense) "No expenses recorded in this period" else "No income recorded in this period",
                            style = MaterialTheme.typography.titleMedium,
                            color = LedgerTextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Add transactions or switch period to visualize your category breakdown.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LedgerTextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val chartHeight = (maxWidth * 0.60f).coerceIn(210.dp, 280.dp)
                    val contentMaxWidth = 720.dp

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item(key = "pie_chart", contentType = "pie_chart") {
                            AnimatedLedgerPieChart(
                                slices = slices,
                                animationKey = "${filter.selectedYear}_${filter.selectedMonth}_${filter.statsPeriodType}_${filter.statsIsExpenseTab}_${slices.size}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth)
                                    .height(chartHeight)
                                    .background(LedgerBackground)
                            )
                            HorizontalDivider(color = LedgerDivider, thickness = 1.dp)
                        }

                        item(key = "stats_main_group", contentType = "stats_main_group") {
                            val mainTotal = slices.sumOf { it.amount }
                            val allExpanded = slices.isNotEmpty() && slices.all { it.categoryId in expandedCategoryIds }
                            val chevron by animateFloatAsState(if (mainGroupExpanded) 0f else -90f, label = "stats_main_chevron")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth)
                                    .background(LedgerSurfaceElevated)
                                    .clickable { mainGroupExpanded = !mainGroupExpanded }
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                    .testTag("stats_main_group_row"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (isExpense) LedgerCoral else LedgerBlue)
                                )
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = if (mainGroupExpanded) "Collapse" else "Expand",
                                    tint = LedgerTextSecondary,
                                    modifier = Modifier.padding(start = 6.dp).size(20.dp).rotate(chevron)
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                                    Text(
                                        text = if (isExpense) "Expenses" else "Income",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = LedgerTextPrimary,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${slicesByMainGroup.size} main ${if (slicesByMainGroup.size == 1) "group" else "groups"} • ${slices.size} sub ${if (slices.size == 1) "group" else "groups"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = LedgerTextMuted
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        mainGroupExpanded = true
                                        collapsedMainGroups = emptySet()
                                        expandedCategoryIds = if (allExpanded) emptySet() else slices.map { it.categoryId }.toSet()
                                    },
                                    modifier = Modifier.testTag("stats_expand_all")
                                ) {
                                    Text(
                                        text = if (allExpanded) "Collapse all" else "Expand all",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LedgerTextSecondary
                                    )
                                }
                                Text(
                                    text = LedgerFormatters.formatLakhs(mainTotal, symbol),
                                    style = TabularAmountStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                    color = if (isExpense) LedgerCoral else LedgerBlue,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                            }
                            HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                        }

                        if (mainGroupExpanded) slicesByMainGroup.forEach { (mgName, mgSlices) ->
                        item(key = "stats_mg_$mgName", contentType = "stats_sub_main_group") {
                            val mgCollapsed = mgName in collapsedMainGroups
                            val mgChevron by animateFloatAsState(if (mgCollapsed) -90f else 0f, label = "stats_mg_chevron")
                            Row(
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth)
                                    .background(LedgerSurfaceElevated.copy(alpha = 0.55f))
                                    .clickable {
                                        collapsedMainGroups = if (mgCollapsed) collapsedMainGroups - mgName else collapsedMainGroups + mgName
                                    }
                                    .padding(start = 14.dp, end = 12.dp, top = 7.dp, bottom = 7.dp)
                                    .testTag("stats_main_group_$mgName"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = if (mgCollapsed) "Expand" else "Collapse",
                                    tint = LedgerTextSecondary,
                                    modifier = Modifier.size(18.dp).rotate(mgChevron)
                                )
                                Text(
                                    text = mgName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LedgerTextPrimary,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(start = 6.dp)
                                )
                                Text(
                                    text = LedgerFormatters.formatLakhs(mgSlices.sumOf { it.amount }, symbol),
                                    style = TabularAmountStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                    color = if (isExpense) LedgerCoral else LedgerBlue,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.6f), thickness = 0.5.dp)
                        }
                        if (mgName !in collapsedMainGroups) mgSlices.forEach { slice ->
                        item(key = slice.categoryId, contentType = "stat_slice_row") {
                            val sliceColor = remember(slice.colorHex) {
                                LedgerFormatters.parseColorHex(slice.colorHex)
                            }
                            val shareFrac = (slice.percentage / 100.0).toFloat().coerceIn(0f, 1f)
                            Column(
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .widthIn(max = contentMaxWidth)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .background(LedgerSurface)
                                        .clickable {
                                            expandedCategoryIds = if (slice.categoryId in expandedCategoryIds) {
                                                expandedCategoryIds - slice.categoryId
                                            } else {
                                                expandedCategoryIds + slice.categoryId
                                            }
                                        }
                                        .padding(start = 22.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                                        .testTag("stats_category_row_${slice.categoryId}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(sliceColor)
                                            .padding(vertical = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${slice.percentage.roundToInt()}%",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                            color = Color.Black.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = slice.categoryName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = LedgerTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(5.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(LedgerSurfaceElevated)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(shareFrac)
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(sliceColor.copy(alpha = 0.85f))
                                            )
                                        }
                                    }
                                    Text(
                                        text = LedgerFormatters.formatLakhs(slice.amount, symbol),
                                        style = TabularAmountStyle.copy(fontSize = 13.5.sp),
                                        color = LedgerTextPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                HorizontalDivider(color = LedgerDivider.copy(alpha = 0.6f), thickness = 0.5.dp)
                            }
                        }
                        if (slice.categoryId in expandedCategoryIds) {
                            val ledgers = slice.transactions
                                .groupBy { it.subcategory?.trim()?.takeIf { s -> s.isNotEmpty() } ?: "(No ledger)" }
                                .map { (name, txs) -> Triple(name, txs.sumOf { it.amount }, txs) }
                                .sortedByDescending { it.second }
                            items(
                                items = ledgers,
                                key = { "${slice.categoryId}__${it.first}" },
                                contentType = { "stat_ledger_row" }
                            ) { (ledgerName, ledgerAmount, ledgerTxs) ->
                                val sliceColor = LedgerFormatters.parseColorHex(slice.colorHex)
                                Column(
                                    modifier = Modifier
                                        .animateItem()
                                        .fillMaxWidth()
                                        .widthIn(max = contentMaxWidth)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 42.dp)
                                            .background(LedgerBackground)
                                            .clickable {
                                                inspectedSlice = slice.copy(
                                                    categoryName = "${slice.categoryName} › $ledgerName",
                                                    amount = ledgerAmount,
                                                    transactions = ledgerTxs
                                                )
                                            }
                                            .padding(start = 44.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                                            .testTag("stats_ledger_row_${slice.categoryId}_$ledgerName"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(sliceColor.copy(alpha = 0.7f))
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = ledgerName,
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                                color = LedgerTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${ledgerTxs.size} ${if (ledgerTxs.size == 1) "entry" else "entries"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = LedgerTextMuted
                                            )
                                        }
                                        Text(
                                            text = LedgerFormatters.formatLakhs(ledgerAmount, symbol),
                                            style = TabularAmountStyle.copy(fontSize = 12.5.sp),
                                            color = LedgerTextSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    HorizontalDivider(color = LedgerDivider.copy(alpha = 0.4f), thickness = 0.5.dp)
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

    if (inspectedSlice != null) {
        ModalBottomSheet(
            onDismissRequest = { inspectedSlice = null },
            containerColor = LedgerSurface
        ) {
            val slice = inspectedSlice!!
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = slice.categoryName,
                        style = MaterialTheme.typography.titleLarge,
                        color = LedgerTextPrimary
                    )
                    Text(
                        text = LedgerFormatters.formatLakhs(slice.amount, symbol),
                        style = TabularAmountStyle.copy(fontSize = 16.sp),
                        color = LedgerCoral
                    )
                }
                HorizontalDivider(color = LedgerDivider)
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(slice.transactions, key = { it.id }) { tx ->
                        TransactionRowItem(
                            tx = tx,
                            bundle = bundle,
                            symbol = symbol,
                            onClick = {
                                inspectedSlice = null
                                onEditTransaction(tx)
                            }
                        )
                        HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                    }
                }
            }
        }
    }

    if (showCustomPeriodDialog) {
        CustomPeriodDialog(
            onDismiss = { showCustomPeriodDialog = false },
            onSelectDays = { days ->
                val today = LedgerFormatters.todayEpochDay()
                viewModel.setCustomPeriodRange(today - (days - 1), today)
                showCustomPeriodDialog = false
            }
        )
    }
}

@Composable
private fun StatsTypeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textColor = if (selected) LedgerTextPrimary else LedgerTextSecondary
    Box(
        modifier = modifier.clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
            color = textColor,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
        )
    }
}

private data class PreparedPieSlice(
    val slice: CategoryStatSlice,
    val color: Color,
    val rawSweep: Float,
    val startAngle: Float,
    val cosA: Float,
    val sinA: Float,
    val isRight: Boolean,
    val showLabel: Boolean,
    val shortName: String,
    val pctText: String
)

@Composable
private fun AnimatedLedgerPieChart(
    slices: List<CategoryStatSlice>,
    animationKey: String,
    modifier: Modifier = Modifier
) {
    val sweepProgress = remember { Animatable(0f) }
    LaunchedEffect(animationKey) {
        sweepProgress.snapTo(0f)
        sweepProgress.animateTo(
            targetValue = 1f,
            animationSpec = LedgerMotion.chartTween(270)
        )
    }

    val prepared = remember(slices) {
        val total = slices.sumOf { it.amount }.takeIf { it > 0.0 } ?: return@remember emptyList()
        var runningStart = -90f
        var shownLabels = 0
        slices.map { slice ->
            val rawSweep = ((slice.amount / total) * 360.0).toFloat()
            val startAngle = runningStart
            runningStart += rawSweep
            val midRad = Math.toRadians((startAngle + rawSweep / 2f).toDouble())
            val cosA = cos(midRad).toFloat()
            val sinA = sin(midRad).toFloat()
            val showLabel = slice.percentage >= 3.5 && shownLabels < 6
            if (showLabel) shownLabels++
            PreparedPieSlice(
                slice = slice,
                color = LedgerFormatters.parseColorHex(slice.colorHex),
                rawSweep = rawSweep,
                startAngle = startAngle,
                cosA = cosA,
                sinA = sinA,
                isRight = cosA >= 0f,
                showLabel = showLabel,
                shortName = if (slice.categoryName.length > 12) {
                    slice.categoryName.take(11) + "…"
                } else {
                    slice.categoryName
                },
                pctText = String.format(Locale.US, "%.1f%%", slice.percentage)
            )
        }
    }
    val labelSlices = remember(prepared) {
        prepared.filter { it.showLabel }
    }

    val density = LocalDensity.current
    val labelTextSizePx = with(density) { 10.sp.toPx() }
    val subTextSizePx = with(density) { 9.sp.toPx() }

    val canvasBgColor = LedgerBackground
    val primaryLabelColor = LedgerTextPrimary
    val secondaryLabelColor = LedgerTextSecondary

    // Hoisted native Paint objects so animation frames allocate zero objects
    val titlePaint = remember(labelTextSizePx, primaryLabelColor) {
        Paint().apply {
            isAntiAlias = true
            color = primaryLabelColor.toArgb()
            textSize = labelTextSizePx
            isFakeBoldText = true
        }
    }
    val pctPaint = remember(subTextSizePx, secondaryLabelColor) {
        Paint().apply {
            isAntiAlias = true
            color = secondaryLabelColor.toArgb()
            textSize = subTextSizePx
        }
    }

    Canvas(modifier = modifier) {
        if (prepared.isEmpty()) return@Canvas
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val radius = minOf(size.width * 0.23f, size.height * 0.35f)
        val topLeft = Offset(centerX - radius, centerY - radius)
        val arcSize = Size(radius * 2f, radius * 2f)

        val progress = sweepProgress.value
        val maxSweep = 360f * progress
        val labelAlpha = ((progress - 0.72f) / 0.28f).coerceIn(0f, 1f)

        for (i in prepared.indices) {
            val item = prepared[i]
            val drawnSweep = (item.startAngle + item.rawSweep + 90f).coerceAtMost(maxSweep) - (item.startAngle + 90f)
            if (drawnSweep > 0.2f) {
                drawArc(
                    color = item.color,
                    startAngle = item.startAngle,
                    sweepAngle = drawnSweep,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize
                )
                drawArc(
                    color = canvasBgColor,
                    startAngle = item.startAngle,
                    sweepAngle = drawnSweep,
                    useCenter = true,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.0f)
                )
            }
        }

        if (labelAlpha > 0.02f && labelSlices.isNotEmpty()) {
            val alphaInt = (labelAlpha * 255f).roundToInt().coerceIn(0, 255)
            titlePaint.alpha = alphaInt
            pctPaint.alpha = alphaInt
            val elbowBase = 14.dp.toPx()
            val horizLen = 14.dp.toPx()
            val textGap = 4.dp.toPx()
            val edgeMargin = 8.dp.toPx()
            val lineColor = secondaryLabelColor.copy(alpha = 0.65f * labelAlpha)
            val minClampedX = edgeMargin + 48.dp.toPx()
            val maxClampedX = size.width - edgeMargin - 48.dp.toPx()
            val minClampedY = 18.dp.toPx()
            val maxClampedY = size.height - 18.dp.toPx()

            for (index in labelSlices.indices) {
                val item = labelSlices[index]
                val p1 = Offset(centerX + item.cosA * (radius * 0.98f), centerY + item.sinA * (radius * 0.98f))
                val elbowRadius = radius + elbowBase + (index % 2) * 6.dp.toPx()
                val p2 = Offset(centerX + item.cosA * elbowRadius, centerY + item.sinA * elbowRadius)
                val rawEndX = p2.x + if (item.isRight) horizLen else -horizLen
                val clampedEndX = rawEndX.coerceIn(minClampedX, maxClampedX)
                val horizontalEnd = Offset(clampedEndX, p2.y.coerceIn(minClampedY, maxClampedY))

                drawLine(
                    color = lineColor,
                    start = p1,
                    end = p2,
                    strokeWidth = 1.4f
                )
                drawLine(
                    color = lineColor,
                    start = p2,
                    end = horizontalEnd,
                    strokeWidth = 1.4f
                )

                val align = if (item.isRight) Paint.Align.LEFT else Paint.Align.RIGHT
                titlePaint.textAlign = align
                pctPaint.textAlign = align

                val textX = horizontalEnd.x + if (item.isRight) textGap else -textGap
                drawContext.canvas.nativeCanvas.drawText(item.shortName, textX, horizontalEnd.y - 2f, titlePaint)
                drawContext.canvas.nativeCanvas.drawText(item.pctText, textX, horizontalEnd.y + subTextSizePx + 2f, pctPaint)
            }
        }
    }
}

@Composable
private fun CustomPeriodDialog(
    onDismiss: () -> Unit,
    onSelectDays: (Long) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LedgerSurface,
        title = { Text("Select Custom Period", color = LedgerTextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    7L to "Last 7 Days",
                    30L to "Last 30 Days",
                    90L to "Last 90 Days",
                    180L to "Last 6 Months",
                    365L to "Last 365 Days"
                ).forEach { (days, label) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LedgerSurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDays(days) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = LedgerTextPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = LedgerTextSecondary)
            }
        }
    )
}
