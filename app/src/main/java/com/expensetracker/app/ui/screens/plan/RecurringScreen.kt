package com.expensetracker.app.ui.screens.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.RecurringScheduleCalculator
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val recurringDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSaveRule: (
        existingId: Long,
        type: TransactionType,
        amountMinor: Long,
        accountId: Long,
        toAccountId: Long?,
        categoryId: Long?,
        subCategoryId: Long?,
        payeeName: String?,
        note: String?,
        frequency: RecurringFrequency,
        intervalCount: Int,
        nextDueEpochDay: Long,
        endEpochDay: Long?,
        isSubscription: Boolean,
        reminderDaysBefore: Int,
        isPaused: Boolean,
        autoLog: Boolean,
        backfillPastOccurrences: Boolean,
        onResult: (Result<RecurringRuleEntity>) -> Unit,
    ) -> Unit,
    onTogglePaused: (Long, Boolean) -> Unit,
    onBackfillRule: (Long, Long, (Result<Int>) -> Unit) -> Unit,
    onDeleteRule: (Long) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) } // 0 = All Recurring, 1 = Subscriptions
    var showFormDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRuleEntity?>(null) }
    var backfillTarget by remember { mutableStateOf<RecurringRuleEntity?>(null) }

    val displayedRules = remember(uiState.recurringRules, tabIndex) {
        if (tabIndex == 1) uiState.recurringRules.filter { it.isSubscription } else uiState.recurringRules
    }
    val subs = uiState.subscriptionSummary

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Recurring & Subscriptions") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingRule = null; showFormDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add recurring rule") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "tabs") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = tabIndex == 0,
                        onClick = { tabIndex = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("All (${uiState.recurringRules.size})") }
                    SegmentedButton(
                        selected = tabIndex == 1,
                        onClick = { tabIndex = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("Subscriptions (${subs.activeCount})") }
                }
            }

            if (tabIndex == 1 || subs.activeCount > 0) {
                item(key = "sub_summary") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("Monthly Subscriptions", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    MoneyFormatter.format(subs.normalizedMonthlyMinor, uiState.formatConfig),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Yearly Total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    MoneyFormatter.format(subs.normalizedYearlyMinor, uiState.formatConfig),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            if (displayedRules.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = if (tabIndex == 1) {
                            "No subscriptions yet. Tap + and turn on Subscription to track renewals and monthly cost."
                        } else {
                            "No recurring rules yet. Tap + to automate rent, salary, bills, or transfers."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(items = displayedRules, key = { it.id }) { rule ->
                    val title = rule.payeeName?.takeIf { it.isNotBlank() }
                        ?: rule.note?.takeIf { it.isNotBlank() }
                        ?: rule.categoryId?.let { uiState.categoriesById[it]?.name }
                        ?: rule.type.label
                    val cadence = RecurringScheduleCalculator.describeCadence(rule.frequency, rule.intervalCount)
                    val nextDueText = LocalDate.ofEpochDay(rule.nextDueEpochDay).format(recurringDateFmt)
                    val accName = uiState.accountsById[rule.accountId]?.name.orEmpty()

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                editingRule = rule
                                showFormDialog = true
                            },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title + if (rule.isPaused) " (Paused)" else "",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "$cadence · Next: $nextDueText · $accName",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = MoneyFormatter.format(rule.amountMinor, uiState.formatConfig),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = buildString {
                                        append(if (rule.autoLog) "Auto-log" else "Manual")
                                        if (rule.isSubscription) append(" · Subscription")
                                        if (rule.reminderDaysBefore > 0) append(" · Remind ${rule.reminderDaysBefore}d before")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { backfillTarget = rule }) { Text("Back-fill") }
                                    TextButton(onClick = { onTogglePaused(rule.id, !rule.isPaused) }) {
                                        Text(if (rule.isPaused) "Resume" else "Pause")
                                    }
                                    IconButton(onClick = { onDeleteRule(rule.id) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFormDialog) {
        RecurringRuleDialog(
            editing = editingRule,
            defaultSubscription = tabIndex == 1,
            uiState = uiState,
            onDismiss = { showFormDialog = false },
            onSave = { id, type, amount, accId, toAccId, catId, subId, payee, note, freq, interval, nextDue, endDay, isSub, remDays, paused, autoLog, backfill ->
                onSaveRule(id, type, amount, accId, toAccId, catId, subId, payee, note, freq, interval, nextDue, endDay, isSub, remDays, paused, autoLog, backfill) { res ->
                    res.fold(
                        onSuccess = {
                            showFormDialog = false
                            if (backfill) {
                                scope.launch { snackbarHostState.showSnackbar("Rule saved & past occurrences back-filled") }
                            }
                        },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Save failed") }
                        },
                    )
                }
            },
        )
    }

    val bfRule = backfillTarget
    if (bfRule != null) {
        val defaultStart = LocalDate.now().minusMonths(2)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = defaultStart.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { backfillTarget = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ms = pickerState.selectedDateMillis
                        backfillTarget = null
                        if (ms != null) {
                            val startDay = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate().toEpochDay()
                            onBackfillRule(bfRule.id, startDay) { res ->
                                res.fold(
                                    onSuccess = { n ->
                                        scope.launch { snackbarHostState.showSnackbar("Back-filled $n past transaction(s)") }
                                    },
                                    onFailure = { err ->
                                        scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Back-fill failed") }
                                    },
                                )
                            }
                        }
                    },
                ) { Text("Back-fill to Today") }
            },
            dismissButton = { TextButton(onClick = { backfillTarget = null }) { Text("Cancel") } },
        ) {
            DatePicker(
                state = pickerState,
                title = { Text("Select Back-fill Start Date", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecurringRuleDialog(
    editing: RecurringRuleEntity?,
    defaultSubscription: Boolean,
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onSave: (
        Long, TransactionType, Long, Long, Long?, Long?, Long?, String?, String?,
        RecurringFrequency, Int, Long, Long?, Boolean, Int, Boolean, Boolean, Boolean,
    ) -> Unit,
) {
    val activeAccounts = uiState.accountsWithBalances.map { it.account }.filter { !it.isArchived }
    var type by remember(editing) { mutableStateOf(editing?.type ?: TransactionType.EXPENSE) }
    var amountText by remember(editing) {
        mutableStateOf(editing?.let { MoneyFormatter.minorToEditableInput(it.amountMinor) } ?: "")
    }
    var accountId by remember(editing) {
        mutableStateOf(editing?.accountId ?: activeAccounts.firstOrNull()?.id ?: SeedDefaults.CASH_ACCOUNT_ID)
    }
    var toAccountId by remember(editing) {
        mutableStateOf(editing?.toAccountId ?: activeAccounts.firstOrNull { it.id != accountId }?.id)
    }
    val desiredCatType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
    val parentCats = uiState.categories.filter { it.type == desiredCatType && it.parentCategoryId == null && !it.isArchived }
    var categoryId by remember(editing, desiredCatType) {
        mutableStateOf(editing?.categoryId ?: parentCats.firstOrNull()?.id)
    }
    var payeeText by remember(editing) { mutableStateOf(editing?.payeeName.orEmpty()) }
    var noteText by remember(editing) { mutableStateOf(editing?.note.orEmpty()) }
    var frequency by remember(editing) { mutableStateOf(editing?.frequency ?: RecurringFrequency.MONTHLY) }
    var intervalText by remember(editing) { mutableStateOf((editing?.intervalCount ?: 1).toString()) }
    var nextDueDate by remember(editing) {
        mutableStateOf(editing?.let { LocalDate.ofEpochDay(it.nextDueEpochDay) } ?: LocalDate.now())
    }
    var isSubscription by remember(editing) { mutableStateOf(editing?.isSubscription ?: defaultSubscription) }
    var autoLog by remember(editing) { mutableStateOf(editing?.autoLog ?: true) }
    var reminderDaysText by remember(editing) { mutableStateOf((editing?.reminderDaysBefore ?: 1).toString()) }
    var backfill by remember(editing) { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "New Recurring Rule" else "Edit Recurring Rule") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER).forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = payeeText,
                    onValueChange = { payeeText = it },
                    label = { Text("Title / Payee (e.g., Rent, Netflix)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = MoneyFormatter.sanitizeDecimalInput(it); errorText = null },
                    label = { Text("Amount (${uiState.formatConfig.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(if (type == TransactionType.TRANSFER) "From Account" else "Account", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    activeAccounts.forEach { acc ->
                        FilterChip(selected = accountId == acc.id, onClick = { accountId = acc.id }, label = { Text(acc.name) })
                    }
                }
                if (type == TransactionType.TRANSFER) {
                    Text("To Account", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        activeAccounts.filter { it.id != accountId }.forEach { acc ->
                            FilterChip(selected = toAccountId == acc.id, onClick = { toAccountId = acc.id }, label = { Text(acc.name) })
                        }
                    }
                } else {
                    Text("Category", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        parentCats.forEach { cat ->
                            FilterChip(selected = categoryId == cat.id, onClick = { categoryId = cat.id }, label = { Text(cat.name) })
                        }
                    }
                }
                Text("Frequency", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RecurringFrequency.entries.forEach { f ->
                        FilterChip(selected = frequency == f, onClick = { frequency = f }, label = { Text(f.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Every N") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = reminderDaysText,
                        onValueChange = { reminderDaysText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Remind (days)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Start / Next Due: ${nextDueDate.format(recurringDateFmt)}")
                }
                if (type == TransactionType.EXPENSE) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Track as Subscription", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isSubscription, onCheckedChange = { isSubscription = it })
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-log when due", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = autoLog, onCheckedChange = { autoLog = it })
                }
                if (editing == null && !nextDueDate.isAfter(LocalDate.now())) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Back-fill past occurrences to today", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = backfill, onCheckedChange = { backfill = it })
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorText != null) {
                    Text(errorText.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    val amt = MoneyFormatter.parseToMinorUnits(amountText)
                    if (amt == null || amt <= 0L) {
                        errorText = "Enter a valid amount"
                    } else {
                        onSave(
                            editing?.id ?: 0L,
                            type,
                            amt,
                            accountId,
                            if (type == TransactionType.TRANSFER) toAccountId else null,
                            if (type == TransactionType.TRANSFER) null else categoryId,
                            null,
                            payeeText.trim().ifBlank { null },
                            noteText.trim().ifBlank { null },
                            frequency,
                            (intervalText.toIntOrNull() ?: 1).coerceAtLeast(1),
                            nextDueDate.toEpochDay(),
                            editing?.endEpochDay,
                            isSubscription && type == TransactionType.EXPENSE,
                            (reminderDaysText.toIntOrNull() ?: 0).coerceIn(0, 14),
                            editing?.isPaused ?: false,
                            autoLog,
                            backfill,
                        )
                    }
                },
            ) { Text("Save") }
        },
    )

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = nextDueDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { ms ->
                            nextDueDate = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                        }
                        showDatePicker = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }
}
