package com.expensetracker.app.ui.screens.reports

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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.CashFlowBars
import com.expensetracker.app.ui.components.CategoryDonutChart
import com.expensetracker.app.ui.components.PeriodSwitcherBar
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    uiState: AppUiState,
    onSelectPeriodMode: (PeriodType) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onCustomRangeSelected: (Long, Long) -> Unit,
) {
    val report = uiState.periodReport
    val flow = report.cashFlow

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Reports", style = MaterialTheme.typography.titleLarge) },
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

            // 1. Where did it go?
            item(key = "where_did_it_go") {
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
                            text = "Where did it go?",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (flow.totalRefundsMinor > 0L) {
                            Text(
                                text = "Includes ${MoneyFormatter.format(flow.totalRefundsMinor, uiState.formatConfig)} in refunds subtracted from expense categories",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF0891B2),
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        CategoryDonutChart(
                            rows = report.expenseBreakdown,
                            totalNetExpenseMinor = flow.netExpenseMinor,
                            formatConfig = uiState.formatConfig,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        if (report.expenseBreakdown.isEmpty()) {
                            Text(
                                text = "No net expenses in this period.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                report.expenseBreakdown.forEach { row ->
                                    val accent = CategoryVisuals.parseColorHex(row.colorHex)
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
                                                text = "${(row.share * 100f).roundToInt()}% · ${MoneyFormatter.format(row.netAmountMinor, uiState.formatConfig)}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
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
                            val netColor = if (flow.netSavingsMinor >= 0L) Color(0xFF16A34A) else Color(0xFFDC2626)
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
                            val deltaColor = if (comp.expenseDeltaMinor <= 0L) Color(0xFF16A34A) else Color(0xFFDC2626)
                            Text(
                                text = "$deltaSign${MoneyFormatter.format(comp.expenseDeltaMinor, uiState.formatConfig)}$deltaPct vs previous period",
                                style = MaterialTheme.typography.titleMedium,
                                color = deltaColor,
                            )
                        }
                    }
                }
            }
        }
    }
}
