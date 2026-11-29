package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Checklist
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
import com.example.viewmodel.DayTransactionGroup
import com.example.viewmodel.FilterState
import com.example.viewmodel.LedgerDataBundle
import com.example.viewmodel.LedgerViewModel
import java.util.Calendar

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
    val monthTransactions = remember(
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
        viewModel.transactionsForSelectedMonth(bundle, filter)
    }
    val dayGroups = remember(monthTransactions) { viewModel.groupByDay(monthTransactions) }
    val (monthIncome, monthExpense) = remember(monthTransactions) {
        var inc = 0.0
        var exp = 0.0
        monthTransactions.forEach { tx ->
            when (tx.txType()) {
                TransactionType.INCOME -> inc += tx.amount
                TransactionType.EXPENSE -> exp += tx.amount
                TransactionType.TRANSFER -> Unit
            }
        }
        inc to exp
    }
    val monthTotal = monthIncome - monthExpense

    var showSearchBar by remember { mutableStateOf(false) }
    var showTypeDropdown by remember { mutableStateOf(false) }
    var showTagDropdown by remember { mutableStateOf(false) }
    var showDateRangeDialog by remember { mutableStateOf(false) }
    var showFieldsDialog by remember { mutableStateOf(false) }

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
            // Top Header Bar (Month selector or active Date Range + Favorites & Search)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurface)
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
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                        color = if (filter.txDateRangeActive) LedgerTextMuted else LedgerTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showDateRangeDialog = true }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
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

                val customFieldsActive = filter.selectedMainTxFields != MainTransactionField.DEFAULT
                IconButton(
                    onClick = { showFieldsDialog = true },
                    modifier = Modifier.testTag("tx_fields_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Checklist,
                        contentDescription = "Choose fields to view",
                        tint = if (customFieldsActive) LedgerGreen else LedgerTextSecondary
                    )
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
                        tint = if (showSearchBar || filter.searchQuery.isNotEmpty()) LedgerCoral else LedgerTextSecondary
                    )
                }
            }

            // Expandable Search Bar
            AnimatedVisibility(
                visible = showSearchBar,
                enter = LedgerMotion.expandEnter(),
                exit = LedgerMotion.shrinkExit()
            ) {
                OutlinedTextField(
                    value = filter.searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = {
                        Text(
                            "Search note 1, note 2, category, account, tag...",
                            color = LedgerTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    trailingIcon = {
                        if (filter.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = LedgerTextSecondary)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = LedgerSurfaceElevated,
                        unfocusedContainerColor = LedgerSurfaceElevated,
                        focusedBorderColor = LedgerCoral.copy(alpha = 0.78f),
                        unfocusedBorderColor = LedgerBorder.copy(alpha = 0.72f),
                        focusedTextColor = LedgerTextPrimary,
                        unfocusedTextColor = LedgerTextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LedgerSurface)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("tx_search_input")
                )
            }

            // Single-Line Filter Row: 1. Transaction Type (multi-select)  2. Date Range  3. Taggings
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LedgerSurface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        typeActive -> LedgerCoral
                        else -> LedgerTextSecondary
                    }
                    Surface(
                        onClick = { showTypeDropdown = true },
                        shape = RoundedCornerShape(12.dp),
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
                                fontWeight = if (typeActive) FontWeight.SemiBold else FontWeight.Medium,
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
                                    color = if (!typeActive) LedgerCoral else LedgerTextPrimary,
                                    fontWeight = if (!typeActive) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (!typeActive) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = LedgerCoral,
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
                                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal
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
                                    color = LedgerCoral,
                                    fontWeight = FontWeight.SemiBold,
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
                    shape = RoundedCornerShape(12.dp),
                    color = if (filter.txDateRangeActive) LedgerCoral.copy(alpha = 0.13f) else LedgerSurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        if (filter.txDateRangeActive) LedgerCoral.copy(alpha = 0.48f) else LedgerBorder.copy(alpha = 0.72f)
                    ),
                    modifier = Modifier
                        .weight(1.08f)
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
                            tint = if (filter.txDateRangeActive) LedgerCoral else LedgerTextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (filter.txDateRangeActive) activeDateRangeLabel else "Date Range",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                            fontWeight = if (filter.txDateRangeActive) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (filter.txDateRangeActive) LedgerCoral else LedgerTextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (filter.txDateRangeActive) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Clear date range",
                                tint = LedgerCoral,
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
                        shape = RoundedCornerShape(12.dp),
                        color = if (tagActive) LedgerCoral.copy(alpha = 0.13f) else LedgerSurfaceElevated,
                        border = BorderStroke(
                            1.dp,
                            if (tagActive) LedgerCoral.copy(alpha = 0.48f) else LedgerBorder.copy(alpha = 0.72f)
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
                                tint = if (tagActive) LedgerCoral else LedgerTextSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = filter.selectedTagFilter ?: "Taggings",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                fontWeight = if (tagActive) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (tagActive) LedgerCoral else LedgerTextPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (tagActive) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear tagging filter",
                                    tint = LedgerCoral,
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
                                    color = if (filter.selectedTagFilter == null) LedgerCoral else LedgerTextPrimary,
                                    fontWeight = if (filter.selectedTagFilter == null) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            trailingIcon = if (filter.selectedTagFilter == null) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = LedgerCoral,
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
                                            color = if (selected) LedgerCoral else LedgerTextPrimary,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (selected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = LedgerCoral,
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

            HorizontalDivider(color = LedgerDivider.copy(alpha = 0.72f), thickness = 1.dp)

            // 3-Column Income / Expenses / Total Summary Strip
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LedgerSurface)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SummaryMetricColumn(
                        label = "Income",
                        value = LedgerFormatters.formatAmount(monthIncome, symbol, includeSymbol = false),
                        valueColor = LedgerBlue,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricColumn(
                        label = "Expenses",
                        value = LedgerFormatters.formatAmount(monthExpense, symbol, includeSymbol = false),
                        valueColor = LedgerCoral,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricColumn(
                        label = "Total",
                        value = LedgerFormatters.formatAmount(monthTotal, symbol, includeSymbol = false),
                        valueColor = if (monthTotal < -0.004) LedgerCoral else LedgerTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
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
            onClick = onAddTransaction,
            interactionSource = fabInteraction,
            shape = RoundedCornerShape(18.dp),
            containerColor = LedgerCoral,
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
        MainTransactionFieldsDialog(
            selectedFields = filter.selectedMainTxFields,
            onDismiss = { showFieldsDialog = false },
            onApply = { chosen ->
                viewModel.setMainTransactionFields(chosen)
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
            style = MaterialTheme.typography.labelSmall,
            color = LedgerTextSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = TabularAmountStyle.copy(fontSize = 13.5.sp),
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
                        Text("Reset Filters", color = LedgerCoral, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        dayGroups.forEach { group ->
            item(key = "header_${group.epochDay}", contentType = "day_header") {
                DayGroupHeader(
                    group = group,
                    modifier = Modifier.animateItem()
                )
            }
            items(
                items = group.transactions,
                key = { it.id },
                contentType = { "tx_row" }
            ) { tx ->
                Column(modifier = Modifier.animateItem()) {
                    TransactionRowItem(
                        tx = tx,
                        bundle = bundle,
                        symbol = symbol,
                        selectedFields = selectedFields,
                        onClick = { onEditTransaction(tx) }
                    )
                    HorizontalDivider(color = LedgerDivider.copy(alpha = 0.5f), thickness = 0.5.dp)
                }
            }
            item(key = "spacer_${group.epochDay}", contentType = "day_spacer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(LedgerBackground)
                )
            }
        }
    }
}

@Composable
private fun DayGroupHeader(
    group: DayTransactionGroup,
    modifier: Modifier = Modifier
) {
    val dayNum = remember(group.epochDay) { LedgerFormatters.dayOfMonthPadded(group.epochDay) }
    val weekday = remember(group.epochDay) { LedgerFormatters.weekdayShort(group.epochDay) }
    val monthYear = remember(group.epochDay) { LedgerFormatters.monthYearDot(group.epochDay) }
    val dow = remember(group.epochDay) { LedgerFormatters.dayOfWeekIndex(group.epochDay) }
    val badgeBg = when (dow) {
        Calendar.SATURDAY -> LedgerBlue
        Calendar.SUNDAY -> LedgerCoral
        else -> LedgerSurfaceHighlight
    }

    Column(modifier = modifier.fillMaxWidth().background(LedgerSurface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dayNum,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                ),
                color = LedgerTextPrimary,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(badgeBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = weekday,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = monthYear,
                style = MaterialTheme.typography.labelSmall,
                color = LedgerTextMuted,
                maxLines = 1,
                softWrap = false
            )
        }
        HorizontalDivider(color = LedgerDivider.copy(alpha = 0.72f), thickness = 1.dp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionRowItem(
    tx: LedgerTransaction,
    bundle: LedgerDataBundle,
    symbol: String,
    selectedFields: Set<MainTransactionField> = MainTransactionField.DEFAULT,
    onClick: () -> Unit
) {
    val txType = tx.txType()
    val category = bundle.categoryById(tx.categoryId)
    val leftPrimary = when (txType) {
        TransactionType.INCOME -> "Income"
        TransactionType.EXPENSE -> "Expense"
        TransactionType.TRANSFER -> "Transfer"
    }

    val showType = MainTransactionField.TYPE in selectedFields
    val showNote1 = MainTransactionField.NOTE_1 in selectedFields && tx.note.isNotBlank()
    val showNote2 = MainTransactionField.NOTE_2 in selectedFields && tx.note2.isNotBlank()
    val showAccount = MainTransactionField.ACCOUNT in selectedFields
    val showCategory = MainTransactionField.CATEGORY in selectedFields && !category?.name.isNullOrBlank()
    val showTag = MainTransactionField.TAG in selectedFields
    val showDescription = MainTransactionField.DESCRIPTION in selectedFields && !tx.description.isNullOrBlank()
    val showAmount = MainTransactionField.AMOUNT in selectedFields

    val showMiddleColumn = MainTransactionField.NOTE_1 in selectedFields ||
        MainTransactionField.NOTE_2 in selectedFields ||
        MainTransactionField.ACCOUNT in selectedFields ||
        MainTransactionField.CATEGORY in selectedFields ||
        MainTransactionField.TAG in selectedFields ||
        MainTransactionField.DESCRIPTION in selectedFields

    val accountRoute = if (showAccount) {
        when (txType) {
            TransactionType.TRANSFER -> {
                "${bundle.accountName(tx.accountId)} → ${bundle.accountName(tx.toAccountId)}"
            }
            else -> bundle.accountName(tx.accountId)
        }
    } else {
        ""
    }

    val categoryText = if (showCategory) {
        val catName = category?.name?.trim().orEmpty()
        val sub = tx.subcategory?.trim().orEmpty()
        when {
            catName.isNotEmpty() && sub.isNotEmpty() -> "$catName / $sub"
            catName.isNotEmpty() -> catName
            else -> ""
        }
    } else {
        ""
    }

    val displayTagging = if (showTag) {
        val fromTag1 = tx.effectiveTagging()
        val toTag1 = tx.effectiveToTagging()
        when {
            fromTag1 == null && toTag1 == null -> null
            fromTag1 != null && toTag1 == null -> fromTag1
            fromTag1 == null && toTag1 != null -> if (txType == TransactionType.TRANSFER) "— → $toTag1" else toTag1
            fromTag1.equals(toTag1, ignoreCase = true) -> fromTag1
            else -> "$fromTag1 → $toTag1"
        }
    } else {
        null
    }

    val hasAnyMiddleContent = showNote1 || showNote2 || showAccount ||
        (showCategory && categoryText.isNotEmpty()) ||
        (showTag && displayTagging != null) ||
        showDescription

    val amountColor = when (txType) {
        TransactionType.INCOME -> LedgerBlue
        TransactionType.EXPENSE -> LedgerCoral
        TransactionType.TRANSFER -> LedgerTextPrimary
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(LedgerSurface)
            .clickable(onClick = onClick)
            .testTag("tx_row_${tx.id}")
    ) {
        val leftColWidth = (maxWidth * 0.21f).coerceIn(66.dp, 88.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Column: Transaction Type (only if ticked)
            if (showType) {
                Box(
                    modifier = Modifier
                        .width(leftColWidth)
                        .padding(end = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = leftPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        color = LedgerTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Middle Column: Only ticked fields
            if (showMiddleColumn) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (showAmount) 8.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (showNote1) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tx.note.trim(),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = LedgerTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (tx.favorite) {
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
                                    MaterialTheme.typography.labelSmall
                                } else {
                                    MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                },
                                color = if (showNote1) LedgerTextSecondary else LedgerTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!showNote1 && tx.favorite) {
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

                    if (showAccount || (showCategory && categoryText.isNotEmpty()) || (showTag && displayTagging != null)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (showAccount) {
                                Text(
                                    text = accountRoute,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                            if (showCategory && categoryText.isNotEmpty()) {
                                Text(
                                    text = if (showAccount) "• $categoryText" else categoryText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LedgerTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                            if (showTag && displayTagging != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(LedgerSurfaceHighlight)
                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                ) {
                                    Text(
                                        text = displayTagging,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        color = LedgerTextSecondary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (showDescription) {
                        Text(
                            text = tx.description!!.trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = LedgerTextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (!hasAnyMiddleContent) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "—",
                                style = MaterialTheme.typography.bodySmall,
                                color = LedgerTextMuted
                            )
                            if (tx.favorite) {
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

            // Right Column: Amount (only if ticked)
            if (showAmount) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = LedgerFormatters.formatAmount(tx.amount, symbol),
                        style = TabularAmountStyle.copy(fontSize = 13.5.sp),
                        color = amountColor,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (txType == TransactionType.TRANSFER && tx.feeAmount > 0.0) {
                        Text(
                            text = "Fee ${LedgerFormatters.formatAmount(tx.feeAmount, symbol)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LedgerTextMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
