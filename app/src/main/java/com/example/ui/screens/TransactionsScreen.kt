package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.SwapHoriz
import com.example.ui.components.LedgerAvatar
import com.example.ui.components.MonthStrip
import com.example.ui.components.HeaderActionButton
import com.example.ui.components.LargeTitleHeader
import androidx.compose.ui.graphics.Brush
import com.example.ui.theme.LedgerAccentDeep
import com.example.ui.theme.LedgerAccent
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.drawBehind
import com.example.ui.components.CardSegment
import com.example.ui.components.ledgerCardSegment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.RowScope
import com.example.ui.components.ListGeometry
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.LedgerTransaction
import com.example.data.MainTransactionField
import com.example.data.TransactionType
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
import com.example.ui.theme.pressScale
import com.example.util.LedgerFormatters
import com.example.util.LedgerViewPrefs
import com.example.util.TxRowDensity
import com.example.ui.components.LedgerHaptics
import com.example.ui.components.rememberRollingAmount
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.viewmodel.DayTransactionGroup
import com.example.viewmodel.FilterState
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import java.util.Calendar
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToLong

@Composable
fun TransactionsScreen(
    bundle: LedgerDataBundle,
    filter: FilterState,
    viewModel: LedgerViewModel,
    onAddTransaction: () -> Unit,
    onEditTransaction: (LedgerTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    val symbol = bundle.settings.mainCurrencySymbol
    // Filtering, grouping and totals run off the main thread so typing in search and swiping
    // months stays smooth even with thousands of entries. The first frame is computed right away
    // so the list never flashes empty; later changes keep showing the previous list until the
    // new one is ready (usually within a frame). Search typing is lightly debounced.
    var listModel by remember {
        mutableStateOf(buildTxListModel(viewModel, bundle, filter))
    }
    val lastQueryRef = remember { arrayOf(filter.searchQuery) }
    LaunchedEffect(
        bundle.transactions,
        bundle.accounts,
        bundle.categories,
        filter.selectedYear,
        filter.selectedMonth,
        filter.searchQuery,
        filter.favoritesOnly,
        filter.selectedTransactionTypes,
        filter.selectedTagFilter,
        filter.txDateRangeActive,
        filter.txDateRangeStartEpochDay,
        filter.txDateRangeEndEpochDay
    ) {
        val queryChanged = lastQueryRef[0] != filter.searchQuery
        lastQueryRef[0] = filter.searchQuery
        if (queryChanged && filter.searchQuery.isNotBlank()) delay(110L)
        listModel = withContext(Dispatchers.Default) { buildTxListModel(viewModel, bundle, filter) }
    }
    // A new month (or date range) starts at the top instead of wherever the last one was scrolled to.
    val listState = rememberLazyListState()
    val shownPeriod = remember { arrayOf(listModel.periodKey) }
    LaunchedEffect(listModel.periodKey) {
        if (shownPeriod[0] != listModel.periodKey) {
            shownPeriod[0] = listModel.periodKey
            listState.scrollToItem(0)
        }
    }
    val monthTransactions = listModel.transactions
    val dayGroups = listModel.dayGroups
    val monthIncome = listModel.income
    val monthExpense = listModel.expense
    val monthTotal = monthIncome - monthExpense

    var showSearchBar by remember { mutableStateOf(false) }
    var showTypeDropdown by remember { mutableStateOf(false) }
    // The Type filter pill was removed; clear any type filter left over from older versions.
    LaunchedEffect(Unit) {
        if (filter.selectedTransactionTypes.isNotEmpty()) viewModel.clearTransactionTypeFilters()
    }
    var showTagDropdown by remember { mutableStateOf(false) }
    var showDateRangeDialog by remember { mutableStateOf(false) }
    var showFieldsDialog by remember { mutableStateOf(false) }
    val viewPrefs by LedgerViewPrefs.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    // Back closes the search and clears what was typed, so the full list comes back.
    androidx.activity.compose.BackHandler(enabled = showSearchBar || filter.searchQuery.isNotEmpty()) {
        showSearchBar = false
        viewModel.setSearchQuery("")
    }

    val activePreset = remember(filter.txDateRangePresetKey) {
        TagReportDatePreset.entries.firstOrNull { it.name == filter.txDateRangePresetKey }
            ?: TagReportDatePreset.CUSTOM
    }
    val defaultMonthStart = remember(filter.selectedYear, filter.selectedMonth) {
        LedgerFormatters.calendarToEpochDay(filter.selectedYear, filter.selectedMonth, 1)
    }
    val defaultMonthEnd = remember(filter.selectedYear, filter.selectedMonth) {
        LedgerFormatters.calendarToEpochDay(
            filter.selectedYear,
            filter.selectedMonth,
            LedgerFormatters.daysInMonth(filter.selectedYear, filter.selectedMonth)
        )
    }
    val activeStartDay = filter.txDateRangeStartEpochDay ?: defaultMonthStart
    val activeEndDay = filter.txDateRangeEndEpochDay ?: defaultMonthEnd
    val activeDateRangeLabel = remember(filter.txDateRangeActive, activePreset, activeStartDay, activeEndDay) {
        if (!filter.txDateRangeActive) ""
        else formatDateChipLabel(activePreset, activeStartDay, activeEndDay)
    }

    val hasAnyActiveFilter = filter.selectedTransactionTypes.isNotEmpty() ||
        filter.selectedTagFilter != null ||
        filter.txDateRangeActive ||
        filter.favoritesOnly ||
        filter.searchQuery.isNotBlank()

    Box(modifier = modifier.fillMaxSize().background(LedgerBackground)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Large-title header with a scrolling month strip (search replaces it while typing).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerBackground),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = showSearchBar,
                    transitionSpec = { LedgerMotion.headerStepTransform(forward = targetState) },
                    label = "tx_header_search_swap"
                ) { searching ->
                if (searching) {
                    // Search types right here in the header: no second bar, keyboard opens at once.
                    InlineSearchHeader(
                        query = filter.searchQuery,
                        onQueryChange = { viewModel.setSearchQuery(it) },
                        onClose = {
                            showSearchBar = false
                            viewModel.setSearchQuery("")
                        },
                        resultCount = monthTransactions.size,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                    )
                } else {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                ) {
                    val customFieldsActive = filter.selectedMainTxFields != MainTransactionField.DEFAULT ||
                        viewPrefs.txRowDensity != TxRowDensity.COMFORTABLE
                    LargeTitleHeader(
                        title = "Transactions",
                        subtitle = when {
                            filter.txDateRangeActive -> activeDateRangeLabel
                            else -> LedgerFormatters.formatMonthYear(filter.selectedYear, filter.selectedMonth) +
                                if (monthTransactions.isNotEmpty()) " · ${monthTransactions.size} ${if (monthTransactions.size == 1) "entry" else "entries"}" else ""
                        } + (filter.selectedTagFilter?.let { " · $it" } ?: "")
                    ) {
                        HeaderActionButton(
                            icon = Icons.Filled.Search,
                            contentDescription = "Search transactions",
                            active = filter.searchQuery.isNotEmpty(),
                            onClick = { showSearchBar = true },
                            modifier = Modifier.testTag("tx_search_button")
                        )
                        HeaderActionButton(
                            icon = Icons.Filled.Tune,
                            contentDescription = "View fields",
                            active = customFieldsActive,
                            onClick = {
                                LedgerHaptics.tap(haptics)
                                showFieldsDialog = true
                            },
                            modifier = Modifier.testTag("tx_fields_button")
                        )
                        Box {
                            HeaderActionButton(
                                icon = Icons.Filled.LocalOffer,
                                contentDescription = "Filter by tagging",
                                active = filter.selectedTagFilter != null,
                                onClick = { showTagDropdown = true },
                                modifier = Modifier.testTag("tx_filter_button")
                            )
                    DropdownMenu(
                        expanded = showTagDropdown,
                        onDismissRequest = { showTagDropdown = false },
                        containerColor = LedgerSurfaceElevated
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "All Taggings",
                                    color = if (filter.selectedTagFilter == null) LedgerAccent else LedgerTextPrimary,
                                    fontWeight = if (filter.selectedTagFilter == null) FontWeight.Medium else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (filter.selectedTagFilter == null) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = LedgerAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                viewModel.setTagFilter(null)
                                showTagDropdown = false
                            },
                            modifier = Modifier.testTag("tx_tag1_filter_all")
                        )
                        if (bundle.allTaggings.isEmpty()) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "No taggings yet",
                                        color = LedgerTextMuted
                                    )
                                },
                                enabled = false,
                                onClick = {}
                            )
                        } else {
                            bundle.allTaggings.forEach { tagging ->
                                val selected = filter.selectedTagFilter.equals(tagging, ignoreCase = true)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = tagging,
                                            color = if (selected) LedgerAccent else LedgerTextPrimary,
                                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = LedgerAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        viewModel.setTagFilter(if (selected) null else tagging)
                                        showTagDropdown = false
                                    }
                                )
                            }
                        }
                    }
                        }
                        HeaderActionButton(
                            icon = Icons.Filled.DateRange,
                            contentDescription = "Pick a date range",
                            active = filter.txDateRangeActive,
                            onClick = { showDateRangeDialog = true },
                            modifier = Modifier.testTag("tx_header_calendar_button")
                        )
                    }
                    MonthStrip(
                        selectedYear = filter.selectedYear,
                        selectedMonth = filter.selectedMonth,
                        dimmed = filter.txDateRangeActive,
                        onSelect = { y, m ->
                            LedgerHaptics.tick(haptics)
                            viewModel.selectMonth(y, m)
                        },
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                    )
                }
                }
                }
            }

            // Hero summary card: the month's net figure up front on the brand gradient, with
            // income and expenses as two quiet stats below it. Amounts keep 2 decimals.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerBackground),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TransactionsHeroCard(
                    income = monthIncome,
                    expense = monthExpense,
                    total = monthTotal,
                    totalRounded = monthTotal.roundToLong(),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 4.dp)
                )
            }

            // Main Transactions List (as presented in the standard daily-grouped ledger view)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .horizontalPeriodSwipe(
                        enabled = !filter.txDateRangeActive,
                        onSwipeNext = { viewModel.nextMonth() },
                        onSwipePrevious = { viewModel.previousMonth() }
                    )
            ) {
                DailyTransactionsList(
                    listState = listState,
                    bundle = bundle,
                    dayGroups = dayGroups,
                    symbol = symbol,
                    selectedFields = filter.selectedMainTxFields,
                    compact = viewPrefs.txRowDensity == TxRowDensity.COMPACT,
                    hasAnyActiveFilter = hasAnyActiveFilter,
                    isDateRangeActive = filter.txDateRangeActive,
                    onResetFilters = { viewModel.resetTransactionsFilters() },
                    onEditTransaction = onEditTransaction
                )
            }
        }

        // Extended "New entry" button on the brand gradient. While scrolling down the list it
        // shrinks to its icon so it doesn't cover amounts; scrolling up brings the label back.
        val fabExpanded = listState.isScrollingUp()
        val fabInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = {
                LedgerHaptics.tap(haptics)
                onAddTransaction()
            },
            interactionSource = fabInteraction,
            shape = RoundedCornerShape(50),
            color = Color.Transparent,
            shadowElevation = 8.dp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .pressScale(fabInteraction, pressedScale = 0.95f)
                .testTag("add_transaction_fab")
        ) {
            Row(
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(LedgerAccentDeep, LedgerAccent)))
                    .padding(horizontal = 15.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add Transaction",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                AnimatedVisibility(
                    visible = fabExpanded,
                    enter = expandHorizontally(LedgerMotion.snappyTween()) + fadeIn(LedgerMotion.snappyTween()),
                    exit = shrinkHorizontally(LedgerMotion.snappyTween()) + fadeOut(LedgerMotion.microTween())
                ) {
                    Text(
                        text = "New entry",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 8.dp, end = 5.dp)
                    )
                }
            }
        }
    }

    if (showDateRangeDialog) {
        DateRangeFilterDialog(
            currentPreset = if (filter.txDateRangeActive) activePreset else TagReportDatePreset.CUSTOM,
            currentCustomStart = activeStartDay,
            currentCustomEnd = activeEndDay,
            onDismiss = { showDateRangeDialog = false },
            onApply = { preset, customStart, customEnd ->
                val (start, end) = resolveDatePresetBounds(preset, customStart, customEnd)
                viewModel.setTransactionsDateRange(
                    presetKey = preset.name,
                    startEpochDay = start,
                    endEpochDay = end
                )
                showDateRangeDialog = false
            },
            resetLabel = if (filter.txDateRangeActive) "Switch back to Monthly view" else null,
            onResetToDefault = if (filter.txDateRangeActive) {
                {
                    viewModel.clearTransactionsDateRange()
                    showDateRangeDialog = false
                }
            } else null
        )
    }

    if (showFieldsDialog) {
        val sampleTx = remember(monthTransactions) {
            monthTransactions.firstOrNull { it.note.isNotBlank() && it.txType() != TransactionType.TRANSFER }
                ?: monthTransactions.firstOrNull()
        }
        ViewFieldsSheet(
            bundle = bundle,
            symbol = symbol,
            sampleTransaction = sampleTx,
            selectedFields = filter.selectedMainTxFields,
            density = viewPrefs.txRowDensity,
            onDismiss = { showFieldsDialog = false },
            onApply = { chosen, density ->
                viewModel.setMainTransactionFields(chosen)
                LedgerViewPrefs.setTxRowDensity(density)
                showFieldsDialog = false
            }
        )
    }
}

