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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val goalDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsGoalsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSaveGoal: (Long, String, Long, Long?, Long?, String, String, (Result<SavingsGoalEntity>) -> Unit) -> Unit,
    onAddContribution: (Long, Long, String?, (Result<Unit>) -> Unit) -> Unit,
    onMoveGoal: (Long, Boolean) -> Unit,
    onDeleteGoal: (Long) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showGoalDialog by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var contributingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }

    val activeGoals = uiState.savingsGoals
        .filter { !it.goal.isArchived }
        .sortedWith(compareBy<com.expensetracker.app.data.local.entity.SavingsGoalWithContributions> { it.goal.sortOrder }.thenBy { it.goal.id })

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Savings Goals") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingGoal = null; showGoalDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add savings goal") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (activeGoals.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "No savings goals yet. Tap + to create an Emergency Fund, Vacation, or gadget goal and track deposits.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                itemsIndexed(items = activeGoals, key = { _, g -> g.goal.id }) { idx, wrapper ->
                    val goal = wrapper.goal
                    val accent = CategoryVisuals.parseColorHex(goal.colorHex)
                    val progress = if (goal.targetMinor > 0L) {
                        (goal.savedMinor.toFloat() / goal.targetMinor.toFloat()).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val pct = (progress * 100f).toInt()
                    val remaining = (goal.targetMinor - goal.savedMinor).coerceAtLeast(0L)
                    val paceNote = goal.targetEpochDay?.let { targetDay ->
                        val targetDate = LocalDate.ofEpochDay(targetDay)
                        val monthsLeft = ChronoUnit.MONTHS.between(LocalDate.now(), targetDate).coerceAtLeast(1L)
                        val neededPerMonth = if (remaining > 0L) {
                            BigDecimal.valueOf(remaining)
                                .divide(BigDecimal.valueOf(monthsLeft), 0, RoundingMode.CEILING)
                                .longValueExact()
                        } else {
                            0L
                        }
                        "Target ${targetDate.format(goalDateFmt)}" +
                            if (remaining > 0L) " · Need ${MoneyFormatter.format(neededPerMonth, uiState.formatConfig)}/mo" else " · Reached!"
                    }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                editingGoal = goal
                                showGoalDialog = true
                            },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(goal.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${MoneyFormatter.format(goal.savedMinor, uiState.formatConfig)} of ${MoneyFormatter.format(goal.targetMinor, uiState.formatConfig)} ($pct%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { onMoveGoal(goal.id, true) }, enabled = idx > 0, modifier = Modifier.size(32.dp)) {
                                    Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onMoveGoal(goal.id, false) }, enabled = idx < activeGoals.lastIndex, modifier = Modifier.size(32.dp)) {
                                    Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteGoal(goal.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }

                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = accent,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = paceNote ?: "${wrapper.contributions.size} contribution(s)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { contributingGoal = goal }) {
                                    Text("+ Deposit / Withdraw")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showGoalDialog) {
        GoalFormDialog(
            editing = editingGoal,
            uiState = uiState,
            onDismiss = { showGoalDialog = false },
            onSave = { id, name, target, targetDay, linkedAccId, colorHex ->
                onSaveGoal(id, name, target, targetDay, linkedAccId, colorHex, "goal") { res ->
                    res.fold(
                        onSuccess = { showGoalDialog = false },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Save failed") }
                        },
                    )
                }
            },
        )
    }

    val cGoal = contributingGoal
    if (cGoal != null) {
        GoalContributionDialog(
            goal = cGoal,
            currencySymbol = uiState.formatConfig.currencySymbol,
            onDismiss = { contributingGoal = null },
            onSubmit = { deltaMinor, note ->
                onAddContribution(cGoal.id, deltaMinor, note) { res ->
                    res.fold(
                        onSuccess = { contributingGoal = null },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Failed") }
                        },
                    )
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalFormDialog(
    editing: SavingsGoalEntity?,
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onSave: (Long, String, Long, Long?, Long?, String) -> Unit,
) {
    var nameText by remember(editing) { mutableStateOf(editing?.name ?: "") }
    var targetText by remember(editing) {
        mutableStateOf(editing?.let { MoneyFormatter.minorToEditableInput(it.targetMinor) } ?: "")
    }
    var targetDate by remember(editing) {
        mutableStateOf(editing?.targetEpochDay?.let { LocalDate.ofEpochDay(it) })
    }
    var linkedAccountId by remember(editing) { mutableStateOf(editing?.linkedAccountId) }
    val colorHex = editing?.colorHex ?: "#16A34A"
    var showDatePicker by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val activeAccounts = uiState.accountsWithBalances.map { it.account }.filter { !it.isArchived }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "New Savings Goal" else "Edit Goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it; errorText = null },
                    label = { Text("Goal Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = MoneyFormatter.sanitizeDecimalInput(it); errorText = null },
                    label = { Text("Target Amount (${uiState.formatConfig.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(targetDate?.let { "Target Date: ${it.format(goalDateFmt)}" } ?: "Set Target Date (optional)")
                }
                Text("Linked Account / Pot (optional)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(selected = linkedAccountId == null, onClick = { linkedAccountId = null }, label = { Text("None") })
                    activeAccounts.forEach { acc ->
                        FilterChip(
                            selected = linkedAccountId == acc.id,
                            onClick = { linkedAccountId = acc.id },
                            label = { Text(acc.name) },
                        )
                    }
                }
                if (errorText != null) {
                    Text(errorText.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    val targetMinor = MoneyFormatter.parseToMinorUnits(targetText)
                    if (nameText.trim().isEmpty()) {
                        errorText = "Enter a goal name"
                    } else if (targetMinor == null || targetMinor <= 0L) {
                        errorText = "Enter a valid target amount"
                    } else {
                        onSave(
                            editing?.id ?: 0L,
                            nameText,
                            targetMinor,
                            targetDate?.toEpochDay(),
                            linkedAccountId,
                            colorHex,
                        )
                    }
                },
            ) { Text("Save") }
        },
    )

    if (showDatePicker) {
        val initial = (targetDate ?: LocalDate.now().plusMonths(6)).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { ms ->
                            targetDate = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                        }
                        showDatePicker = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { targetDate = null; showDatePicker = false }) { Text("Clear") } },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun GoalContributionDialog(
    goal: SavingsGoalEntity,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSubmit: (Long, String?) -> Unit,
) {
    var isWithdraw by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(goal.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isWithdraw, onClick = { isWithdraw = false }, label = { Text("Deposit (+)") })
                    FilterChip(selected = isWithdraw, onClick = { isWithdraw = true }, label = { Text("Withdraw (-)") })
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = MoneyFormatter.sanitizeDecimalInput(it); errorText = null },
                    label = { Text("Amount ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                        onSubmit(if (isWithdraw) -amt else amt, noteText.trim().ifBlank { null })
                    }
                },
            ) { Text(if (isWithdraw) "Withdraw" else "Deposit") }
        },
    )
}
