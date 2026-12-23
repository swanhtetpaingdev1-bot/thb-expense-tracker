package com.expensetracker.app.ui.screens.home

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.CategoryStackedBar
import com.expensetracker.app.ui.components.PeriodSwitcherBar
import com.expensetracker.app.ui.components.SwipeableTransactionRow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: AppUiState,
    onSelectPeriodMode: (PeriodType) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onCustomRangeSelected: (Long, Long) -> Unit,
    onToggleHideBalances: () -> Unit,
    onMarkNothingSpentToday: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddTransaction: () -> Unit,
    onEditTransaction: (TransactionWithDetails) -> Unit,
    onDeleteTransaction: (TransactionWithDetails) -> Unit,
    onRestoreTransaction: (TransactionWithDetails) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
                title = { Text("THB Finance", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = onToggleHideBalances) {
                        Icon(
                            painter = painterResource(
                                if (uiState.preferences.hideBalances) R.drawable.ic_eye else R.drawable.ic_eye_off,
                            ),
                            contentDescription = if (uiState.preferences.hideBalances) "Show balances" else "Hide balances",
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(imageVector = Icons.Default.Settings, contentDescription = "Settings")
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
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add transaction")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "period_switcher") {
                PeriodSwitcherBar(
                    modes = listOf(PeriodType.DAY, PeriodType.WEEK, PeriodType.MONTH, PeriodType.YEAR, PeriodType.CUSTOM),
                    window = uiState.homeWindow,
                    onSelectMode = onSelectPeriodMode,
                    onPrevious = onPreviousPeriod,
                    onNext = onNextPeriod,
                    onCustomRangeSelected = onCustomRangeSelected,
                )
            }

            item(key = "summary_header") {
                HomeSummaryCard(uiState = uiState)
            }

            item(key = "streak_card") {
                StreakCard(
                    streakDays = uiState.streakSummary.currentStreakDays,
                    powerScore = uiState.streakSummary.powerScore,
                    todayLoggedCount = uiState.streakSummary.todayLoggedCount,
                    todayNothingSpent = uiState.streakSummary.todayMarkedNothingSpent,
                    onMarkNothingSpent = onMarkNothingSpentToday,
                )
            }

            item(key = "recent_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${uiState.homeWindow.type.label} Entries (${uiState.homeTransactions.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Swipe to delete",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (uiState.homeTransactions.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "No transactions in ${uiState.homeWindow.label}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap + to record an expense, income, or refund.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(items = uiState.homeTransactions, key = { it.transaction.id }) { detail ->
                    SwipeableTransactionRow(
                        detail = detail,
                        categoriesById = uiState.categoriesById,
                        accountsById = uiState.accountsById,
                        formatConfig = uiState.formatConfig,
                        showTransactionTime = uiState.preferences.showTransactionTime,
                        onClick = { onEditTransaction(detail) },
                        onDelete = { deleteWithUndo(detail) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSummaryCard(uiState: AppUiState) {
    val flow = uiState.homeCashFlow
    val isBalanceMode = uiState.preferences.homeLayoutMode == HomeLayoutMode.BALANCE
    val displayBalance = flow.netSavingsMinor + uiState.homeCarryOverMinor

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                text = if (isBalanceMode) "Net Balance (${uiState.homeWindow.label})" else "Spending (${uiState.homeWindow.label})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = MoneyFormatter.format(
                    if (isBalanceMode) displayBalance else flow.netExpenseMinor,
                    uiState.formatConfig,
                ),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (isBalanceMode) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SummaryMiniStat(
                        label = "Income",
                        value = MoneyFormatter.format(flow.totalIncomeMinor, uiState.formatConfig),
                        valueColor = Color(0xFF16A34A),
                        modifier = Modifier.weight(1f),
                    )
                    SummaryMiniStat(
                        label = "Net Spend",
                        value = MoneyFormatter.format(flow.netExpenseMinor, uiState.formatConfig),
                        valueColor = Color(0xFFDC2626),
                        modifier = Modifier.weight(1f),
                    )
                    if (uiState.preferences.carryOverBalance && uiState.homeCarryOverMinor != 0L) {
                        SummaryMiniStat(
                            label = "Carry-over",
                            value = MoneyFormatter.format(uiState.homeCarryOverMinor, uiState.formatConfig),
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            val projection = uiState.homeMonthProjection
            if (projection != null) {
                Spacer(modifier = Modifier.height(10.dp))
                val paceFormatted = MoneyFormatter.format(projection.projectedSpendMinor, uiState.formatConfig)
                val deltaText = projection.vsLastMonthPercent?.let { pct ->
                    val sign = if (pct >= 0) "+" else "-"
                    " ($sign${abs(pct).roundToInt()}% vs last month)"
                }.orEmpty()
                Text(
                    text = "On pace for $paceFormatted this month$deltaText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }

            if (uiState.homeBreakdown.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                CategoryStackedBar(rows = uiState.homeBreakdown)
            }
        }
    }
}

@Composable
private fun SummaryMiniStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1)
        }
    }
}

@Composable
private fun StreakCard(
    streakDays: Int,
    powerScore: Int,
    todayLoggedCount: Int,
    todayNothingSpent: Boolean,
    onMarkNothingSpent: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_streak),
                contentDescription = "Streak",
                tint = Color(0xFFEA580C),
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$streakDays-day streak · Power $powerScore",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                val status = when {
                    todayLoggedCount > 0 -> "$todayLoggedCount logged today"
                    todayNothingSpent -> "Marked: Nothing spent today"
                    else -> "No entries logged today"
                }
                Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (todayLoggedCount == 0 && !todayNothingSpent) {
                AssistChip(
                    onClick = onMarkNothingSpent,
                    label = { Text("Nothing spent today") },
                )
            }
        }
    }
}
