package com.example.ui.screens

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
import androidx.compose.runtime.LaunchedEffect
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
    val monthTransactions = listModel.transactions
    val dayGroups = listModel.dayGroups
    val monthIncome = listModel.income
    val monthExpense = listModel.expense
    val monthTotal = monthIncome - monthExpense

    var showSearchBar by remember { mutableStateOf(false) }
    var showTypeDropdown by remember { mutableStateOf(false) }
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
            // Top Header Bar (Month selector + Entry count + Fields & Search)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurface),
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
                Row(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { viewModel.previousMonth() },
                        modifier = Modifier.testTag("tx_prev_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Previous month",
                            tint = LedgerTextPrimary
                        )
                    }
                    val periodHeaderText = LedgerFormatters.formatMonthYear(filter.selectedYear, filter.selectedMonth)
                    val periodSortKey = filter.selectedYear * 12 + filter.selectedMonth
                    AnimatedContent(
                        targetState = periodSortKey to periodHeaderText,
                        transitionSpec = {
                            LedgerMotion.headerStepTransform(
                                forward = targetState.first >= initialState.first
                            )
                        },
                        label = "tx_period_header"
                    ) { (_, labelText) ->
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                            color = if (filter.txDateRangeActive) LedgerTextMuted else LedgerTextPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showDateRangeDialog = true }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.nextMonth() },
                        modifier = Modifier.testTag("tx_next_month_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Next month",
                            tint = LedgerTextPrimary
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (monthTransactions.isNotEmpty() && LocalConfiguration.current.screenWidthDp >= 400) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = LedgerSurfaceElevated,
                            border = BorderStroke(0.75.dp, LedgerBorder.copy(alpha = 0.6f)),
                            modifier = Modifier.padding(end = 2.dp)
                        ) {
                            Text(
                                text = "${monthTransactions.size} ${if (monthTransactions.size == 1) "entry" else "entries"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = LedgerTextMuted,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    val customFieldsActive = filter.selectedMainTxFields != MainTransactionField.DEFAULT ||
                        viewPrefs.txRowDensity != TxRowDensity.COMFORTABLE
                    Surface(
                        onClick = {
                            LedgerHaptics.tap(haptics)
                            showFieldsDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (customFieldsActive) LedgerGreen.copy(alpha = 0.13f) else LedgerSurfaceElevated,
                        border = BorderStroke(
                            0.75.dp,
                            if (customFieldsActive) LedgerGreen.copy(alpha = 0.5f) else LedgerBorder.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .heightIn(min = 32.dp)
                            .testTag("tx_fields_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = "View fields",
                                tint = if (customFieldsActive) LedgerGreen else LedgerTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Fields",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                color = if (customFieldsActive) LedgerGreen else LedgerTextPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) viewModel.setSearchQuery("")
                        },
                        modifier = Modifier.testTag("tx_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search transactions",
                            tint = if (showSearchBar || filter.searchQuery.isNotEmpty()) LedgerAccent else LedgerTextSecondary
                        )
                    }
                }
                }
                }
            }

            // Single-Line Filter Row: 1. Transaction Type (multi-select)  2. Date Range  3. Taggings
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurface),
                contentAlignment = Alignment.Center
            ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Transaction Type Filter Pill + Multi-Select Checkbox Menu
                Box(modifier = Modifier.weight(1f)) {
                    val selectedTypes = filter.selectedTransactionTypes
                    val typeActive = selectedTypes.isNotEmpty()
                    val typeLabel = when {
                        selectedTypes.isEmpty() -> "Type"
                        selectedTypes.size == 1 -> when (selectedTypes.first()) {
                            TransactionType.INCOME -> "Income"
                            TransactionType.EXPENSE -> "Expense"
                            TransactionType.TRANSFER -> "Transfers"
                        }
                        selectedTypes.size == TransactionType.entries.size -> "All Types"
                        else -> "${selectedTypes.size} Types"
                    }
                    val typeAccent = when {
                        selectedTypes.size == 1 && TransactionType.INCOME in selectedTypes -> LedgerBlue
                        selectedTypes.size == 1 && TransactionType.TRANSFER in selectedTypes -> LedgerGreen
                        typeActive -> LedgerAccent
                        else -> LedgerTextSecondary
                    }
                    Surface(
                        onClick = { showTypeDropdown = true },
                        shape = RoundedCornerShape(10.dp),
                        color = if (typeActive) typeAccent.copy(alpha = 0.13f) else LedgerSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (typeActive) typeAccent.copy(alpha = 0.48f) else LedgerBorder.copy(alpha = 0.72f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .testTag("tx_type_filter_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FilterList,
                                contentDescription = "Filter by transaction type",
                                tint = typeAccent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                fontWeight = if (typeActive) FontWeight.Medium else FontWeight.Normal,
                                color = if (typeActive) typeAccent else LedgerTextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (typeActive) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear type filter",
                                    tint = typeAccent,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .clickable { viewModel.clearTransactionTypeFilters() }
                                        .testTag("tx_clear_type_filter_button")
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    tint = LedgerTextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

                    DropdownMenu(
                        expanded = showTypeDropdown,
                        onDismissRequest = { showTypeDropdown = false },
                        containerColor = LedgerSurfaceElevated
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "All Types",
                                    color = if (!typeActive) LedgerAccent else LedgerTextPrimary,
                                    fontWeight = if (!typeActive) FontWeight.Medium else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (!typeActive) {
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
                                viewModel.clearTransactionTypeFilters()
                                showTypeDropdown = false
                            },
                            modifier = Modifier.testTag("tx_type_filter_all")
                        )
                        HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                        listOf(
                            Triple(TransactionType.INCOME, "Income", LedgerBlue),
                            Triple(TransactionType.EXPENSE, "Expense", LedgerCoral),
                            Triple(TransactionType.TRANSFER, "Transfers", LedgerGreen)
                        ).forEach { (txType, label, accent) ->
                            val checked = txType in selectedTypes
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = null,
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = accent,
                                                checkmarkColor = Color.White,
                                                uncheckedColor = LedgerTextSecondary
                                            ),
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = label,
                                            color = if (checked) accent else LedgerTextPrimary,
                                            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal
                                        )
                                    }
                                },
                                onClick = { viewModel.toggleTransactionTypeFilter(txType) },
                                modifier = Modifier.testTag("tx_type_filter_${txType.name.lowercase()}")
                            )
                        }
                        HorizontalDivider(color = LedgerDivider, thickness = 0.5.dp)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Done",
                                    color = LedgerAccent,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            onClick = { showTypeDropdown = false },
                            modifier = Modifier.testTag("tx_type_filter_done")
                        )
                    }
                }

                // 2. Date Range Filter Pill
                Surface(
                    onClick = { showDateRangeDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    color = if (filter.txDateRangeActive) LedgerAccent.copy(alpha = 0.13f) else LedgerSurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (filter.txDateRangeActive) LedgerAccent.copy(alpha = 0.48f) else LedgerBorder.copy(alpha = 0.72f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .testTag("tx_date_range_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DateRange,
                            contentDescription = "Filter by date range",
                            tint = if (filter.txDateRangeActive) LedgerAccent else LedgerTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (filter.txDateRangeActive) activeDateRangeLabel else "Date Range",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                            fontWeight = if (filter.txDateRangeActive) FontWeight.Medium else FontWeight.Normal,
                            color = if (filter.txDateRangeActive) LedgerAccent else LedgerTextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (filter.txDateRangeActive) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear date range",
                                tint = LedgerAccent,
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(CircleShape)
                                    .clickable { viewModel.clearTransactionsDateRange() }
                                    .testTag("tx_clear_date_range_button")
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                tint = LedgerTextMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                // 3. Tagging Filter Pill + Dropdown Menu
                Box(modifier = Modifier.weight(1f)) {
                    val tagActive = filter.selectedTagFilter != null
                    Surface(
                        onClick = { showTagDropdown = true },
                        shape = RoundedCornerShape(10.dp),
                        color = if (tagActive) LedgerAccent.copy(alpha = 0.13f) else LedgerSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (tagActive) LedgerAccent.copy(alpha = 0.48f) else LedgerBorder.copy(alpha = 0.72f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .testTag("tx_filter_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocalOffer,
                                contentDescription = "Filter by tagging",
                                tint = if (tagActive) LedgerAccent else LedgerTextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = filter.selectedTagFilter ?: "Taggings",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                fontWeight = if (tagActive) FontWeight.Medium else FontWeight.Normal,
                                color = if (tagActive) LedgerAccent else LedgerTextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (tagActive) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear tagging filter",
                                    tint = LedgerAccent,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .clip(CircleShape)
                                        .clickable { viewModel.setTagFilter(null) }
                                        .testTag("tx_clear_tag_filter_button")
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    tint = LedgerTextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }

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
            }
            }

            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.72f), thickness = 1.dp)

            // Hero summary card: the month's net figure up front on the brand gradient, with
            // income and expenses as two quiet stats below it. Amounts keep 2 decimals.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurface),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val rollingIncome by rememberRollingAmount(monthIncome)
                val rollingExpense by rememberRollingAmount(monthExpense)
                val rollingTotal by rememberRollingAmount(monthTotal)
                TransactionsHeroCard(
                    title = when {
                        filter.searchQuery.isNotBlank() && !filter.txDateRangeActive -> "Search results · all months"
                        filter.txDateRangeActive -> "Net for $activeDateRangeLabel"
                        else -> "Net for " + LedgerFormatters.formatMonthYear(filter.selectedYear, filter.selectedMonth)
                    },
                    income = rollingIncome,
                    expense = rollingExpense,
                    total = rollingTotal,
                    totalRounded = monthTotal.roundToLong(),
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp)
                )
                HorizontalDivider(color = LedgerDivider.copy(alpha = 0.72f), thickness = 1.dp)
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

        // Coral Floating Action Button (+)
        val fabInteraction = remember { MutableInteractionSource() }
        FloatingActionButton(
            onClick = {
                LedgerHaptics.tap(haptics)
                onAddTransaction()
            },
            interactionSource = fabInteraction,
            shape = RoundedCornerShape(18.dp),
            containerColor = LedgerAccent,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .size(56.dp)
                .pressScale(fabInteraction, pressedScale = 0.94f)
                .testTag("add_transaction_fab")
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "Add Transaction",
                modifier = Modifier.size(26.dp)
            )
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
        Text(
            text = value,
            style = TabularAmountStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
            color = valueColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DailyTransactionsList(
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Filled.ReceiptLong,
                    contentDescription = null,
                    tint = LedgerTextMuted,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = when {
                        hasAnyActiveFilter && !isDateRangeActive -> "No matching transactions"
                        isDateRangeActive -> "No transactions in this date range"
                        else -> "No transactions for this month"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = LedgerTextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (hasAnyActiveFilter) {
                        "Try adjusting or clearing your filters, or tap + to add a new entry."
                    } else {
                        "Tap the + button to log an expense, income, or account transfer."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = LedgerTextSecondary,
                    textAlign = TextAlign.Center
                )
                if (hasAnyActiveFilter) {
                    Spacer(modifier = Modifier.height(14.dp))
                    TextButton(
                        onClick = onResetFilters,
                        modifier = Modifier.testTag("empty_clear_date_range_button")
                    ) {
                        Text("Reset Filters", color = LedgerAccent, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        return
    }

    val cardBorder = LedgerDivider
    val cardBg = LedgerSurface
    LazyColumn(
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
                        .padding(horizontal = 10.dp)
                        .ledgerCardSegment(
                            segment = if (rowCount == 0) CardSegment.SINGLE else CardSegment.TOP,
                            background = cardBg,
                            border = cardBorder
                        )
                )
            }
            itemsIndexed(
                items = group.transactions,
                key = { _, tx -> tx.id },
                contentType = { _, _ -> "tx_row" }
            ) { index, tx ->
                val isLast = index == rowCount - 1
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .animateItem()
                        .padding(horizontal = 10.dp)
                        .ledgerCardSegment(
                            segment = if (isLast) CardSegment.BOTTOM else CardSegment.MIDDLE,
                            background = cardBg,
                            border = cardBorder
                        )
                ) {
                    TransactionRowItem(
                        tx = tx,
                        bundle = bundle,
                        symbol = symbol,
                        selectedFields = selectedFields,
                        compact = compact,
                        onClick = { onEditTransaction(tx) }
                    )
                    if (!isLast) {
                        HorizontalDivider(
                            color = LedgerDivider.copy(alpha = 0.7f),
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(start = 25.dp, end = 12.dp)
                        )
                    }
                }
            }
            item(key = "spacer_${group.epochDay}", contentType = "day_spacer") {
                Spacer(modifier = Modifier.height(10.dp))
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
    val monthYear = remember(group.epochDay) { LedgerFormatters.monthYearDot(group.epochDay) }
    val isToday = remember(group.epochDay) { group.epochDay == LedgerFormatters.todayEpochDay() }
    // One highlight colour for every day; "Today" is called out in words, not with a new colour.
    val accent = LedgerAccent
    val hasIncome = group.dayIncome.roundToLong() > 0L
    val hasExpense = group.dayExpense.roundToLong() > 0L

    // Highlighted heading: tinted band, accent bar and a date badge, so each day stands out.
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(accent.copy(alpha = 0.08f))
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(LedgerAccentDeep, accent))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = dayNum,
                    style = TabularAmountStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isToday) "Today · $weekday" else weekday,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.5.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = LedgerTextPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "$monthYear · ${group.transactions.size} ${if (group.transactions.size == 1) "entry" else "entries"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = LedgerTextMuted,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (hasIncome || hasExpense) {
                Column(horizontalAlignment = Alignment.End) {
                    if (hasIncome) {
                        Text(
                            text = LedgerFormatters.formatAmount(group.dayIncome, symbol),
                            style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = LedgerBlue,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (hasExpense) {
                        Text(
                            text = LedgerFormatters.formatAmount(group.dayExpense, symbol),
                            style = TabularAmountStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            color = LedgerCoral,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = accent.copy(alpha = 0.18f), thickness = 1.dp)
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

    val accountRoute = remember(tx.id, txType, tx.accountId, tx.toAccountId, bundle.accounts, showAccount) {
        if (!showAccount) ""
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
            when {
                catName.isNotEmpty() && sub.isNotEmpty() -> "$catName / $sub"
                catName.isNotEmpty() -> catName
                else -> ""
            }
        }
    }

    val displayTagging = remember(tx.id, txType, tx.tagging, tx.toTagging, showTag) {
        if (!showTag) null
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

    val amountColor = when (txType) {
        TransactionType.INCOME -> LedgerBlue
        TransactionType.EXPENSE -> LedgerCoral
        TransactionType.TRANSFER -> LedgerTextPrimary
    }
    val formattedAmount = when (txType) {
        TransactionType.INCOME -> LedgerFormatters.formatAmount(tx.amount, symbol)
        TransactionType.EXPENSE -> LedgerFormatters.formatAmount(tx.amount, symbol)
        TransactionType.TRANSFER -> LedgerFormatters.formatAmount(tx.amount, symbol)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 42.dp else 52.dp)
            .background(LedgerSurface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 10.dp)
            .testTag("tx_row_${tx.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Subtle vertical direction indicator rail
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(if (compact) 22.dp else 30.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(leftRailColor)
        )
        Spacer(modifier = Modifier.width(10.dp))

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

                        if (showTag && displayTagging != null) {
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
                modifier = Modifier.widthIn(min = 84.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = formattedAmount,
                    style = TabularAmountStyle.copy(
                        fontSize = amountFontSize,
                        fontWeight = FontWeight.Normal
                    ),
                    color = amountColor,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false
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
    }
}

private class TxListModel(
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
    return TxListModel(txs, viewModel.groupByDay(txs), inc, exp)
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
    title: String,
    income: Double,
    expense: Double,
    total: Double,
    totalRounded: Long,
    modifier: Modifier = Modifier
) {
    val gradient = Brush.linearGradient(listOf(LedgerAccentDeep, LedgerAccent))
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(gradient)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("tx_hero_card")
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp, fontSize = 10.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = LedgerFormatters.formatAmount(total),
                style = TabularAmountStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (totalRounded != 0L) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (totalRounded > 0L) "Surplus" else "Deficit",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.16f))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HeroStat(label = "Income", value = income, dot = LedgerBlue, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(26.dp)
                    .background(Color.White.copy(alpha = 0.18f))
            )
            Spacer(modifier = Modifier.width(12.dp))
            HeroStat(label = "Expenses", value = expense, dot = LedgerCoral, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun HeroStat(label: String, value: Double, dot: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = LedgerFormatters.formatAmount(value),
            style = TabularAmountStyle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
