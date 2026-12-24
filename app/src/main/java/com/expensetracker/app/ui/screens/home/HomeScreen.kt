package com.expensetracker.app.ui.screens.home

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.fx.FxConverter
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
    onOpenBudgets: () -> Unit,
    onOpenCapture: () -> Unit,
    onOpenPowerScore: () -> Unit,
    onOpenCatchUpWeek: () -> Unit,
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
                    IconButton(onClick = onOpenCapture) {
                        BadgedBox(
                            badge = {
                                if (uiState.pendingCaptures.isNotEmpty()) {
                                    Badge { Text("${uiState.pendingCaptures.size}") }
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_capture),
                                contentDescription = "Capture & Scan",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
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

            if (uiState.pendingCaptures.isNotEmpty()) {
                item(key = "capture_queue_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenCapture),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_capture),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${uiState.pendingCaptures.size} captured alert(s) waiting in Review Queue",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Text(
                                text = "Review",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            item(key = "summary_header") {
                HomeSummaryCard(uiState = uiState, onOpenBudgets = onOpenBudgets)
            }

            val moneyPlan = uiState.moneyPlanSummary
            if (uiState.preferences.moneyPlan.safeToSpendEnabled && moneyPlan != null) {
                item(key = "money_plan_card") {
                    MoneyPlanMiniCard(
                        uiState = uiState,
                        onClick = onOpenBudgets,
                    )
                }
            }

            item(key = "streak_card") {
                StreakCard(
                    streakDays = uiState.powerScoreSummary.currentStreakDays,
                    powerScore = uiState.powerScoreSummary.score,
                    levelLabel = uiState.powerScoreSummary.level.label,
                    freezesAvailable = uiState.powerScoreSummary.freezesAvailable,
                    autoAppliedFreezeYesterday = uiState.powerScoreSummary.autoAppliedFreezeYesterday,
                    unloggedRecentDaysCount = uiState.unloggedRecentDaysCount,
                    todayLoggedCount = uiState.powerScoreSummary.todayLoggedCount,
                    todayNothingSpent = uiState.powerScoreSummary.todayMarkedNothingSpent,
                    onOpenPowerScore = onOpenPowerScore,
                    onOpenCatchUpWeek = onOpenCatchUpWeek,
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
                                text = "Tap + to record an expense, income, transfer, or refund.",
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
                        secondaryCurrencyCode = uiState.preferences.secondaryCurrencyCode,
                        secondaryCurrencyRate = uiState.secondaryCurrencyRate,
                        onClick = { onEditTransaction(detail) },
                        onDelete = { deleteWithUndo(detail) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSummaryCard(
    uiState: AppUiState,
    onOpenBudgets: () -> Unit,
) {
    val flow = uiState.homeCashFlow
    val layoutMode = uiState.preferences.homeLayoutMode
    val displayBalance = flow.netSavingsMinor + uiState.homeCarryOverMinor
    val secCode = uiState.preferences.secondaryCurrencyCode
    val secRate = uiState.secondaryCurrencyRate

    val activeBudgets = uiState.budgetStatuses.filter { !it.budget.isArchived }
    val primaryBudget = activeBudgets.firstOrNull { it.budget.categoryId == null } ?: activeBudgets.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
            when (layoutMode) {
                HomeLayoutMode.BUDGET -> {
                    if (primaryBudget != null) {
                        Text(
                            text = "Left to Spend · ${primaryBudget.budget.name} (${primaryBudget.window.label})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val remColor = if (primaryBudget.remainingMinor >= 0L) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            Color(0xFFDC2626)
                        }
                        Text(
                            text = MoneyFormatter.format(primaryBudget.remainingMinor, uiState.formatConfig),
                            style = MaterialTheme.typography.headlineLarge,
                            color = remColor,
                        )
                        if (!secCode.isNullOrBlank() && secRate != null && secRate > 0.0) {
                            Text(
                                text = FxConverter.formatSecondaryEquivalent(
                                    primaryAmountMinor = primaryBudget.remainingMinor,
                                    secondaryCurrencyCode = secCode,
                                    storedBaseToQuoteRate = secRate,
                                    decimalMode = uiState.formatConfig.decimalMode,
                                    hideBalances = uiState.formatConfig.hideBalances,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { primaryBudget.utilizationRatio.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = when {
                                primaryBudget.percentUsed >= 100 -> Color(0xFFDC2626)
                                primaryBudget.percentUsed >= 80 -> Color(0xFFD97706)
                                else -> MaterialTheme.colorScheme.primary
                            },
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${MoneyFormatter.format(primaryBudget.spentMinor, uiState.formatConfig)} spent of ${MoneyFormatter.format(primaryBudget.effectiveLimitMinor, uiState.formatConfig)} (${primaryBudget.percentUsed}%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "No Active Budget",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap below to set an overall or category budget.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        AssistChip(onClick = onOpenBudgets, label = { Text("Create Budget") })
                    }
                }

                HomeLayoutMode.BALANCE,
                HomeLayoutMode.SPENDING_ONLY,
                -> {
                    val isBalanceMode = layoutMode == HomeLayoutMode.BALANCE
                    val headlineMinor = if (isBalanceMode) displayBalance else flow.netExpenseMinor
                    Text(
                        text = if (isBalanceMode) "Net Balance (${uiState.homeWindow.label})" else "Spending (${uiState.homeWindow.label})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = MoneyFormatter.format(headlineMinor, uiState.formatConfig),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!secCode.isNullOrBlank() && secRate != null && secRate > 0.0) {
                        Text(
                            text = FxConverter.formatSecondaryEquivalent(
                                primaryAmountMinor = headlineMinor,
                                secondaryCurrencyCode = secCode,
                                storedBaseToQuoteRate = secRate,
                                decimalMode = uiState.formatConfig.decimalMode,
                                hideBalances = uiState.formatConfig.hideBalances,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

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
private fun MoneyPlanMiniCard(
    uiState: AppUiState,
    onClick: () -> Unit,
) {
    val plan = uiState.moneyPlanSummary ?: return
    val prefs = uiState.preferences.moneyPlan

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_plan),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Safe to spend today",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = "${MoneyFormatter.format(plan.dailySafeToSpendMinor, uiState.formatConfig)} / day",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = buildString {
                    append("Plan ${prefs.needsPct}/${prefs.wantsPct}/${prefs.savingsPct}")
                    if (plan.upcomingBillsAndLoansMinor > 0L) {
                        append(" · Upcoming bills ")
                        append(MoneyFormatter.format(plan.upcomingBillsAndLoansMinor, uiState.formatConfig))
                    }
                    append(" · ${plan.daysRemainingInMonth}d left")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
    levelLabel: String,
    freezesAvailable: Int,
    autoAppliedFreezeYesterday: Boolean,
    unloggedRecentDaysCount: Int,
    todayLoggedCount: Int,
    todayNothingSpent: Boolean,
    onOpenPowerScore: () -> Unit,
    onOpenCatchUpWeek: () -> Unit,
    onMarkNothingSpent: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenPowerScore),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "$streakDays-day streak · Power $powerScore",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (freezesAvailable > 0) {
                            Text(
                                text = "❄ $freezesAvailable",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0891B2),
                            )
                        }
                    }
                    val status = when {
                        autoAppliedFreezeYesterday -> "❄ Freeze protected yesterday · $levelLabel"
                        todayLoggedCount > 0 -> "$todayLoggedCount logged today · $levelLabel"
                        todayNothingSpent -> "Marked: Nothing spent today · $levelLabel"
                        else -> "No entries logged today · $levelLabel"
                    }
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = "Open Power Score",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if ((todayLoggedCount == 0 && !todayNothingSpent) || unloggedRecentDaysCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (todayLoggedCount == 0 && !todayNothingSpent) {
                        AssistChip(
                            onClick = onMarkNothingSpent,
                            label = { Text("Nothing spent today") },
                        )
                    }
                    if (unloggedRecentDaysCount > 0) {
                        AssistChip(
                            onClick = onOpenCatchUpWeek,
                            label = { Text("Catch-up ($unloggedRecentDaysCount)") },
                        )
                    }
                }
            }
        }
    }
}
