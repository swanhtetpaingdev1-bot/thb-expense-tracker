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
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.MoneyBucket
import com.expensetracker.app.domain.finance.BudgetCalculator
import com.expensetracker.app.domain.finance.BudgetStatus
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onSaveBudget: (
        existingId: Long,
        name: String,
        categoryId: Long?,
        subCategoryId: Long?,
        periodType: BudgetPeriodType,
        limitMinor: Long,
        monthlyOverrides: Map<String, Long>,
        rolloverEnabled: Boolean,
        startDayOfMonth: Int,
        onResult: (Result<BudgetEntity>) -> Unit,
    ) -> Unit,
    onDeleteBudget: (Long, (Result<Unit>) -> Unit) -> Unit,
    onSetMoneyPlanSplit: (Int, Int, Int) -> Unit,
    onSetCategoryBucket: (Long, MoneyBucket) -> Unit,
    onSetSafeToSpendEnabled: (Boolean) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showBudgetDialog by remember { mutableStateOf(false) }
    var editingBudget by remember { mutableStateOf<BudgetEntity?>(null) }
    var showSplitDialog by remember { mutableStateOf(false) }

    val activeBudgets = uiState.budgetStatuses.filter { !it.budget.isArchived }
    val expenseParents = uiState.categories.filter {
        it.type == CategoryType.EXPENSE && it.parentCategoryId == null && !it.isArchived
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Budgets & Money Plan") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editingBudget = null; showBudgetDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add budget") }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Money Plan 50/30/20 + Safe-to-spend Card
            uiState.moneyPlanSummary?.let { plan ->
                item(key = "money_plan") {
                    val prefs = uiState.preferences.moneyPlan
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Money Plan (${prefs.needsPct}/${prefs.wantsPct}/${prefs.savingsPct})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                TextButton(onClick = { showSplitDialog = true }) { Text("Edit Split") }
                            }
                            Text(
                                text = "Safe to spend today: ${MoneyFormatter.format(plan.dailySafeToSpendMinor, uiState.formatConfig)} (${plan.daysRemainingInMonth}d left)",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (plan.upcomingBillsAndLoansMinor > 0L) {
                                Text(
                                    text = "Reserves ${MoneyFormatter.format(plan.upcomingBillsAndLoansMinor, uiState.formatConfig)} for upcoming bills & loans",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            plan.bucketRows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${row.bucket.label} (Target ${row.targetPct}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "${MoneyFormatter.format(row.actualMinor, uiState.formatConfig)} (${row.actualPctOfIncome}%)",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Show Safe-to-Spend on Home", style = MaterialTheme.typography.bodySmall)
                                Switch(
                                    checked = prefs.safeToSpendEnabled,
                                    onCheckedChange = onSetSafeToSpendEnabled,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "budgets_header") {
                Text(
                    text = "Active Budgets (${activeBudgets.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (activeBudgets.isEmpty()) {
                item(key = "empty_budgets") {
                    Text(
                        text = "No budgets yet. Tap + to create an overall or category budget with rollover and 80%/100% alerts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(items = activeBudgets, key = { it.budget.id }) { status ->
                    BudgetStatusCard(
                        status = status,
                        uiState = uiState,
                        onEdit = {
                            editingBudget = status.budget
                            showBudgetDialog = true
                        },
                        onDelete = {
                            onDeleteBudget(status.budget.id) { res ->
                                res.onFailure { err ->
                                    scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Delete failed") }
                                }
                            }
                        },
                    )
                }
            }

            // Category -> Needs/Wants Bucket Mapping
            item(key = "bucket_mapping") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Category Buckets (Needs vs Wants)", style = MaterialTheme.typography.titleSmall)
                        expenseParents.forEach { cat ->
                            val currentBucket = uiState.preferences.moneyPlan.categoryBucketMap[cat.id] ?: MoneyBucket.WANTS
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(cat.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(MoneyBucket.NEEDS, MoneyBucket.WANTS).forEach { b ->
                                        FilterChip(
                                            selected = currentBucket == b,
                                            onClick = { onSetCategoryBucket(cat.id, b) },
                                            label = { Text(b.label) },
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

    if (showBudgetDialog) {
        BudgetFormDialog(
            editing = editingBudget,
            uiState = uiState,
            onDismiss = { showBudgetDialog = false },
            onSave = { id, name, catId, subId, period, limit, overrides, rollover, startDay ->
                onSaveBudget(id, name, catId, subId, period, limit, overrides, rollover, startDay) { res ->
                    res.fold(
                        onSuccess = { showBudgetDialog = false },
                        onFailure = { err ->
                            scope.launch { snackbarHostState.showSnackbar(err.localizedMessage ?: "Save failed") }
                        },
                    )
                }
            },
        )
    }

    if (showSplitDialog) {
        MoneyPlanSplitDialog(
            needs = uiState.preferences.moneyPlan.needsPct,
            wants = uiState.preferences.moneyPlan.wantsPct,
            savings = uiState.preferences.moneyPlan.savingsPct,
            onDismiss = { showSplitDialog = false },
            onSave = { n, w, s ->
                onSetMoneyPlanSplit(n, w, s)
                showSplitDialog = false
            },
        )
    }
}

@Composable
private fun BudgetStatusCard(
    status: BudgetStatus,
    uiState: AppUiState,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
    val barColor = when {
        status.percentUsed >= 100 -> semantic.expense
        status.percentUsed >= 80 -> semantic.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val scopeLabel = status.budget.categoryId?.let { id ->
        val cat = uiState.categoriesById[id]?.name ?: "Category"
        val sub = status.budget.subCategoryId?.let { sId -> uiState.categoriesById[sId]?.name }
        if (sub != null) "$cat › $sub" else cat
    } ?: "Overall Spending"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(status.budget.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "$scopeLabel · ${status.budget.periodType.label} (${status.window.label})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete budget", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(
                progress = { status.utilizationRatio.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = barColor,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "${MoneyFormatter.format(status.spentMinor, uiState.formatConfig)} / ${MoneyFormatter.format(status.effectiveLimitMinor, uiState.formatConfig)} (${status.percentUsed}%)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = if (status.remainingMinor >= 0L) {
                        "${MoneyFormatter.format(status.remainingMinor, uiState.formatConfig)} left"
                    } else {
                        "Over by ${MoneyFormatter.format(-status.remainingMinor, uiState.formatConfig)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = barColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (status.budget.rolloverEnabled) {
                val sign = if (status.rolloverDeltaMinor >= 0L) "+" else ""
                Text(
                    text = "Rollover enabled ($sign${MoneyFormatter.format(status.rolloverDeltaMinor, uiState.formatConfig)} carried from prior periods)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun BudgetFormDialog(
    editing: BudgetEntity?,
    uiState: AppUiState,
    onDismiss: () -> Unit,
    onSave: (Long, String, Long?, Long?, BudgetPeriodType, Long, Map<String, Long>, Boolean, Int) -> Unit,
) {
    val currentYm = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)) }
    val existingOverrides = remember(editing) { BudgetCalculator.parseMonthlyOverrides(editing?.monthlyOverridesJson) }

    var nameText by remember(editing) { mutableStateOf(editing?.name ?: "") }
    var selectedCategoryId by remember(editing) { mutableStateOf(editing?.categoryId) }
    var selectedSubCategoryId by remember(editing) { mutableStateOf(editing?.subCategoryId) }
    var periodType by remember(editing) { mutableStateOf(editing?.periodType ?: BudgetPeriodType.MONTHLY) }
    var limitText by remember(editing) {
        mutableStateOf(editing?.let { MoneyFormatter.minorToEditableInput(it.limitMinor) } ?: "")
    }
    var overrideText by remember(editing) {
        mutableStateOf(existingOverrides[currentYm]?.let { MoneyFormatter.minorToEditableInput(it) } ?: "")
    }
    var rollover by remember(editing) { mutableStateOf(editing?.rolloverEnabled ?: false) }
    var startDayText by remember(editing) { mutableStateOf((editing?.startDayOfMonth ?: 1).toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val expenseParents = uiState.categories.filter {
        it.type == CategoryType.EXPENSE && it.parentCategoryId == null && !it.isArchived
    }
    val subCats = selectedCategoryId?.let { pid ->
        uiState.categories.filter { it.parentCategoryId == pid && !it.isArchived }
    }.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "New Budget" else "Edit Budget") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it; errorText = null },
                    label = { Text("Budget Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { limitText = MoneyFormatter.sanitizeDecimalInput(it); errorText = null },
                    label = { Text("Limit (${uiState.formatConfig.currencySymbol})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Period", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BudgetPeriodType.entries.forEach { pt ->
                        FilterChip(selected = periodType == pt, onClick = { periodType = pt }, label = { Text(pt.label) })
                    }
                }

                if (periodType == BudgetPeriodType.MONTHLY) {
                    OutlinedTextField(
                        value = startDayText,
                        onValueChange = { startDayText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Start Day of Month (1–28)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = overrideText,
                        onValueChange = { overrideText = MoneyFormatter.sanitizeDecimalInput(it) },
                        label = { Text("Custom Limit for $currentYm (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text("Category Scope", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null; selectedSubCategoryId = null },
                        label = { Text("Overall") },
                    )
                    expenseParents.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = {
                                selectedCategoryId = cat.id
                                selectedSubCategoryId = null
                                if (nameText.isBlank()) nameText = cat.name
                            },
                            label = { Text(cat.name) },
                        )
                    }
                }

                if (subCats.isNotEmpty()) {
                    Text("Sub-category (optional)", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectedSubCategoryId == null,
                            onClick = { selectedSubCategoryId = null },
                            label = { Text("All") },
                        )
                        subCats.forEach { sub ->
                            FilterChip(
                                selected = selectedSubCategoryId == sub.id,
                                onClick = { selectedSubCategoryId = sub.id },
                                label = { Text(sub.name) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable Rollover", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Carry unused balance & overspend into next period",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = rollover, onCheckedChange = { rollover = it })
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
                    val limitMinor = MoneyFormatter.parseToMinorUnits(limitText)
                    if (nameText.trim().isEmpty()) {
                        errorText = "Enter a budget name"
                    } else if (limitMinor == null || limitMinor <= 0L) {
                        errorText = "Enter a valid limit greater than 0"
                    } else {
                        val updatedOverrides = existingOverrides.toMutableMap()
                        val customMinor = MoneyFormatter.parseToMinorUnits(overrideText)
                        if (customMinor != null && customMinor > 0L) {
                            updatedOverrides[currentYm] = customMinor
                        } else {
                            updatedOverrides.remove(currentYm)
                        }
                        val startDay = (startDayText.toIntOrNull() ?: 1).coerceIn(1, 28)
                        onSave(
                            editing?.id ?: 0L,
                            nameText,
                            selectedCategoryId,
                            selectedSubCategoryId,
                            periodType,
                            limitMinor,
                            updatedOverrides,
                            rollover,
                            startDay,
                        )
                    }
                },
            ) { Text("Save") }
        },
    )
}

@Composable
private fun MoneyPlanSplitDialog(
    needs: Int,
    wants: Int,
    savings: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int, Int) -> Unit,
) {
    var nText by remember { mutableStateOf(needs.toString()) }
    var wText by remember { mutableStateOf(wants.toString()) }
    var sText by remember { mutableStateOf(savings.toString()) }
    val sum = (nText.toIntOrNull() ?: 0) + (wText.toIntOrNull() ?: 0) + (sText.toIntOrNull() ?: 0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit 50/30/20 Split") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nText,
                    onValueChange = { nText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Needs (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = wText,
                    onValueChange = { wText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Wants (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = sText,
                    onValueChange = { sText = it.filter(Char::isDigit).take(3) },
                    label = { Text("Savings (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
                Text(
                    text = "Total: $sum% (must equal 100%)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sum == 100) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                enabled = sum == 100,
                onClick = { onSave(nText.toInt(), wText.toInt(), sText.toInt()) },
            ) { Text("Save") }
        },
    )
}
