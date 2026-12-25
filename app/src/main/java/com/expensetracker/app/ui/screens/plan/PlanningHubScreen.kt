package com.expensetracker.app.ui.screens.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.expensetracker.app.R
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.ui.AppUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanningHubScreen(
    uiState: AppUiState,
    onOpenBudgets: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenSavingsGoals: () -> Unit,
    onOpenLoans: () -> Unit,
    onOpenAccountsAndPots: () -> Unit,
    onOpenTrips: () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenFiNetWorth: () -> Unit,
    onOpenCatchUpWeek: () -> Unit,
) {
    val activeBudgets = uiState.budgetStatuses.filter { !it.budget.isArchived }
    val over80Count = activeBudgets.count { it.percentUsed >= 80 }
    val activeRules = uiState.recurringRules.count { !it.isPaused }
    val subs = uiState.subscriptionSummary
    val activeGoals = uiState.savingsGoals.filter { !it.goal.isArchived }
    val totalGoalSaved = activeGoals.sumOf { it.goal.savedMinor }
    val totalGoalTarget = activeGoals.sumOf { it.goal.targetMinor }
    val pots = uiState.accountsWithBalances.filter { it.account.isPot && !it.account.isArchived }
    val totalPotBalance = pots.sumOf { it.currentBalanceMinor }
    val activeTrips = uiState.tripSummaries.filter { it.trip.isActive }
    val totalActiveTripSpend = activeTrips.sumOf { it.primaryNetSpendMinor }
    val activeGroups = uiState.groupSummaries.filter { !it.groupWithDetails.group.isArchived }

    val activeLoans = uiState.loanSummaries.filter { !it.loanWithPayments.loan.isClosed }
    val lentRemaining = activeLoans
        .filter { it.loanWithPayments.loan.kind == LoanKind.LEND }
        .sumOf { it.remainingPrincipalMinor }
    val owedRemaining = activeLoans
        .filter { it.loanWithPayments.loan.kind != LoanKind.LEND }
        .sumOf { it.remainingPrincipalMinor }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Plan & Money Tools", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { innerPadding ->
        val semantic = com.expensetracker.app.ui.theme.ExpenseTrackerTheme.semanticColors
        val primaryAccent = MaterialTheme.colorScheme.primary
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "budgets") {
                PlanToolCard(
                    iconRes = R.drawable.ic_plan,
                    accent = primaryAccent,
                    title = "Budgets & Money Plan",
                    subtitle = if (activeBudgets.isEmpty()) {
                        "Rollover limits, 80%/100% alerts & 50/30/20 split"
                    } else {
                        "${activeBudgets.size} active budget(s)" +
                            if (over80Count > 0) " · $over80Count near/over limit" else " · All on track"
                    },
                    metric = uiState.moneyPlanSummary?.let {
                        "${MoneyFormatter.format(it.dailySafeToSpendMinor, uiState.formatConfig)}/day safe"
                    }.orEmpty(),
                    onClick = onOpenBudgets,
                )
            }

            item(key = "recurring") {
                PlanToolCard(
                    iconRes = R.drawable.ic_repeat,
                    accent = semantic.transfer,
                    title = "Recurring & Subscriptions",
                    subtitle = "$activeRules active rule(s) · ${subs.activeCount} subscription(s)",
                    metric = if (subs.activeCount > 0) {
                        "${MoneyFormatter.format(subs.normalizedMonthlyMinor, uiState.formatConfig)}/mo"
                    } else {
                        "Auto-log & reminders"
                    },
                    onClick = onOpenRecurring,
                )
            }

            item(key = "goals") {
                PlanToolCard(
                    iconRes = R.drawable.ic_goal,
                    accent = semantic.success,
                    title = "Savings Goals",
                    subtitle = if (activeGoals.isEmpty()) {
                        "Set targets, log deposits & reorder priorities"
                    } else {
                        "${activeGoals.size} active goal(s) · Target ${MoneyFormatter.format(totalGoalTarget, uiState.formatConfig)}"
                    },
                    metric = MoneyFormatter.format(totalGoalSaved, uiState.formatConfig),
                    onClick = onOpenSavingsGoals,
                )
            }

            item(key = "pots") {
                PlanToolCard(
                    iconRes = R.drawable.ic_pot,
                    accent = semantic.accentPurple,
                    title = "Accounts & Savings Pots",
                    subtitle = "${pots.size} savings pot(s) · Transfer freely without inflating spend",
                    metric = MoneyFormatter.format(totalPotBalance, uiState.formatConfig),
                    onClick = onOpenAccountsAndPots,
                )
            }

            item(key = "loans") {
                PlanToolCard(
                    iconRes = R.drawable.ic_loan,
                    accent = semantic.warning,
                    title = "Lend, Borrow & Loans",
                    subtitle = "Owed to me ${MoneyFormatter.format(lentRemaining, uiState.formatConfig)} · I owe ${MoneyFormatter.format(owedRemaining, uiState.formatConfig)}",
                    metric = "${activeLoans.size} open",
                    onClick = onOpenLoans,
                )
            }

            item(key = "trips") {
                PlanToolCard(
                    iconRes = R.drawable.ic_cat_travel,
                    accent = semantic.accentCyan,
                    title = "Trips & Travel",
                    subtitle = if (uiState.tripSummaries.isEmpty()) {
                        "Track multi-currency trip budgets & tagged expenses"
                    } else {
                        "${activeTrips.size} active · ${uiState.tripSummaries.size} total trip(s)"
                    },
                    metric = if (activeTrips.isNotEmpty()) {
                        MoneyFormatter.format(totalActiveTripSpend, uiState.formatConfig)
                    } else {
                        "Dual-currency totals"
                    },
                    onClick = onOpenTrips,
                )
            }

            item(key = "groups") {
                PlanToolCard(
                    iconRes = R.drawable.ic_split,
                    accent = semantic.accentPurple,
                    title = "Group Expenses",
                    subtitle = if (activeGroups.isEmpty()) {
                        "Offline flatmate/trip bill splitting & settlements"
                    } else {
                        "${activeGroups.size} active group(s) · Who owes whom"
                    },
                    metric = if (activeGroups.isNotEmpty()) {
                        val totalUnsettled = activeGroups.sumOf { it.totalUnsettledMinor }
                        MoneyFormatter.format(totalUnsettled, uiState.formatConfig)
                    } else {
                        "100% local"
                    },
                    onClick = onOpenGroups,
                )
            }

            item(key = "fi_net_worth") {
                PlanToolCard(
                    iconRes = R.drawable.ic_investment,
                    accent = primaryAccent,
                    title = "Path to FI & Net Worth",
                    subtitle = "${uiState.investmentHoldings.size} holding(s) · FI & Coast FI estimates",
                    metric = MoneyFormatter.format(uiState.netWorthSummary.totalNetWorthMinor, uiState.formatConfig),
                    onClick = onOpenFiNetWorth,
                )
            }

            item(key = "catchup_week") {
                PlanToolCard(
                    iconRes = R.drawable.ic_streak,
                    accent = semantic.accentOrange,
                    title = "Catch-up Week",
                    subtitle = if (uiState.unloggedRecentDaysCount > 0) {
                        "${uiState.unloggedRecentDaysCount} unlogged day(s) in the last 7 days"
                    } else {
                        "All 7 recent days checked in"
                    },
                    metric = "Power ${uiState.powerScoreSummary.score} · ${uiState.powerScoreSummary.level.label}",
                    onClick = onOpenCatchUpWeek,
                )
            }
        }
    }
}

@Composable
private fun PlanToolCard(
    iconRes: Int,
    accent: Color,
    title: String,
    subtitle: String,
    metric: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (metric.isNotBlank()) {
                    Text(metric, style = MaterialTheme.typography.labelLarge, color = accent, fontWeight = FontWeight.SemiBold)
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
