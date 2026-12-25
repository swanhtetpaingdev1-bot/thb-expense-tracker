package com.expensetracker.app.ui.screens.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.InvestmentKind
import com.expensetracker.app.domain.finance.FiCalculator
import com.expensetracker.app.domain.finance.FiProjectionInput
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.AppUiState
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FiNetWorthScreen(
    uiState: AppUiState,
    onBack: () -> Unit,
    onOpenFxRates: () -> Unit,
    onSetIncludeLoans: (Boolean) -> Unit,
    onSaveFiAssumptions: (Double, Double, Int?, Int?) -> Unit,
    onSaveHolding: (Long, String, InvestmentKind, Double, Long, Long, String, (Result<Long>) -> Unit) -> Unit,
    onDeleteHolding: (Long) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val nw = uiState.netWorthSummary
    val avg = uiState.trailingMonthlyAverages
    val prefs = uiState.preferences
    val fmt = uiState.formatConfig

    var monthlyExpenseText by remember(avg.avgMonthlyExpenseMinor) {
        mutableStateOf(
            if (avg.avgMonthlyExpenseMinor > 0L) MoneyFormatter.minorToEditableInput(avg.avgMonthlyExpenseMinor) else "25000",
        )
    }
    var monthlySavingsText by remember(avg.avgMonthlySavingsMinor) {
        mutableStateOf(
            if (avg.avgMonthlySavingsMinor != 0L) MoneyFormatter.minorToEditableInput(avg.avgMonthlySavingsMinor) else "15000",
        )
    }
    var returnPctText by remember(prefs.fiExpectedReturnPct) {
        mutableStateOf(BigDecimal.valueOf(prefs.fiExpectedReturnPct).stripTrailingZeros().toPlainString())
    }
    var swrPctText by remember(prefs.fiSafeWithdrawalRatePct) {
        mutableStateOf(BigDecimal.valueOf(prefs.fiSafeWithdrawalRatePct).stripTrailingZeros().toPlainString())
    }
    var currentAgeText by remember(prefs.fiCurrentAge) { mutableStateOf(prefs.fiCurrentAge?.toString().orEmpty()) }
    var targetAgeText by remember(prefs.fiTargetAge) { mutableStateOf(prefs.fiTargetAge?.toString().orEmpty()) }

    var editingHolding by remember { mutableStateOf<InvestmentHoldingEntity?>(null) }
    var showHoldingDialog by remember { mutableStateOf(false) }

    val monthlyExpMinor = MoneyFormatter.parseToMinorUnits(monthlyExpenseText, allowZero = true) ?: 0L
    val monthlySavMinor = MoneyFormatter.parseToMinorUnits(monthlySavingsText, allowZero = true, allowNegative = true) ?: 0L
    val returnPct = returnPctText.toDoubleOrNull() ?: 7.0
    val swrPct = swrPctText.toDoubleOrNull() ?: 4.0
    val curAge = currentAgeText.toIntOrNull()?.takeIf { it in 1..120 }
    val tgtAge = targetAgeText.toIntOrNull()?.takeIf { it in 1..120 }

    val fi = remember(nw.totalNetWorthMinor, monthlyExpMinor, monthlySavMinor, returnPct, swrPct, curAge, tgtAge) {
        FiCalculator.projectFi(
            FiProjectionInput(
                currentNetWorthMinor = nw.totalNetWorthMinor,
                monthlyExpensesMinor = monthlyExpMinor,
                monthlySavingsMinor = monthlySavMinor,
                expectedAnnualReturnPct = returnPct,
                safeWithdrawalRatePct = swrPct,
                currentAge = curAge,
                targetFiAge = tgtAge,
            ),
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Path to FI & Net Worth", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingHolding = null
                    showHoldingDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, contentDescription = "Add holding") }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "disclaimer") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Illustrative offline estimates based on your inputs — not financial advice.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // 1. Net Worth Summary Card
            item(key = "net_worth") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Estimated Net Worth",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                        Text(
                            text = MoneyFormatter.format(nw.totalNetWorthMinor, fmt),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f))
                        NetWorthRow("Accounts & Pots", MoneyFormatter.format(nw.accountsTotalMinor, fmt))
                        NetWorthRow("Investments & Assets", MoneyFormatter.format(nw.holdingsTotalPrimaryMinor, fmt))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Include Loans (+Lend − Borrow)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "${MoneyFormatter.format(nw.lentRemainingMinor, fmt)} − ${MoneyFormatter.format(nw.borrowedRemainingMinor, fmt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                                )
                            }
                            Switch(checked = nw.loansIncluded, onCheckedChange = onSetIncludeLoans)
                        }

                        if (nw.missingFxCurrencies.isNotEmpty()) {
                            val fxSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = fxSemantic.warningContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Missing FX rate for: ${nw.missingFxCurrencies.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fxSemantic.onWarningContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onOpenFxRates) { Text("Set Rate") }
                                }
                            }
                        }
                    }
                }
            }

            // 2. FI Calculator Card
            item(key = "fi_calc") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Path to FI Projection", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            TextButton(
                                onClick = {
                                    if (avg.monthsSampled > 0) {
                                        monthlyExpenseText = MoneyFormatter.minorToEditableInput(avg.avgMonthlyExpenseMinor)
                                        monthlySavingsText = MoneyFormatter.minorToEditableInput(avg.avgMonthlySavingsMinor)
                                    }
                                },
                            ) { Text("Use ${avg.monthsSampled.coerceAtLeast(1)}m avg") }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FiMetricTile(
                                label = "FI Number",
                                value = fi.fiNumberMinor?.let { MoneyFormatter.format(it, fmt) } ?: "—",
                                modifier = Modifier.weight(1f),
                            )
                            FiMetricTile(
                                label = "Years to FI",
                                value = when {
                                    fi.isAlreadyFi -> "Reached!"
                                    fi.yearsToFi != null -> "${fi.yearsToFi} yrs"
                                    fi.cappedOverMaxYears -> "> 100 yrs"
                                    else -> "—"
                                },
                                modifier = Modifier.weight(1f),
                            )
                            FiMetricTile(
                                label = "Savings Rate",
                                value = fi.impliedSavingsRatePct?.let { "${it}%" } ?: "—",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        LinearProgressIndicator(
                            progress = { fi.fiProgressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Text(
                            text = "${BigDecimal.valueOf(fi.fiProgressFraction.toDouble() * 100.0).setScale(1, RoundingMode.HALF_UP)}% toward FI" +
                                (fi.coastFiNumberMinor?.let {
                                    " · Coast FI ${MoneyFormatter.format(it, fmt)}" +
                                        if (fi.isCoastFiReached) " (Reached!)" else ""
                                } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        HorizontalDivider()

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = monthlyExpenseText,
                                onValueChange = { monthlyExpenseText = MoneyFormatter.sanitizeDecimalInput(it) },
                                label = { Text("Monthly Expenses") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = monthlySavingsText,
                                onValueChange = { monthlySavingsText = MoneyFormatter.sanitizeDecimalInput(it, allowNegative = true) },
                                label = { Text("Monthly Savings") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = returnPctText,
                                onValueChange = { returnPctText = MoneyFormatter.sanitizeDecimalInput(it) },
                                label = { Text("Real Return %") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = swrPctText,
                                onValueChange = { swrPctText = MoneyFormatter.sanitizeDecimalInput(it) },
                                label = { Text("SWR %") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = currentAgeText,
                                onValueChange = { currentAgeText = it.filter { ch -> ch.isDigit() }.take(3) },
                                label = { Text("Age (opt)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = targetAgeText,
                                onValueChange = { targetAgeText = it.filter { ch -> ch.isDigit() }.take(3) },
                                label = { Text("Target FI Age") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onSaveFiAssumptions(returnPct, swrPct, curAge, tgtAge)
                                scope.launch { snackbarHostState.showSnackbar("Saved FI assumptions") }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Save Assumptions") }
                    }
                }
            }

            // 3. Holdings List
            item(key = "holdings_header") {
                Text(
                    text = "Holdings & Assets (${nw.holdingValuations.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (nw.holdingValuations.isEmpty()) {
                item(key = "holdings_empty") {
                    Text(
                        text = "Tap + to track cash deposits, index funds, stocks, gold, crypto, or other assets locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(nw.holdingValuations, key = { it.holding.id }) { v ->
                    val h = v.holding
                    val hFmt = fmt.copy(currencySymbol = FxConverter.currencySymbolFor(h.currencyCode))
                    val holdingSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                    val gainColor = when {
                        v.unrealizedGainMinor > 0L -> holdingSemantic.income
                        v.unrealizedGainMinor < 0L -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(h.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${h.kind.label} · Qty ${BigDecimal.valueOf(h.quantity).stripTrailingZeros().toPlainString()} · ${h.currencyCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = buildString {
                                        append(if (v.unrealizedGainMinor >= 0L) "Gain +" else "Loss -")
                                        append(MoneyFormatter.format(kotlin.math.abs(v.unrealizedGainMinor), hFmt))
                                        v.unrealizedGainPct?.let { append(" (${if (it >= 0) "+" else ""}$it%)") }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = gainColor,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (v.missingFxRate) {
                                    Text(
                                        text = "⚠ No cached ${prefs.currencyCode}→${h.currencyCode} rate (excluded from Net Worth)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = holdingSemantic.warning,
                                    )
                                } else if (!h.currencyCode.equals(prefs.currencyCode, ignoreCase = true) && v.primaryCurrencyValueMinor != null) {
                                    Text(
                                        text = "≈ ${MoneyFormatter.format(v.primaryCurrencyValueMinor, fmt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = MoneyFormatter.format(h.currentValueMinor, hFmt),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row {
                                    IconButton(
                                        onClick = {
                                            editingHolding = h
                                            showHoldingDialog = true
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) { Icon(Icons.Default.Edit, contentDescription = "Edit holding", modifier = Modifier.size(16.dp)) }
                                    IconButton(
                                        onClick = { onDeleteHolding(h.id) },
                                        modifier = Modifier.size(32.dp),
                                    ) { Icon(Icons.Default.Delete, contentDescription = "Delete holding", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHoldingDialog) {
        HoldingEditorDialog(
            editing = editingHolding,
            defaultCurrency = prefs.currencyCode,
            onDismiss = { showHoldingDialog = false },
            onSave = { id, name, kind, qty, valueMinor, costMinor, currency ->
                onSaveHolding(id, name, kind, qty, valueMinor, costMinor, currency) { res ->
                    res.fold(
                        onSuccess = { showHoldingDialog = false },
                        onFailure = { err -> scope.launch { snackbarHostState.showSnackbar(err.message ?: "Invalid holding") } },
                    )
                }
            },
        )
    }
}

@Composable
private fun NetWorthRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun FiMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoldingEditorDialog(
    editing: InvestmentHoldingEntity?,
    defaultCurrency: String,
    onDismiss: () -> Unit,
    onSave: (Long, String, InvestmentKind, Double, Long, Long, String) -> Unit,
) {
    var nameText by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var kind by remember(editing) { mutableStateOf(editing?.kind ?: InvestmentKind.INDEX_FUND) }
    var qtyText by remember(editing) { mutableStateOf(editing?.quantity?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() } ?: "1") }
    var valueText by remember(editing) { mutableStateOf(editing?.currentValueMinor?.let { MoneyFormatter.minorToEditableInput(it) }.orEmpty()) }
    var costText by remember(editing) { mutableStateOf(editing?.costBasisMinor?.let { MoneyFormatter.minorToEditableInput(it) }.orEmpty()) }
    var currency by remember(editing) { mutableStateOf(editing?.currencyCode ?: defaultCurrency) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "Add Holding" else "Edit Holding") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it; errorMsg = null },
                    label = { Text("Asset Name *") },
                    placeholder = { Text("e.g., S&P 500 ETF, Physical Gold") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Type", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InvestmentKind.entries.forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k },
                            label = { Text(k.label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = valueText,
                        onValueChange = { valueText = MoneyFormatter.sanitizeDecimalInput(it); errorMsg = null },
                        label = { Text("Current Value *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = MoneyFormatter.sanitizeDecimalInput(it) },
                        label = { Text("Cost Basis") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Quantity / Units") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Currency", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf(defaultCurrency) + FxConverter.commonForeignCurrencies.take(5)).distinct().forEach { cur ->
                        FilterChip(
                            selected = currency.equals(cur, ignoreCase = true),
                            onClick = { currency = cur },
                            label = { Text(cur) },
                        )
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    val valueMinor = MoneyFormatter.parseToMinorUnits(valueText, allowZero = true)
                    val costMinor = MoneyFormatter.parseToMinorUnits(costText, allowZero = true) ?: 0L
                    val qty = qtyText.toDoubleOrNull() ?: 1.0
                    when {
                        nameText.trim().isEmpty() -> errorMsg = "Enter an asset name"
                        valueMinor == null -> errorMsg = "Enter a valid current value"
                        else -> onSave(editing?.id ?: 0L, nameText, kind, qty, valueMinor, costMinor, currency)
                    }
                },
            ) { Text("Save") }
        },
    )
}