@Composable
fun SummaryMetricColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = LedgerTextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        com.example.ui.components.FitText(
            text = value,
            style = TabularAmountStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
            color = valueColor,
            textAlign = androidx.compose.ui.text.style.TextAlign.Start
        )
    }
}

@Composable
private fun DailyTransactionsList(
    listState: LazyListState,
    bundle: LedgerDataBundle,
    dayGroups: List<DayTransactionGroup>,
    symbol: String,
    selectedFields: Set<MainTransactionField>,
    compact: Boolean,
    hasAnyActiveFilter: Boolean,
    isDateRangeActive: Boolean,
    onResetFilters: () -> Unit,
    onEditTransaction: (LedgerTransaction) -> Unit
) {
    if (dayGroups.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            com.example.ui.components.LedgerEmptyState(
                icon = Icons.Filled.ReceiptLong,
                title = when {
                    hasAnyActiveFilter && !isDateRangeActive -> "No matching transactions"
                    isDateRangeActive -> "No transactions in this date range"
                    else -> "No transactions for this month"
                },
                message = if (hasAnyActiveFilter) {
                    "Try adjusting or clearing your filters, or tap New entry to add one."
                } else {
                    "Tap New entry to log an expense, income, or account transfer."
                },
                actionLabel = if (hasAnyActiveFilter) "Reset filters" else null,
                actionTestTag = "empty_clear_date_range_button",
                onAction = if (hasAnyActiveFilter) onResetFilters else null
            )
        }
        return
    }

    val cardBorder = LedgerDivider
    val cardBg = LedgerSurface
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Each day is its own card: a highlighted heading, then that day's entries.
        dayGroups.forEach { group ->
            val rowCount = group.transactions.size
            item(key = "header_${group.epochDay}", contentType = "day_header") {
                DayGroupHeader(
                    group = group,
                    symbol = symbol,
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .animateItem()
                        .padding(horizontal = ListGeometry.Gutter)
                )
            }
            itemsIndexed(
                items = group.transactions,
                key = { _, tx -> tx.id },
                contentType = { _, _ -> "tx_row" }
            ) { index, tx ->
                val isLast = index == rowCount - 1
                // Rows stay plain; the date heading above carries the highlight.
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .animateItem()
                        .padding(horizontal = ListGeometry.Gutter)
                ) {
                    // Same gutter + inset as the date strip, so text starts under the day badge and
                    // amounts end exactly under the day total.
                    TransactionRowItem(
                        tx = tx,
                        bundle = bundle,
                        symbol = symbol,
                        selectedFields = selectedFields,
                        compact = compact,
                        horizontalPadding = ListGeometry.Inset,
                        shape = RoundedCornerShape(12.dp),
                        onClick = { onEditTransaction(tx) }
                    )
                    if (!isLast) {
                        HorizontalDivider(
                            color = LedgerDivider.copy(alpha = 0.7f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = ListGeometry.Inset)
                        )
                    }
                }
            }
            item(key = "spacer_${group.epochDay}", contentType = "day_spacer") {
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun DayGroupHeader(
    group: DayTransactionGroup,
    symbol: String,
    modifier: Modifier = Modifier
) {
    val dayNum = remember(group.epochDay) { LedgerFormatters.dayOfMonthPadded(group.epochDay) }
    val weekday = remember(group.epochDay) { LedgerFormatters.weekdayShort(group.epochDay) }
    val monthYear = remember(group.epochDay) { LedgerFormatters.formatShortDate(group.epochDay).substringAfter(' ') }
    val isToday = remember(group.epochDay) { group.epochDay == LedgerFormatters.todayEpochDay() }

    // Highlighted date strip: the day stands out, the entries below stay calm.
    Row(
        modifier = modifier
            .padding(top = 10.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        LedgerAccent.copy(alpha = if (isToday) 0.28f else 0.17f),
                        LedgerAccent.copy(alpha = 0.03f)
                    )
                )
            )
            .padding(horizontal = ListGeometry.Inset, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(LedgerAccentDeep, LedgerAccent))),
            contentAlignment = Alignment.Center
        ) {
            com.example.ui.components.FitText(
                text = dayNum,
                style = TabularAmountStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                color = androidx.compose.ui.graphics.Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = buildString {
                append(if (isToday) "Today · $weekday" else weekday)
                append("  ")
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = LedgerTextPrimary,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = monthYear,
            style = MaterialTheme.typography.labelMedium,
            color = LedgerTextSecondary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionRowItem(
    tx: LedgerTransaction,
    bundle: LedgerDataBundle,
    symbol: String,
    selectedFields: Set<MainTransactionField> = MainTransactionField.DEFAULT,
    compact: Boolean = false,
    horizontalPadding: Dp = 12.dp,
    shape: Shape? = null,
    /** Fixed width for the amount column, so a list's amounts line up with a heading's total column. */
    amountColumnWidth: Dp? = null,
    /** Extra content after the amount (for example a cumulative pill in reports). */
    trailing: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** Account-wise views: show this signed amount (+ in, − out) instead of the entry's amount. */
    signedAmount: Double? = null,
    /** Account-wise views: the account line to show instead of "From → To". */
    accountText: String? = null,
    /** Account-wise views: the tagging of this side of the entry ("" hides the tag). */
    tagText: String? = null,
    /** Reports: show the amount without a + or − sign; the colour already says in or out. */
    showSign: Boolean = true,
    /** Reports: put the tag badge after the account, so every row's text starts on the same line. */
    tagLast: Boolean = false,
    onClick: () -> Unit
) {
    val txType = tx.txType()
    val category = bundle.categoryById(tx.categoryId)
    val typeLabel = when (txType) {
        TransactionType.INCOME -> "Income"
        TransactionType.EXPENSE -> "Expense"
        TransactionType.TRANSFER -> "Transfer"
    }
    val typeAccent = when (txType) {
        TransactionType.INCOME -> LedgerBlue
        TransactionType.EXPENSE -> LedgerCoral
        TransactionType.TRANSFER -> LedgerTextSecondary
    }
    val leftRailColor = when (txType) {
        TransactionType.INCOME -> LedgerBlue.copy(alpha = 0.75f)
        TransactionType.EXPENSE -> LedgerCoral.copy(alpha = 0.75f)
        TransactionType.TRANSFER -> LedgerBorder
    }

    val showType = MainTransactionField.TYPE in selectedFields
    val showNote1 = MainTransactionField.NOTE_1 in selectedFields && tx.note.isNotBlank()
    val showNote2 = MainTransactionField.NOTE_2 in selectedFields && tx.note2.isNotBlank()
    val showAccount = MainTransactionField.ACCOUNT in selectedFields
    val showCategory = MainTransactionField.CATEGORY in selectedFields && !category?.name.isNullOrBlank()
    val showTag = MainTransactionField.TAG in selectedFields
    val showDescription = MainTransactionField.DESCRIPTION in selectedFields && !tx.description.isNullOrBlank()
    val showAmount = MainTransactionField.AMOUNT in selectedFields
    val showFavorite = MainTransactionField.FAVORITE in selectedFields && tx.favorite
    val showFee = MainTransactionField.FEE in selectedFields
    val repeatLabel = remember(tx.repeatFrequency) {
        if (tx.repeat() == com.example.data.RepeatFrequency.NONE) null else tx.repeatLabel()
    }
    val showRepeat = MainTransactionField.REPEAT in selectedFields && !repeatLabel.isNullOrBlank()

    val showDetailsColumn = showType ||
        MainTransactionField.NOTE_1 in selectedFields ||
        MainTransactionField.NOTE_2 in selectedFields ||
        MainTransactionField.ACCOUNT in selectedFields ||
        MainTransactionField.CATEGORY in selectedFields ||
        MainTransactionField.TAG in selectedFields ||
        MainTransactionField.DESCRIPTION in selectedFields ||
        MainTransactionField.REPEAT in selectedFields

    val accountRoute = remember(tx.id, txType, tx.accountId, tx.toAccountId, bundle.accounts, showAccount, accountText) {
        if (!showAccount) ""
        else if (accountText != null) accountText
        else when (txType) {
            TransactionType.TRANSFER ->
                "${bundle.accountName(tx.accountId)} → ${bundle.accountName(tx.toAccountId)}"
            else -> bundle.accountName(tx.accountId)
        }
    }

    val categoryText = remember(category?.name, tx.subcategory, showCategory) {
        if (!showCategory) ""
        else {
            val catName = category?.name?.trim().orEmpty()
            val sub = tx.subcategory?.trim().orEmpty()
            sub.ifEmpty { catName }
        }
    }

    val displayTagging = remember(tx.id, txType, tx.tagging, tx.toTagging, showTag, tagText) {
        if (!showTag) null
        else if (tagText != null) tagText.ifEmpty { null }
        else {
            val fromTag1 = tx.effectiveTagging()
            val toTag1 = tx.effectiveToTagging()
            when {
                fromTag1 == null && toTag1 == null -> null
                txType == TransactionType.TRANSFER -> when {
                    fromTag1 != null && toTag1 == null -> "$fromTag1 → —"
                    fromTag1 == null && toTag1 != null -> "— → $toTag1"
                    else -> "$fromTag1 → $toTag1"
                }
                fromTag1 != null && toTag1 == null -> fromTag1
                fromTag1 == null && toTag1 != null -> toTag1
                fromTag1.equals(toTag1, ignoreCase = true) -> fromTag1
                else -> "$fromTag1, $toTag1"
            }
        }
    }

    val hasAnyDetailsContent = showType || showNote1 || showNote2 || showAccount ||
        (showCategory && categoryText.isNotEmpty()) ||
        (showTag && displayTagging != null) ||
        showDescription || showRepeat

    val amountColor = when {
        signedAmount != null -> if (signedAmount < 0.0) LedgerCoral else LedgerBlue
        txType == TransactionType.INCOME -> LedgerBlue
        txType == TransactionType.EXPENSE -> LedgerCoral
        else -> LedgerTextPrimary
    }
    val formattedAmount = if (signedAmount != null) {
        val body = LedgerFormatters.formatAmount(kotlin.math.abs(signedAmount), symbol)
        when {
            !showSign -> body
            signedAmount < 0.0 -> "−$body"
            else -> "+$body"
        }
    } else {
        LedgerFormatters.entryAmount(tx.amount, symbol)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 42.dp else 52.dp)
            .then(if (shape != null) Modifier.clip(shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding, vertical = if (compact) 6.dp else 10.dp)
            .testTag("tx_row_${tx.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // No avatar box: rows stay plain and light.
        // Main Details Column: aligned typography & pill hierarchy matching Reports
        if (showDetailsColumn) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (showAmount) 10.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 3.dp)
            ) {
                if (showNote1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = tx.note.trim(),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Normal,
                                lineHeight = 19.sp
                            ),
                            color = LedgerTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (showFavorite) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Favorite",
                                tint = LedgerAmber,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                if (showNote2) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = tx.note2.trim(),
                            style = if (showNote1) {
                                MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
                            } else {
                                MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Normal,
                                    lineHeight = 19.sp
                                )
                            },
                            color = if (showNote1) LedgerTextSecondary else LedgerTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!showNote1 && showFavorite) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Favorite",
                                tint = LedgerAmber,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                if (showType || (showTag && displayTagging != null) || showAccount || showRepeat || (showCategory && categoryText.isNotEmpty())) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showType) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (txType == TransactionType.TRANSFER) LedgerSurfaceHighlight
                                        else typeAccent.copy(alpha = 0.13f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Normal,
                                    color = typeAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (showTag && displayTagging != null && !tagLast) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LedgerAmber.copy(alpha = 0.15f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = displayTagging,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = LedgerAmber,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (showRepeat) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LedgerGreen.copy(alpha = 0.13f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Repeat,
                                    contentDescription = "Repeats",
                                    tint = LedgerGreen,
                                    modifier = Modifier.size(10.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = repeatLabel.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = LedgerGreen,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (showAccount) {
                            Text(
                                text = accountRoute,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = LedgerTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }

                        if (showCategory && categoryText.isNotEmpty()) {
                            Text(
                                text = if (showAccount) "• $categoryText" else categoryText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = LedgerTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }

                        if (showTag && displayTagging != null && tagLast) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(LedgerAmber.copy(alpha = 0.15f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = displayTagging,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Medium,
                                    color = LedgerAmber,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!showNote1 && !showNote2 && showFavorite) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Favorite",
                                tint = LedgerAmber,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .size(13.dp)
                            )
                        }
                    }
                }

                if (showDescription) {
                    Text(
                        text = tx.description!!.trim(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = LedgerTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!hasAnyDetailsContent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "—",
                            style = MaterialTheme.typography.bodySmall,
                            color = LedgerTextMuted
                        )
                        if (showFavorite) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = "Favorite",
                                tint = LedgerAmber,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        // Right Column: Consistently right-aligned whole amount
        if (showAmount) {
            val amountFontSize = if (formattedAmount.length > 12) 12.sp else 13.5.sp
            Column(
                modifier = if (amountColumnWidth != null) Modifier.width(amountColumnWidth) else Modifier.widthIn(min = 84.dp),
                horizontalAlignment = Alignment.End
            ) {
                com.example.ui.components.FitText(
                    text = formattedAmount,
                    style = TabularAmountStyle.copy(
                        fontSize = amountFontSize,
                        fontWeight = FontWeight.Normal
                    ),
                    color = amountColor
                )
                if (showFee && txType == TransactionType.TRANSFER && tx.feeAmount > 0.0) {
                    Text(
                        text = "Fee ${LedgerFormatters.formatAmount(tx.feeAmount, symbol)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = LedgerTextMuted,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        trailing?.invoke(this)
    }
}

/** True at rest and while scrolling up; false once the list is scrolled down. */
@Composable
private fun LazyListState.isScrollingUp(): Boolean {
    var lastIndex by remember(this) { mutableIntStateOf(firstVisibleItemIndex) }
    var lastOffset by remember(this) { mutableIntStateOf(firstVisibleItemScrollOffset) }
    var up by remember(this) { mutableStateOf(true) }
    LaunchedEffect(this) {
        snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }.collect { (index, offset) ->
            if (index != lastIndex || offset != lastOffset) {
                up = index < lastIndex || (index == lastIndex && offset < lastOffset) || (index == 0 && offset == 0)
                lastIndex = index
                lastOffset = offset
            }
        }
    }
    return up
}

private class TxListModel(
    /** The month or date range this list was built for. */
    val periodKey: String,
    val transactions: List<LedgerTransaction>,
    val dayGroups: List<DayTransactionGroup>,
    val income: Double,
    val expense: Double
)

private fun buildTxListModel(
    viewModel: LedgerViewModel,
    bundle: LedgerDataBundle,
    filter: FilterState
): TxListModel {
    val txs = viewModel.transactionsForSelectedMonth(bundle, filter)
    var inc = 0.0
    var exp = 0.0
    txs.forEach { tx ->
        when (tx.txType()) {
            TransactionType.INCOME -> inc += tx.amount
            TransactionType.EXPENSE -> exp += tx.amount
            TransactionType.TRANSFER -> Unit
        }
    }
    val periodKey = if (filter.txDateRangeActive) {
        "${filter.txDateRangeStartEpochDay}..${filter.txDateRangeEndEpochDay}"
    } else {
        "${filter.selectedYear}-${filter.selectedMonth}"
    }
    return TxListModel(periodKey, txs, viewModel.groupByDay(txs), inc, exp)
}

/**
 * Search field that replaces the header row itself (back arrow, text field, clear), so typing
 * happens in place. The keyboard opens straight away; Back or the arrow closes search and clears it.
 */
@Composable
internal fun InlineSearchHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    resultCount: Int?,
    modifier: Modifier = Modifier,
    placeholder: String = "Search all months: notes, account, tag, amount"
) {
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }
    Row(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose, modifier = Modifier.testTag("tx_search_close")) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Close search",
                tint = LedgerTextPrimary
            )
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = LedgerSurfaceElevated,
            border = BorderStroke(1.dp, LedgerAccent.copy(alpha = 0.55f)),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 40.dp)
        ) {
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = LedgerAccent,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = LedgerTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    androidx.compose.foundation.text.BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = LedgerTextPrimary),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(LedgerAccent),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            imeAction = androidx.compose.ui.text.input.ImeAction.Search
                        ),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                            onSearch = { keyboard?.hide() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .focusRequester(focusRequester)
                            .testTag("tx_search_input")
                    )
                }
                if (query.isNotEmpty() && resultCount != null) {
                    Text(
                        text = "$resultCount",
                        style = MaterialTheme.typography.labelSmall,
                        color = LedgerTextMuted,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onQueryChange("")
                            focusRequester.requestFocus()
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = LedgerTextSecondary,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Premium summary card for the Transactions tab: the net figure on the brand gradient, with
 * income and expenses as two stats underneath. Amounts keep 2 decimals and no currency symbol.
 */
@Composable
private fun TransactionsHeroCard(
    income: Double,
    expense: Double,
    total: Double,
    totalRounded: Long,
    modifier: Modifier = Modifier
) {
    // Slim one-line summary: Income | Expenses | Net, all on a single row, on a soft
    // brand-tinted glass with a gradient edge.
    val accent = LedgerAccent
    val incomeTint = LedgerBlue
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(LedgerSurface)
            .background(
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.16f), Color.Transparent, incomeTint.copy(alpha = 0.10f))
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.55f), LedgerBorder.copy(alpha = 0.30f), incomeTint.copy(alpha = 0.45f))
                ),
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .testTag("tx_hero_card"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeroStat(label = "Income", value = income, showMinus = true, color = LedgerBlue, modifier = Modifier.weight(1f))
        HeroDivider()
        HeroStat(label = "Expenses", value = expense, showMinus = true, color = LedgerCoral, modifier = Modifier.weight(1f))
        HeroDivider()
        HeroStat(
            label = "Net",
            value = total,
            color = when {
                totalRounded > 0L -> LedgerGreen
                totalRounded < 0L -> LedgerCoral
                else -> LedgerTextPrimary
            },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HeroDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .width(1.dp)
            .height(26.dp)
            .background(LedgerDivider)
    )
}

@Composable
private fun HeroStat(
    label: String,
    value: Double,
    color: Color,
    modifier: Modifier = Modifier,
    showMinus: Boolean = false
) {
    // Read here, not in the screen, so only this figure redraws while it counts to its new value.
    val rolling by rememberRollingAmount(value)
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = LedgerTextMuted,
                maxLines = 1
            )
        }
        com.example.ui.components.FitText(
            text = if (showMinus) LedgerFormatters.entryAmount(rolling) else LedgerFormatters.formatAmount(rolling),
            style = TabularAmountStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
            color = color,
            textAlign = androidx.compose.ui.text.style.TextAlign.Start
        )
    }
}
