package com.expensetracker.app.ui.screens.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.domain.finance.LoanCalculator
import com.expensetracker.app.domain.finance.LoanSummary
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val loanDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoansScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSaveLoan: (
        existingId: Long,
        kind: LoanKind,
        counterpartyName: String,
        principalMinor: Long,
        interestRateAnnualPct: Double?,
        monthlyPaymentMinor: Long?,
        dueDayOfMonth: Int?,
        dueEpochDay: Long?,
        startEpochDay: Long,
        note: String?,
        reminderEnabled: Boolean,
        onResult: (Result<LoanEntity>) -> Unit,
    ) -> Unit,
    onRecordPayment: (Long, Long, Long, Long, Long?, String?, (Result<Unit>) -> Unit) -> Unit,
    onToggleClosed: (Long, Boolean) -> Unit,
    onDeleteLoan: (Long) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var filterKind by remember { mutableStateOf<LoanKind?>(null) }
    var showFormDialog by remember { mutableStateOf(false) }
    var editingLoan by remember { mutableStateOf<LoanEntity?>(null) }
    var paymentTarget by remember { mutableStateOf<LoanSummary?>(null) }

    val openLoans = uiState.loanSummaries.filter { !it.loanWithPayments.loan.isClosed }
    val lentTotal = openLoans.filter { it.loanWithPayments.loan.kind == LoanKind.LEND }.sumOf { it.remainingPrincipalMinor }
    val owedTotal = openLoans.filter { it.loanWithPayments.loan.kind != LoanKind.LEND }.sumOf { it.remainingPrincipalMinor }

    val filtered = remember(uiState.loanSummaries, filterKind) {
        if (filterKind == null) uiState.loanSummaries else uiState.loanSummaries.filter { it.loanWithPayments.loan.kind == filterKind }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Lend, Borrow & Loans") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingLoan = null; showFormDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add loan") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "totals") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Owed to Me", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                MoneyFormatter.format(lentTotal, uiState.formatConfig),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = semantic.income,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("I Owe / Loans", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                MoneyFormatter.format(owedTotal, uiState.formatConfig),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = semantic.expense,
                            )
                        }
                    }
                }
            }

            item(key = "filters") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(selected = filterKind == null, onClick = { filterKind = null }, label = { Text("All") })
                    LoanKind.entries.forEach { k ->
                        FilterChip(selected = filterKind == k, onClick = { filterKind = k }, label = { Text(k.label) })
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "No entries yet. Tap + to track money lent to friends, borrowed amounts, or installment loans with interest.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(items = filtered, key = { it.loanWithPayments.loan.id }) { summary ->
                    val loan = summary.loanWithPayments.loan
                    val itemSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                    val accent = if (loan.kind == LoanKind.LEND) itemSemantic.income else itemSemantic.warning
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                editingLoan = loan
                                showFormDialog = true
                            },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = loan.counterpartyName + if (loan.isClosed) " (Closed)" else "",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = buildString {
                                            append(loan.kind.label)
                                            loan.interestRateAnnualPct?.let { append(" · ${it}% APR") }
                                            loan.dueDayOfMonth?.let { append(" · Due day $it") }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = MoneyFormatter.format(summary.remainingPrincipalMinor, uiState.formatConfig),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                    )
                                    Text(
                                        text = "of ${MoneyFormatter.format(loan.principalMinor, uiState.formatConfig)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            LinearProgressIndicator(
                                progress = { summary.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accent,
                            )

                            val metaText = buildString {
                                append("Paid ${MoneyFormatter.format(summary.totalPrincipalPaidMinor, uiState.formatConfig)} principal")
                                if (summary.totalInterestPaidMinor > 0L) {
                                    append(" + ${MoneyFormatter.format(summary.totalInterestPaidMinor, uiState.formatConfig)} interest")
                                }
                                summary.projectedPayoffDate?.takeIf { !loan.isClosed }?.let { d ->
                                    append(" · Payoff ${d.format(loanDateFmt)}")
                                }
                            }
                            Text(metaText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!loan.isClosed) {
                                    TextButton(onClick = { paymentTarget = summary }) { Text("+ Payment") }
                                }
                                TextButton(onClick = { onToggleClosed(loan.id, !loan.isClosed) }) {
                                    Text(if (loan.isClosed) "Reopen" else "Close")
                                }
                                IconButton(onClick = { onDeleteLoan(loan.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFormDialog) {
        LoanFormDialog(
            editing = editingLoan,
            currencySymbol = uiState.formatConfig.currencySymbol,
            onDismiss = { showFormDialog = false },
            onSave = { id, kind, name, principal, apr, monthly, dueDay, note, reminder ->
                onSaveLoan(id, kind, name, principal, apr, monthly, dueDay, null, editingLoan?.startEpochDay ?: LocalDate.now().toEpochDay(), note, reminder) { res ->
                    res.fold(
                        onSuccess = { showFormDialog = false },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Save failed") }
                        },
                    )
                }
            },
        )
    }

    val pTarget = paymentTarget
    if (pTarget != null) {
        LoanPaymentDialog(
            summary = pTarget,
            uiState = uiState,
            onDismiss = { paymentTarget = null },
            onRecord = { amount, principal, interest, accId, note ->
                onRecordPayment(pTarget.loanWithPayments.loan.id, amount, principal, interest, accId, note) { res ->
                    res.fold(
                        onSuccess = { paymentTarget = null },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Payment failed") }
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun LoanFormDialog(
    editing: LoanEntity?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (Long, LoanKind, String, Long, Double?, Long?, Int?, String?, Boolean) -> Unit,
) {
    var kind by remember(editing) { mutableStateOf(editing?.kind ?: LoanKind.LEND) }
    var nameText by remember(editing) { mutableStateOf(editing?.counterpartyName ?: "") }
    var principalText by remember(editing) {
        mutableStateOf(editing?.let { MoneyFormatter.minorToEditableInput(it.principalMinor) } ?: "")
    }
    var aprText by remember(editing) { mutableStateOf(editing?.interestRateAnnualPct?.toString().orEmpty()) }
    var monthlyText by remember(editing) {
        mutableStateOf(editing?.monthlyPaymentMinor?.let { MoneyFormatter.minorToEditableInput(it) }.orEmpty())
    }
    var dueDayText by remember(editing) { mutableStateOf(editing?.dueDayOfMonth?.toString().orEmpty()) }
    var noteText by remember(editing) { mutableStateOf(editing?.note.orEmpty()) }
    var reminder by remember(editing) { mutableStateOf(editing?.reminderEnabled ?: false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "New Loan / IOU" else "Edit Loan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LoanKind.entries.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
                    }
                }
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it; errorText = null },
                    label = { Text(if (kind == LoanKind.NAMED_LOAN) "Loan Name (e.g., Car Loan)" else "Person / Counterparty") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = principalText,
                    onValueChange = { principalText = MoneyFormatter.sanitizeDecimalInput(it); errorText = null },
                    label = { Text("Principal ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (kind == LoanKind.NAMED_LOAN || kind == LoanKind.BORROW) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = aprText,
                            onValueChange = { aprText = MoneyFormatter.sanitizeDecimalInput(it) },
                            label = { Text("APR %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = dueDayText,
                            onValueChange = { dueDayText = it.filter(Char::isDigit).take(2) },
                            label = { Text("Due Day") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = monthlyText,
                        onValueChange = { monthlyText = MoneyFormatter.sanitizeDecimalInput(it) },
                        label = { Text("Monthly Payment ($currencySymbol, optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Due-day reminder", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = reminder, onCheckedChange = { reminder = it })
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
                    val principal = MoneyFormatter.parseToMinorUnits(principalText)
                    if (nameText.trim().isEmpty()) {
                        errorText = "Enter a name"
                    } else if (principal == null || principal <= 0L) {
                        errorText = "Enter a valid principal"
                    } else {
                        onSave(
                            editing?.id ?: 0L,
                            kind,
                            nameText,
                            principal,
                            aprText.toDoubleOrNull(),
                            MoneyFormatter.parseToMinorUnits(monthlyText),
                            dueDayText.toIntOrNull()?.coerceIn(1, 28),
                            noteText.trim().ifBlank { null },
                            reminder,
                        )
                    }
                },
            ) { Text("Save") }
        },
    )
}

@Composable
private fun LoanPaymentDialog(
    summary: LoanSummary,
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onRecord: (Long, Long, Long, Long?, String?) -> Unit,
) {
    val loan = summary.loanWithPayments.loan
    val defaultPayMinor = loan.monthlyPaymentMinor ?: summary.remainingPrincipalMinor
    val initialSplit = LoanCalculator.suggestPaymentSplit(
        remainingPrincipalMinor = summary.remainingPrincipalMinor,
        paymentAmountMinor = defaultPayMinor,
        annualInterestRatePct = loan.interestRateAnnualPct,
    )
    var amountText by remember { mutableStateOf(MoneyFormatter.minorToEditableInput(defaultPayMinor)) }
    var interestText by remember { mutableStateOf(MoneyFormatter.minorToEditableInput(initialSplit.interestPortionMinor)) }
    var logToAccount by remember { mutableStateOf(true) }
    val activeAccounts = uiState.accountsWithBalances.map { it.account }.filter { !it.isArchived }
    var selectedAccountId by remember { mutableStateOf(activeAccounts.firstOrNull()?.id) }
    var noteText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedAmount = MoneyFormatter.parseToMinorUnits(amountText) ?: 0L
    val parsedInterest = MoneyFormatter.parseToMinorUnits(interestText, allowZero = true) ?: 0L
    val computedPrincipal = (parsedAmount - parsedInterest).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment · ${loan.counterpartyName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        amountText = MoneyFormatter.sanitizeDecimalInput(raw)
                        val amt = MoneyFormatter.parseToMinorUnits(amountText) ?: 0L
                        val sug = LoanCalculator.suggestPaymentSplit(summary.remainingPrincipalMinor, amt, loan.interestRateAnnualPct)
                        interestText = MoneyFormatter.minorToEditableInput(sug.interestPortionMinor)
                        errorText = null
                    },
                    label = { Text("Payment Amount (${uiState.formatConfig.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if ((loan.interestRateAnnualPct ?: 0.0) > 0.0 || loan.kind == LoanKind.NAMED_LOAN) {
                    OutlinedTextField(
                        value = interestText,
                        onValueChange = { interestText = MoneyFormatter.sanitizeDecimalInput(it); errorText = null },
                        label = { Text("Interest Portion (${uiState.formatConfig.currencySymbol})") },
                        supportingText = {
                            Text("Principal portion: ${MoneyFormatter.format(computedPrincipal, uiState.formatConfig, forceVisible = true)}")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Also log as transaction", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = logToAccount, onCheckedChange = { logToAccount = it })
                }
                if (logToAccount) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = selectedAccountId == acc.id,
                                onClick = { selectedAccountId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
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
                    if (parsedAmount <= 0L) {
                        errorText = "Enter a valid payment amount"
                    } else if (parsedInterest > parsedAmount) {
                        errorText = "Interest cannot exceed payment amount"
                    } else {
                        onRecord(
                            parsedAmount,
                            computedPrincipal,
                            parsedInterest,
                            if (logToAccount) selectedAccountId else null,
                            noteText.trim().ifBlank { null },
                        )
                    }
                },
            ) { Text("Record") }
        },
    )
}
