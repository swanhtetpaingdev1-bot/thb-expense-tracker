package com.expensetracker.app.ui.screens.home

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.TotalMoneyCalculator
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.ui.AppUiState
import com.expensetracker.app.ui.components.CategoryStackedBar
import com.expensetracker.app.ui.components.PeriodSwitcherBar
import com.expensetracker.app.ui.components.TransactionActionSheetHost
import com.expensetracker.app.ui.components.TransactionRowCard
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
    onOpenAccounts: () -> Unit,
    onOpenFiNetWorth: () -> Unit,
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
    var actionTarget by remember { mutableStateOf<TransactionWithDetails?>(null) }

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
                title = { Text("Money Flow", style = MaterialTheme.typography.titleLarge) },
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
                HomeSummaryCard(
                    uiState = uiState,
                    onOpenAccounts = onOpenAccounts,
                    onOpenFiNetWorth = onOpenFiNetWorth,
                    onOpenBudgets = onOpenBudgets,
                )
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
                        text = "Tap or hold for options",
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
private fun HomeSummaryCard(
    uiState: AppUiState,
    onOpenAccounts: () -> Unit,
    onOpenFiNetWorth: () -> Unit,
    onOpenBudgets: () -> Unit,
) {
    val flow = uiState.homeCashFlow
    val layoutMode = uiState.preferences.homeLayoutMode
    val totalMoney = uiState.totalMoneySummary
    val periodNetMinor = flow.netSavingsMinor
    val periodNetLabel = TotalMoneyCalculator.periodNetLabel(uiState.homeWindow)
    val secCode = uiState.preferences.secondaryCurrencyCode
    val secRate = uiState.secondaryCurrencyRate
    val hasSecondaryCurrency = !secCode.isNullOrBlank() && secRate != null && secRate > 0.0

    val activeBudgets = uiState.budgetStatuses.filter { !it.budget.isArchived }
    val primaryBudget = activeBudgets.firstOrNull { it.budget.categoryId == null } ?: activeBudgets.firstOrNull()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp)) {
            when (layoutMode) {
                HomeLayoutMode.BALANCE -> {
                    // Top half of hero card: All-time liquid Total Money across non-archived accounts
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenAccounts)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_wallet),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Total Money",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = "Manage Accounts",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = MoneyFormatter.format(totalMoney.totalMoneyMinor, uiState.formatConfig),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (totalMoney.totalMoneyMinor < 0L) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (hasSecondaryCurrency) {
                            Text(
                                text = FxConverter.formatSecondaryEquivalent(
                                    primaryAmountMinor = totalMoney.totalMoneyMinor,
                                    secondaryCurrencyCode = secCode!!,
                                    storedBaseToQuoteRate = secRate!!,
                                    decimalMode = uiState.formatConfig.decimalMode,
                                    hideBalances = uiState.formatConfig.hideBalances,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (totalMoney.breakdownItems.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            val breakdownText = totalMoney.breakdownItems.joinToString(" · ") { item ->
                                "${item.label} ${MoneyFormatter.format(item.amountMinor, uiState.formatConfig)}"
                            }
                            Text(
                                text = breakdownText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    if (uiState.hasInvestmentsOrOpenLoans) {
                        Spacer(modifier = Modifier.height(6.dp))
                        NetWorthChipRow(
                            netWorthMinor = uiState.netWorthSummary.totalNetWorthMinor,
                            formatConfig = uiState.formatConfig,
                            onClick = onOpenFiNetWorth,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    )

                    // Bottom row of hero card: Day / Week / Month Income · Expense · Period Net
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SummaryMiniStat(
                            label = "Income",
                            value = MoneyFormatter.format(flow.totalIncomeMinor, uiState.formatConfig),
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        SummaryMiniStat(
                            label = "Expense",
                            value = MoneyFormatter.format(flow.netExpenseMinor, uiState.formatConfig),
                            valueColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        SummaryMiniStat(
                            label = periodNetLabel,
                            value = MoneyFormatter.format(periodNetMinor, uiState.formatConfig),
                            valueColor = if (periodNetMinor >= 0L) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (uiState.preferences.carryOverBalance && uiState.homeCarryOverMinor != 0L) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "With carry-over: ${MoneyFormatter.format(periodNetMinor + uiState.homeCarryOverMinor, uiState.formatConfig)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                }

                HomeLayoutMode.SPENDING_ONLY -> {
                    SlimTotalMoneyStrip(
                        uiState = uiState,
                        onOpenAccounts = onOpenAccounts,
                        onOpenFiNetWorth = onOpenFiNetWorth,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    )
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                        Text(
                            text = "Spending (${uiState.homeWindow.label})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = MoneyFormatter.format(flow.netExpenseMinor, uiState.formatConfig),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (hasSecondaryCurrency) {
                            Text(
                                text = FxConverter.formatSecondaryEquivalent(
                                    primaryAmountMinor = flow.netExpenseMinor,
                                    secondaryCurrencyCode = secCode!!,
                                    storedBaseToQuoteRate = secRate!!,
                                    decimalMode = uiState.formatConfig.decimalMode,
                                    hideBalances = uiState.formatConfig.hideBalances,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                HomeLayoutMode.BUDGET -> {
                    SlimTotalMoneyStrip(
                        uiState = uiState,
                        onOpenAccounts = onOpenAccounts,
                        onOpenFiNetWorth = onOpenFiNetWorth,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    )
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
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
                                MaterialTheme.colorScheme.error
                            }
                            Text(
                                text = MoneyFormatter.format(primaryBudget.remainingMinor, uiState.formatConfig),
                                style = MaterialTheme.typography.headlineLarge,
                                color = remColor,
                            )
                            if (hasSecondaryCurrency) {
                                Text(
                                    text = FxConverter.formatSecondaryEquivalent(
                                        primaryAmountMinor = primaryBudget.remainingMinor,
                                        secondaryCurrencyCode = secCode!!,
                                        storedBaseToQuoteRate = secRate!!,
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
                                    primaryBudget.percentUsed >= 100 -> MaterialTheme.colorScheme.error
                                    primaryBudget.percentUsed >= 80 -> MaterialTheme.colorScheme.tertiary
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
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }

            if (uiState.homeBreakdown.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                    CategoryStackedBar(rows = uiState.homeBreakdown)
                }
            }
        }
    }
}

@Composable
private fun SlimTotalMoneyStrip(
    uiState: AppUiState,
    onOpenAccounts: () -> Unit,
    onOpenFiNetWorth: () -> Unit,
) {
    val totalMinor = uiState.totalMoneySummary.totalMoneyMinor
    val secCode = uiState.preferences.secondaryCurrencyCode
    val secRate = uiState.secondaryCurrencyRate
    val hasSecondaryCurrency = !secCode.isNullOrBlank() && secRate != null && secRate > 0.0

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenAccounts)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_wallet),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Total Money",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = MoneyFormatter.format(totalMinor, uiState.formatConfig),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (totalMinor < 0L) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                    )
                    if (hasSecondaryCurrency) {
                        Text(
                            text = FxConverter.formatSecondaryEquivalent(
                                primaryAmountMinor = totalMinor,
                                secondaryCurrencyCode = secCode!!,
                                storedBaseToQuoteRate = secRate!!,
                                decimalMode = uiState.formatConfig.decimalMode,
                                hideBalances = uiState.formatConfig.hideBalances,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = "Manage Accounts",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        if (uiState.hasInvestmentsOrOpenLoans) {
            NetWorthChipRow(
                netWorthMinor = uiState.netWorthSummary.totalNetWorthMinor,
                formatConfig = uiState.formatConfig,
                onClick = onOpenFiNetWorth,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun NetWorthChipRow(
    netWorthMinor: Long,
    formatConfig: com.expensetracker.app.domain.finance.MoneyFormatConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Net Worth ${MoneyFormatter.format(netWorthMinor, formatConfig)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = "Open FI & Net Worth",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
            )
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
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_streak),
                    contentDescription = "Streak",
                    tint = semantic.accentOrange,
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
                                color = semantic.accentCyan,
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
