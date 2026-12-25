package com.expensetracker.app.ui.screens.transactions

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.ReportCalculator
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.TransactionActionSheetHost
import com.expensetracker.app.ui.components.TransactionRowCard
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    uiState: AppUiState,
    onAddTransaction: () -> Unit,
    onOpenCatchUpWeek: () -> Unit = {},
    onEditTransaction: (TransactionWithDetails) -> Unit,
    onDeleteTransaction: (TransactionWithDetails) -> Unit,
    onRestoreTransaction: (TransactionWithDetails) -> Unit,
    onExportFilteredCsv: (android.net.Uri, List<TransactionWithDetails>, (Result<Int>) -> Unit) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val zoneId = ZoneId.systemDefault()

    var searchQuery by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<TransactionType?>(null) }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    val selectedAccountIds = remember { mutableStateListOf<Long>() }
    var selectedTagId by remember { mutableStateOf<Long?>(null) }
    var minAmountText by remember { mutableStateOf("") }
    var maxAmountText by remember { mutableStateOf("") }
    var filterStartDate by remember { mutableStateOf<LocalDate?>(null) }
    var filterEndDate by remember { mutableStateOf<LocalDate?>(null) }
    var newestFirst by remember { mutableStateOf(true) }
    var isCalendarMode by remember { mutableStateOf(false) }

    var calendarMonth by remember { mutableStateOf(YearMonth.now(zoneId)) }
    var selectedCalendarDay by remember { mutableStateOf<LocalDate?>(LocalDate.now(zoneId)) }

    var showTypeDialog by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showAmountDialog by remember { mutableStateOf(false) }
    var showDateDialog by remember { mutableStateOf(false) }
    var actionTarget by remember { mutableStateOf<TransactionWithDetails?>(null) }

    val filteredList = remember(
        uiState.allTransactions,
        uiState.categoriesById,
        searchQuery,
        selectedType,
        selectedCategoryId,
        selectedAccountIds.toList(),
        selectedTagId,
        minAmountText,
        maxAmountText,
        filterStartDate,
        filterEndDate,
        newestFirst,
    ) {
        val minMinor = MoneyFormatter.parseToMinorUnits(minAmountText)
        val maxMinor = MoneyFormatter.parseToMinorUnits(maxAmountText)
        val q = searchQuery.trim().lowercase()

        val matches = uiState.allTransactions.filter { detail ->
            val tx = detail.transaction
            val date = Instant.ofEpochMilli(tx.timestampMillis).atZone(zoneId).toLocalDate()
            val catName = uiState.categoriesById[tx.refundForCategoryId ?: tx.categoryId]?.name.orEmpty()
            val subName = uiState.categoriesById[tx.subCategoryId]?.name.orEmpty()
            val tagNames = detail.tags.joinToString(" ") { it.name }

            val qOk = q.isEmpty() ||
                tx.note.orEmpty().lowercase().contains(q) ||
                tx.payeeName.orEmpty().lowercase().contains(q) ||
                catName.lowercase().contains(q) ||
                subName.lowercase().contains(q) ||
                tagNames.lowercase().contains(q)
            val typeOk = selectedType == null || tx.type == selectedType
            val catOk = selectedCategoryId == null ||
                tx.categoryId == selectedCategoryId ||
                tx.subCategoryId == selectedCategoryId ||
                tx.refundForCategoryId == selectedCategoryId
            val accOk = selectedAccountIds.isEmpty() || tx.accountId in selectedAccountIds
            val tagOk = selectedTagId == null || detail.tags.any { it.id == selectedTagId }
            val minOk = minMinor == null || tx.amountMinor >= minMinor
            val maxOk = maxMinor == null || tx.amountMinor <= maxMinor
            val startOk = filterStartDate == null || !date.isBefore(filterStartDate)
            val endOk = filterEndDate == null || !date.isAfter(filterEndDate)

            qOk && typeOk && catOk && accOk && tagOk && minOk && maxOk && startOk && endOk
        }
        if (newestFirst) {
            matches.sortedWith(compareByDescending<TransactionWithDetails> { it.transaction.timestampMillis }.thenByDescending { it.transaction.id })
        } else {
            matches.sortedWith(compareBy<TransactionWithDetails> { it.transaction.timestampMillis }.thenBy { it.transaction.id })
        }
    }

    val csvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            onExportFilteredCsv(uri, filteredList) { res ->
                scope.launch {
                    val msg = res.fold(
                        onSuccess = { count -> "Exported $count filtered rows" },
                        onFailure = { "Export failed: ${it.localizedMessage}" },
                    )
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    val deleteWithUndo: (TransactionWithDetails) -> Unit = { target ->
        onDeleteTransaction(target)
        scope.launch {
            val res = snackbarHostState.showSnackbar(
                message = "Deleted ${MoneyFormatter.format(target.transaction.amountMinor, uiState.formatConfig, forceVisible = true)}",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short,
            )
            if (res == SnackbarResult.ActionPerformed) onRestoreTransaction(target)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Transactions", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = onOpenCatchUpWeek) {
                        Icon(
                            painter = painterResource(R.drawable.ic_streak),
                            contentDescription = "Catch-up Week",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            com.expensetracker.app.ui.security.AppLockManager.suppressNextAutoLock()
                            csvLauncher.launch(BackupRepository.defaultCsvFileName())
                        },
                    ) {
                        Icon(painterResource(R.drawable.ic_save_file), contentDescription = "Export filtered CSV")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddTransaction,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add transaction") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search note, payee, category, tag…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(8.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !isCalendarMode,
                    onClick = { isCalendarMode = false },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(painterResource(R.drawable.ic_list), contentDescription = null, modifier = Modifier.size(16.dp)) },
                ) { Text("List") }
                SegmentedButton(
                    selected = isCalendarMode,
                    onClick = { isCalendarMode = true },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, modifier = Modifier.size(16.dp)) },
                ) { Text("Calendar") }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = selectedType != null,
                    onClick = { showTypeDialog = true },
                    label = { Text(selectedType?.label ?: "Type") },
                )
                FilterChip(
                    selected = selectedCategoryId != null,
                    onClick = { showCategoryDialog = true },
                    label = { Text(selectedCategoryId?.let { uiState.categoriesById[it]?.name } ?: "Category") },
                )
                FilterChip(
                    selected = selectedAccountIds.isNotEmpty(),
                    onClick = { showAccountDialog = true },
                    label = { Text(if (selectedAccountIds.isEmpty()) "Accounts" else "Accounts (${selectedAccountIds.size})") },
                )
                FilterChip(
                    selected = selectedTagId != null,
                    onClick = { showTagDialog = true },
                    label = { Text(selectedTagId?.let { id -> uiState.tags.firstOrNull { it.id == id }?.name } ?: "Tag") },
                )
                FilterChip(
                    selected = minAmountText.isNotBlank() || maxAmountText.isNotBlank(),
                    onClick = { showAmountDialog = true },
                    label = { Text("Amount") },
                )
                FilterChip(
                    selected = filterStartDate != null || filterEndDate != null,
                    onClick = { showDateDialog = true },
                    label = { Text("Dates") },
                )
                FilterChip(
                    selected = !newestFirst,
                    onClick = { newestFirst = !newestFirst },
                    label = { Text(if (newestFirst) "Newest" else "Oldest") },
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (isCalendarMode) {
                CalendarMonthView(
                    month = calendarMonth,
                    selectedDay = selectedCalendarDay,
                    transactions = filteredList,
                    uiState = uiState,
                    onPrevMonth = { calendarMonth = calendarMonth.minusMonths(1) },
                    onNextMonth = { calendarMonth = calendarMonth.plusMonths(1) },
                    onSelectDay = { selectedCalendarDay = it },
                    onSelectTransaction = { actionTarget = it },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (filteredList.isEmpty()) {
                        item {
                            Text(
                                text = "No matching transactions",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        val grouped = filteredList.groupBy {
                            Instant.ofEpochMilli(it.transaction.timestampMillis).atZone(zoneId).toLocalDate()
                        }
                        grouped.forEach { (date, dayItems) ->
                            val dayFlow = ReportCalculator.computeCashFlow(dayItems)
                            item(key = "header_${date.toEpochDay()}") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.US)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Net ${MoneyFormatter.format(dayFlow.netExpenseMinor, uiState.formatConfig)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            items(items = dayItems, key = { it.transaction.id }) { detail ->
                                TransactionRowCard(
                                    detail = detail,
                                    categoriesById = uiState.categoriesById,
                                    accountsById = uiState.accountsById,
                                    formatConfig = uiState.formatConfig,
                                    showTransactionTime = uiState.preferences.showTransactionTime,
                                    secondaryCurrencyCode = uiState.preferences.secondaryCurrencyCode,
                                    secondaryCurrencyRate = uiState.secondaryCurrencyRate,
                                    onClick = { actionTarget = detail },
                                    onLongClick = { actionTarget = detail },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTypeDialog) {
        AlertDialog(
            onDismissRequest = { showTypeDialog = false },
            title = { Text("Filter by Type") },
            text = {
                Column {
                    TextButton(onClick = { selectedType = null; showTypeDialog = false }) { Text("All Types") }
                    TransactionType.entries.forEach { t ->
                        TextButton(onClick = { selectedType = t; showTypeDialog = false }) { Text(t.label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTypeDialog = false }) { Text("Close") } },
        )
    }

    if (showCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("Filter by Category") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    item {
                        TextButton(onClick = { selectedCategoryId = null; showCategoryDialog = false }) { Text("All Categories") }
                    }
                    items(uiState.categories.filter { !it.isArchived }) { cat ->
                        val prefix = if (cat.parentCategoryId != null) "   ↳ " else ""
                        TextButton(onClick = { selectedCategoryId = cat.id; showCategoryDialog = false }) {
                            Text("$prefix${cat.name}")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCategoryDialog = false }) { Text("Close") } },
        )
    }

    if (showAccountDialog) {
        AlertDialog(
            onDismissRequest = { showAccountDialog = false },
            title = { Text("Filter by Accounts") },
            text = {
                Column {
                    uiState.accountsWithBalances.forEach { item ->
                        val acc = item.account
                        val chosen = acc.id in selectedAccountIds
                        FilterChip(
                            selected = chosen,
                            onClick = { if (chosen) selectedAccountIds.remove(acc.id) else selectedAccountIds.add(acc.id) },
                            label = { Text(acc.name) },
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedAccountIds.clear(); showAccountDialog = false }) { Text("Clear") }
            },
            confirmButton = { TextButton(onClick = { showAccountDialog = false }) { Text("Done") } },
        )
    }

    if (showTagDialog) {
        AlertDialog(
            onDismissRequest = { showTagDialog = false },
            title = { Text("Filter by Tag") },
            text = {
                Column {
                    TextButton(onClick = { selectedTagId = null; showTagDialog = false }) { Text("All Tags") }
                    uiState.tags.forEach { tag ->
                        TextButton(onClick = { selectedTagId = tag.id; showTagDialog = false }) { Text("#${tag.name}") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTagDialog = false }) { Text("Close") } },
        )
    }

    if (showAmountDialog) {
        AlertDialog(
            onDismissRequest = { showAmountDialog = false },
            title = { Text("Amount Range") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minAmountText,
                        onValueChange = { minAmountText = MoneyFormatter.sanitizeDecimalInput(it) },
                        label = { Text("Min (${uiState.formatConfig.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = maxAmountText,
                        onValueChange = { maxAmountText = MoneyFormatter.sanitizeDecimalInput(it) },
                        label = { Text("Max (${uiState.formatConfig.currencySymbol})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { minAmountText = ""; maxAmountText = ""; showAmountDialog = false }) { Text("Clear") }
            },
            confirmButton = { TextButton(onClick = { showAmountDialog = false }) { Text("Apply") } },
        )
    }

    if (showDateDialog) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showDateDialog = false },
            dismissButton = {
                TextButton(onClick = {
                    filterStartDate = null
                    filterEndDate = null
                    showDateDialog = false
                }) { Text("Clear") }
            },
            confirmButton = {
                TextButton(onClick = {
                    filterStartDate = state.selectedStartDateMillis?.let {
                        Instant.ofEpochMilli(it).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    filterEndDate = state.selectedEndDateMillis?.let {
                        Instant.ofEpochMilli(it).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    showDateDialog = false
                }) { Text("Apply") }
            },
        ) {
            DateRangePicker(state = state, modifier = Modifier.weight(1f))
        }
    }

    TransactionActionSheetHost(
        actionTarget = actionTarget,
        categoriesById = uiState.categoriesById,
        accountsById = uiState.accountsById,
        formatConfig = uiState.formatConfig,
        showTransactionTime = uiState.preferences.showTransactionTime,
        onDismissActionSheet = { actionTarget = null },
        onEdit = onEditTransaction,
        onConfirmDelete = deleteWithUndo,
    )
}

@Composable
private fun CalendarMonthView(
    month: YearMonth,
    selectedDay: LocalDate?,
    transactions: List<TransactionWithDetails>,
    uiState: AppUiState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onSelectTransaction: (TransactionWithDetails) -> Unit,
) {
    val zoneId = ZoneId.systemDefault()
    val byDate = remember(transactions, month) {
        transactions
            .filter { YearMonth.from(Instant.ofEpochMilli(it.transaction.timestampMillis).atZone(zoneId)) == month }
            .groupBy { Instant.ofEpochMilli(it.transaction.timestampMillis).atZone(zoneId).toLocalDate() }
    }
    val firstDayOffset = month.atDay(1).dayOfWeek.value - 1 // Monday = 0
    val daysInMonth = month.lengthOfMonth()
    val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
    val selectedEntries = selectedDay?.let { byDate[it].orEmpty() }.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onPrevMonth) { Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Previous month") }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = onNextMonth) { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Next month") }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { d ->
                Text(
                    text = d,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (row in 0 until (totalCells / 7)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (col in 0..6) {
                        val cellIdx = row * 7 + col
                        val dayNum = cellIdx - firstDayOffset + 1
                        if (dayNum in 1..daysInMonth) {
                            val date = month.atDay(dayNum)
                            val dayTx = byDate[date].orEmpty()
                            val dayFlow = if (dayTx.isNotEmpty()) ReportCalculator.computeCashFlow(dayTx) else null
                            val isSelected = selectedDay == date
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectDay(date) }
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val calSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(dayNum.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                    if (dayFlow != null && dayFlow.netExpenseMinor > 0L) {
                                        Text(
                                            text = "-${dayFlow.netExpenseMinor / 100L}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = calSemantic.expense,
                                            maxLines = 1,
                                        )
                                    } else if (dayFlow != null && dayFlow.totalIncomeMinor > 0L) {
                                        Text(
                                            text = "+${dayFlow.totalIncomeMinor / 100L}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = calSemantic.income,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedEntries.isEmpty()) {
                item {
                    Text(
                        text = "No entries on ${selectedDay?.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)) ?: "selected day"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                items(items = selectedEntries, key = { it.transaction.id }) { detail ->
                    TransactionRowCard(
                        detail = detail,
                        categoriesById = uiState.categoriesById,
                        accountsById = uiState.accountsById,
                        formatConfig = uiState.formatConfig,
                        showTransactionTime = uiState.preferences.showTransactionTime,
                        secondaryCurrencyCode = uiState.preferences.secondaryCurrencyCode,
                        secondaryCurrencyRate = uiState.secondaryCurrencyRate,
                        onClick = { onSelectTransaction(detail) },
                        onLongClick = { onSelectTransaction(detail) },
                    )
                }
            }
        }
    }
}
