package com.expensetracker.app.ui.screens.reports

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.domain.capture.LocalAskAnswer
import com.expensetracker.app.domain.export.AiSummaryOptions
import com.expensetracker.app.domain.export.PdfReportExporter
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.RepeatChargeCandidate
import com.expensetracker.app.domain.finance.ReportCalculator
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.AiSummarySheet
import com.expensetracker.app.ui.components.CashFlowBars
import com.expensetracker.app.ui.components.CategoryDonutChart
import com.expensetracker.app.ui.components.LocalAskCard
import com.expensetracker.app.ui.components.PeriodSwitcherBar
import com.expensetracker.app.ui.security.AppLockManager
import com.expensetracker.app.ui.theme.CategoryVisuals
import com.expensetracker.app.ui.theme.ExpenseTrackerTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class BreakdownMode(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    uiState: AppUiState,
    onSelectPeriodMode: (PeriodType) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onCustomRangeSelected: (Long, Long) -> Unit,
    onOpenManagePayees: () -> Unit,
    onCreateRuleFromRepeatCharge: (RepeatChargeCandidate, (Result<RecurringRuleEntity>) -> Unit) -> Unit,
    onExportPdfReport: (Uri, (Result<Int>) -> Unit) -> Unit,
    onAskLocalFinance: (String) -> LocalAskAnswer,
    onOpenFiNetWorth: () -> Unit = {},
    onBuildAiSummary: (AiSummaryOptions) -> String = { "" },
) {
    val report = uiState.periodReport
    val flow = report.cashFlow
    val insights = uiState.reportInsights
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showAiSummarySheet by remember { mutableStateOf(false) }
    var breakdownMode by rememberSaveable { mutableStateOf(BreakdownMode.EXPENSE) }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        if (uri != null) {
            onExportPdfReport(uri) { res ->
                scope.launch {
                    val msg = res.fold(
                        onSuccess = { count -> "Exported A4 PDF report ($count transactions)" },
                        onFailure = { err -> "PDF export failed: ${err.message ?: "unknown error"}" },
                    )
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Reports & Insights", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { showAiSummarySheet = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkles),
                            contentDescription = "Copy AI Summary",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(onClick = onOpenManagePayees) {
                        Icon(
                            painter = painterResource(R.drawable.ic_store),
                            contentDescription = "Payees & Price History",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            AppLockManager.suppressNextAutoLock()
                            pdfLauncher.launch(PdfReportExporter.defaultPdfFileName())
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pdf),
                            contentDescription = "Export PDF Report",
                            modifier = Modifier.size(22.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "period_bar") {
                PeriodSwitcherBar(
                    modes = listOf(PeriodType.WEEK, PeriodType.MONTH, PeriodType.YEAR, PeriodType.ALL_TIME, PeriodType.CUSTOM),
                    window = uiState.reportWindow,
                    onSelectMode = onSelectPeriodMode,
                    onPrevious = onPreviousPeriod,
                    onNext = onNextPeriod,
                    onCustomRangeSelected = onCustomRangeSelected,
                )
            }

            item(key = "local_ask") {
                LocalAskCard(onAsk = onAskLocalFinance)
            }

            item(key = "net_worth_link") {
                Surface(
                    onClick = onOpenFiNetWorth,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Net Worth & Path to FI", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Illustrative estimate · ${uiState.investmentHoldings.size} holding(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = MoneyFormatter.format(uiState.netWorthSummary.totalNetWorthMinor, uiState.formatConfig),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // 1. Category Breakdown (Expense | Income)
            item(key = "where_did_it_go") {
                val semantic = ExpenseTrackerTheme.semanticColors
                val isIncomeView = breakdownMode == BreakdownMode.INCOME
                val activeRows = if (isIncomeView) report.incomeBreakdown else report.expenseBreakdown
                val activeTotalMinor = if (isIncomeView) flow.totalIncomeMinor else flow.netExpenseMinor
                val incomePalette = listOf(
                    semantic.income,
                    MaterialTheme.colorScheme.primary,
                    semantic.accentCyan,
                    semantic.transfer,
                    semantic.success,
                )
                val rowAccent: (Int, com.expensetracker.app.domain.finance.CategoryBreakdownRow) -> androidx.compose.ui.graphics.Color =
                    { idx, row ->
                        if (isIncomeView) {
                            incomePalette[idx % incomePalette.size]
                        } else {
                            CategoryVisuals.parseColorHex(row.colorHex)
                        }
                    }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (isIncomeView) "Where did it come from?" else "Where did it go?",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            BreakdownMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = breakdownMode == mode,
                                    onClick = { breakdownMode = mode },
                                    shape = SegmentedButtonDefaults.itemShape(idx, BreakdownMode.entries.size),
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                        if (!isIncomeView && flow.totalRefundsMinor > 0L) {
                            Text(
                                text = "Includes ${MoneyFormatter.format(flow.totalRefundsMinor, uiState.formatConfig)} in refunds subtracted from expense categories",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.refund,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        CategoryDonutChart(
                            rows = activeRows,
                            totalNetExpenseMinor = activeTotalMinor,
                            formatConfig = uiState.formatConfig,
                            centerLabel = if (isIncomeView) "Total Income" else "Net Spend",
                            centerValueColor = if (isIncomeView) semantic.income else MaterialTheme.colorScheme.onSurface,
                            sliceColorForRow = rowAccent,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        if (activeRows.isEmpty()) {
                            Text(
                                text = if (isIncomeView) {
                                    "No income recorded in this period."
                                } else {
                                    "No net expenses in this period."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                activeRows.forEachIndexed { idx, row ->
                                    val accent = rowAccent(idx, row)
                                    val pctInt = ReportCalculator.formatSharePercentInt(row.share)
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier.size(32.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    painter = painterResource(CategoryVisuals.iconResFor(row.iconName)),
                                                    contentDescription = row.name,
                                                    tint = accent,
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = row.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = "$pctInt% · ${MoneyFormatter.format(row.netAmountMinor, uiState.formatConfig)}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isIncomeView) semantic.income else MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                        if (row.subCategories.isNotEmpty()) {
                                            Column(
                                                modifier = Modifier.fillMaxWidth().padding(start = 42.dp, top = 4.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                row.subCategories.forEach { sub ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                    ) {
                                                        Text(
                                                            text = "↳ ${sub.name}",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        Text(
                                                            text = MoneyFormatter.format(sub.netAmountMinor, uiState.formatConfig),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                }
            }

            // 2. Cash Flow
            item(key = "cash_flow") {
                val flowSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Income vs. Expense Cash Flow", style = MaterialTheme.typography.titleMedium)
                        CashFlowBars(
                            incomeMinor = flow.totalIncomeMinor,
                            netExpenseMinor = flow.netExpenseMinor,
                            formatConfig = uiState.formatConfig,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Net Savings", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            val netColor = if (flow.netSavingsMinor >= 0L) flowSemantic.income else flowSemantic.expense
                            Text(
                                text = MoneyFormatter.format(flow.netSavingsMinor, uiState.formatConfig),
                                style = MaterialTheme.typography.titleMedium,
                                color = netColor,
                            )
                        }
                        val rateText = flow.savingsRatePercent?.let { "${it.roundToInt()}%" } ?: "—"
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Savings Rate", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(rateText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // 3. Period Comparison
            val comp = report.comparison
            if (comp != null) {
                item(key = "period_comparison") {
                    val compSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Period Comparison", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Previous Net Spend: ${MoneyFormatter.format(comp.previousNetExpenseMinor, uiState.formatConfig)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val deltaSign = if (comp.expenseDeltaMinor >= 0L) "+" else ""
                            val deltaPct = comp.expenseDeltaPercent?.let { pct ->
                                val s = if (pct >= 0) "+" else "-"
                                " ($s${abs(pct).roundToInt()}%)"
                            }.orEmpty()
                            val deltaColor = if (comp.expenseDeltaMinor <= 0L) compSemantic.income else compSemantic.expense
                            Text(
                                text = "$deltaSign${MoneyFormatter.format(comp.expenseDeltaMinor, uiState.formatConfig)}$deltaPct vs previous period",
                                style = MaterialTheme.typography.titleMedium,
                                color = deltaColor,
                            )
                        }
                    }
                }
            }

            // 4. Offline Insights (Creeping Categories, Repeat Charges, Budget Pace)
            item(key = "insights") {
                val insightSemantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_insight),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("Offline Insights", style = MaterialTheme.typography.titleMedium)
                        }

                        if (insights.isEmpty) {
                            Text(
                                text = "Looking steady! As you log more history and budgets, creeping categories, repeat charges, and budget pace alerts will appear here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            if (insights.budgetPaceWarnings.isNotEmpty()) {
                                Text("Budget Pace Alerts", style = MaterialTheme.typography.labelLarge, color = insightSemantic.warning)
                                insights.budgetPaceWarnings.forEach { warn ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = insightSemantic.warningContainer,
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "${warn.budgetName} (${warn.periodLabel})",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = insightSemantic.onWarningContainer,
                                            )
                                            Text(
                                                text = "On pace for ${MoneyFormatter.format(warn.projectedEndMinor, uiState.formatConfig)} (+${MoneyFormatter.format(warn.projectedOverrunMinor, uiState.formatConfig)} over limit)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = insightSemantic.onWarningContainer,
                                            )
                                        }
                                    }
                                }
                            }

                            if (insights.creepingCategories.isNotEmpty()) {
                                Text("Creeping Categories", style = MaterialTheme.typography.labelLarge, color = insightSemantic.expense)
                                insights.creepingCategories.forEach { creep ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = insightSemantic.expenseContainer.copy(alpha = 0.55f),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = creep.categoryName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    text = "Baseline ${MoneyFormatter.format(creep.baselineAvgMinor, uiState.formatConfig)} → ${MoneyFormatter.format(creep.currentNetMinor, uiState.formatConfig)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text(
                                                text = "+${creep.increasePercent}%",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = insightSemantic.expense,
                                            )
                                        }
                                    }
                                }
                            }

                            if (insights.repeatCharges.isNotEmpty()) {
                                Text("Detected Repeat Charges", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                insights.repeatCharges.forEach { cand ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(cand.payeeName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    text = "${MoneyFormatter.format(cand.typicalAmountMinor, uiState.formatConfig)} · ${cand.occurrenceCount}x (~every ${cand.averageIntervalDays}d)",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            AssistChip(
                                                onClick = {
                                                    onCreateRuleFromRepeatCharge(cand) { res ->
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar(
                                                                res.fold(
                                                                    onSuccess = { "Added recurring reminder for ${cand.payeeName}" },
                                                                    onFailure = { it.message ?: "Failed to create rule" },
                                                                ),
                                                            )
                                                        }
                                                    }
                                                },
                                                label = { Text("+ Track") },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onOpenManagePayees,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(painterResource(R.drawable.ic_store), contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stores & Prices", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    AppLockManager.suppressNextAutoLock()
                                    pdfLauncher.launch(PdfReportExporter.defaultPdfFileName())
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(painterResource(R.drawable.ic_pdf), contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export PDF", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = { showAiSummarySheet = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(painterResource(R.drawable.ic_sparkles), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy AI Summary (Offline)", maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showAiSummarySheet) {
        AiSummarySheet(
            onBuildSummary = onBuildAiSummary,
            onDismiss = { showAiSummarySheet = false },
            onCopied = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        )
    }
}
