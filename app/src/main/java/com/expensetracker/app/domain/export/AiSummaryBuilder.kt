package com.expensetracker.app.domain.export

import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.SavingsGoalWithContributions
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.domain.finance.BudgetStatus
import com.expensetracker.app.domain.finance.EpochWindow
import com.expensetracker.app.domain.finance.FiCalculator
import com.expensetracker.app.domain.finance.FiProjectionInput
import com.expensetracker.app.domain.finance.LoanSummary
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.NetWorthSummary
import com.expensetracker.app.domain.finance.PayeeStatsCalculator
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.RecurringScheduleCalculator
import com.expensetracker.app.domain.finance.ReportCalculator
import com.expensetracker.app.domain.finance.SubscriptionSummary
import com.expensetracker.app.domain.finance.TrailingMonthlyAverages
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AiSummaryPeriod(val label: String) {
    THIS_MONTH("This Month"),
    LAST_MONTH("Last Month"),
    LAST_3_MONTHS("Last 3 Months"),
    YEAR_TO_DATE("Year to Date"),
    CUSTOM_RANGE("Custom Range"),
}

enum class AiSummaryFormat(val label: String) {
    MARKDOWN("Markdown"),
    JSON("JSON"),
}

data class AiSummaryOptions(
    val period: AiSummaryPeriod = AiSummaryPeriod.THIS_MONTH,
    val format: AiSummaryFormat = AiSummaryFormat.MARKDOWN,
    val includeStarterPrompt: Boolean = true,
    val excludePayeesAndNotes: Boolean = false,
    val excludeAccountsAndBalances: Boolean = false,
    val percentagesOnly: Boolean = false,
    val customStartDate: LocalDate? = null,
    val customEndDate: LocalDate? = null,
)

data class AiSummaryInput(
    val allTransactions: List<TransactionWithDetails>,
    val categoriesById: Map<Long, CategoryEntity>,
    val accountsWithBalances: List<AccountWithBalance> = emptyList(),
    val budgetStatuses: List<BudgetStatus> = emptyList(),
    val recurringRules: List<RecurringRuleEntity> = emptyList(),
    val subscriptionSummary: SubscriptionSummary = SubscriptionSummary(0, 0L, 0L),
    val savingsGoals: List<SavingsGoalWithContributions> = emptyList(),
    val loanSummaries: List<LoanSummary> = emptyList(),
    val investmentHoldings: List<InvestmentHoldingEntity> = emptyList(),
    val netWorthSummary: NetWorthSummary = NetWorthSummary(),
    val trailingMonthlyAverages: TrailingMonthlyAverages = TrailingMonthlyAverages(),
    val fiExpectedReturnPct: Double = 7.0,
    val fiSafeWithdrawalRatePct: Double = 4.0,
    val currencyCode: String = "THB",
    val formatConfig: MoneyFormatConfig = MoneyFormatConfig(),
    val today: LocalDate = LocalDate.now(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
)

data class ResolvedSummaryPeriod(
    val label: String,
    val startDate: LocalDate,
    val endDateInclusive: LocalDate,
    val range: EpochWindow,
)

/**
 * Pure-Kotlin offline AI summary builder generating compact, privacy-masked Markdown or
 * structured JSON (via `kotlinx.serialization.json` builders) ready for pasting into
 * Gemini, Claude, or ChatGPT with zero network calls.
 */
object AiSummaryBuilder {
    const val DEFAULT_STARTER_PROMPT =
        "Analyze my spending habits, spot potential leaks or creeping categories, and suggest 3 concrete savings moves based on the summary below."

    private val isoDateFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val monthYearFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val prettyJson = Json { prettyPrint = true }

    fun resolvePeriod(
        period: AiSummaryPeriod,
        today: LocalDate,
        zoneId: ZoneId,
        customStartDate: LocalDate? = null,
        customEndDate: LocalDate? = null,
    ): ResolvedSummaryPeriod = when (period) {
        AiSummaryPeriod.THIS_MONTH -> {
            val ym = YearMonth.from(today)
            val start = ym.atDay(1)
            val end = ym.atEndOfMonth()
            ResolvedSummaryPeriod(
                label = "${ym.format(monthYearFmt)} (${start.format(isoDateFmt)} to ${end.format(isoDateFmt)})",
                startDate = start,
                endDateInclusive = end,
                range = PeriodWindowCalculator.monthRange(ym, zoneId),
            )
        }
        AiSummaryPeriod.LAST_MONTH -> {
            val ym = YearMonth.from(today).minusMonths(1)
            val start = ym.atDay(1)
            val end = ym.atEndOfMonth()
            ResolvedSummaryPeriod(
                label = "${ym.format(monthYearFmt)} (${start.format(isoDateFmt)} to ${end.format(isoDateFmt)})",
                startDate = start,
                endDateInclusive = end,
                range = PeriodWindowCalculator.monthRange(ym, zoneId),
            )
        }
        AiSummaryPeriod.LAST_3_MONTHS -> {
            val start = YearMonth.from(today).minusMonths(2).atDay(1)
            val end = today
            ResolvedSummaryPeriod(
                label = "Last 3 Months (${start.format(isoDateFmt)} to ${end.format(isoDateFmt)})",
                startDate = start,
                endDateInclusive = end,
                range = EpochWindow(
                    startInclusive = start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endExclusive = end.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                ),
            )
        }
        AiSummaryPeriod.YEAR_TO_DATE -> {
            val start = LocalDate.of(today.year, 1, 1)
            val end = today
            ResolvedSummaryPeriod(
                label = "Year to Date ${today.year} (${start.format(isoDateFmt)} to ${end.format(isoDateFmt)})",
                startDate = start,
                endDateInclusive = end,
                range = EpochWindow(
                    startInclusive = start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endExclusive = end.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                ),
            )
        }
        AiSummaryPeriod.CUSTOM_RANGE -> {
            val rawStart = customStartDate ?: today.minusDays(29)
            val rawEnd = customEndDate ?: today
            val start = if (rawStart.isAfter(rawEnd)) rawEnd else rawStart
            val end = if (rawEnd.isBefore(rawStart)) rawStart else rawEnd
            ResolvedSummaryPeriod(
                label = "Custom Range (${start.format(isoDateFmt)} to ${end.format(isoDateFmt)})",
                startDate = start,
                endDateInclusive = end,
                range = EpochWindow(
                    startInclusive = start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endExclusive = end.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                ),
            )
        }
    }

    fun build(
        input: AiSummaryInput,
        options: AiSummaryOptions = AiSummaryOptions(),
    ): String {
        val resolved = resolvePeriod(
            period = options.period,
            today = input.today,
            zoneId = input.zoneId,
            customStartDate = options.customStartDate,
            customEndDate = options.customEndDate,
        )
        val periodTx = input.allTransactions.filter {
            it.transaction.timestampMillis in resolved.range.startInclusive until resolved.range.endExclusive
        }
        val flow = ReportCalculator.computeCashFlow(periodTx)
        val breakdown = ReportCalculator.computeExpenseBreakdown(periodTx, input.categoriesById)
        val incomeBreakdown = ReportCalculator.computeIncomeBreakdown(periodTx, input.categoriesById)

        val activeBudgets = input.budgetStatuses.filter { !it.budget.isArchived }
        val activeRecurring = input.recurringRules.filter { !it.isPaused }
        val activeGoals = input.savingsGoals.filter { !it.goal.isArchived }
        val openLoans = input.loanSummaries.filter { !it.loanWithPayments.loan.isClosed }
        val activeAccounts = input.accountsWithBalances.filter { !it.account.isArchived }
        val topPayees = if (options.excludePayeesAndNotes) {
            emptyList()
        } else {
            PayeeStatsCalculator.buildSummaries(periodTx)
                .filter { it.totalNetExpenseMinor > 0L }
                .sortedByDescending { it.totalNetExpenseMinor }
                .take(5)
        }

        val fiProjection = if (input.trailingMonthlyAverages.avgMonthlyExpenseMinor > 0L) {
            FiCalculator.projectFi(
                FiProjectionInput(
                    currentNetWorthMinor = input.netWorthSummary.totalNetWorthMinor,
                    monthlyExpensesMinor = input.trailingMonthlyAverages.avgMonthlyExpenseMinor,
                    monthlySavingsMinor = input.trailingMonthlyAverages.avgMonthlySavingsMinor,
                    expectedAnnualReturnPct = input.fiExpectedReturnPct,
                    safeWithdrawalRatePct = input.fiSafeWithdrawalRatePct,
                ),
            )
        } else {
            null
        }

        val savingsRatePct = computePercent(flow.netSavingsMinor, flow.totalIncomeMinor)
        val expenseRatioPct = computePercent(flow.netExpenseMinor, flow.totalIncomeMinor)
        val refundRatioPct = computePercent(flow.totalRefundsMinor, flow.grossExpenseMinor)

        return when (options.format) {
            AiSummaryFormat.MARKDOWN -> buildMarkdown(
                input = input,
                options = options,
                resolved = resolved,
                periodTxCount = periodTx.size,
                flow = flow,
                savingsRatePct = savingsRatePct,
                expenseRatioPct = expenseRatioPct,
                refundRatioPct = refundRatioPct,
                breakdown = breakdown,
                incomeBreakdown = incomeBreakdown,
                activeBudgets = activeBudgets,
                activeRecurring = activeRecurring,
                activeGoals = activeGoals,
                openLoans = openLoans,
                activeAccounts = activeAccounts,
                topPayees = topPayees,
                fiProgressPct = fiProjection?.let {
                    BigDecimal.valueOf(it.fiProgressFraction.toDouble() * 100.0)
                        .setScale(1, RoundingMode.HALF_UP)
                },
                fiNumberMinor = fiProjection?.fiNumberMinor,
                yearsToFi = fiProjection?.yearsToFi,
            )
            AiSummaryFormat.JSON -> buildJson(
                input = input,
                options = options,
                resolved = resolved,
                periodTxCount = periodTx.size,
                flow = flow,
                savingsRatePct = savingsRatePct,
                expenseRatioPct = expenseRatioPct,
                refundRatioPct = refundRatioPct,
                breakdown = breakdown,
                incomeBreakdown = incomeBreakdown,
                activeBudgets = activeBudgets,
                activeRecurring = activeRecurring,
                activeGoals = activeGoals,
                openLoans = openLoans,
                activeAccounts = activeAccounts,
                topPayees = topPayees,
                fiProgressPct = fiProjection?.let {
                    BigDecimal.valueOf(it.fiProgressFraction.toDouble() * 100.0)
                        .setScale(1, RoundingMode.HALF_UP)
                },
                fiNumberMinor = fiProjection?.fiNumberMinor,
                yearsToFi = fiProjection?.yearsToFi,
            )
        }
    }

    private fun buildMarkdown(
        input: AiSummaryInput,
        options: AiSummaryOptions,
        resolved: ResolvedSummaryPeriod,
        periodTxCount: Int,
        flow: com.expensetracker.app.domain.finance.CashFlowSummary,
        savingsRatePct: BigDecimal?,
        expenseRatioPct: BigDecimal?,
        refundRatioPct: BigDecimal?,
        breakdown: List<com.expensetracker.app.domain.finance.CategoryBreakdownRow>,
        incomeBreakdown: List<com.expensetracker.app.domain.finance.CategoryBreakdownRow>,
        activeBudgets: List<BudgetStatus>,
        activeRecurring: List<RecurringRuleEntity>,
        activeGoals: List<SavingsGoalWithContributions>,
        openLoans: List<LoanSummary>,
        activeAccounts: List<AccountWithBalance>,
        topPayees: List<com.expensetracker.app.domain.finance.PayeeSummary>,
        fiProgressPct: BigDecimal?,
        fiNumberMinor: Long?,
        yearsToFi: Double?,
    ): String {
        val visibleFormat = input.formatConfig.copy(hideBalances = false)
        fun fmtMoney(minor: Long): String = MoneyFormatter.format(minor, visibleFormat, forceVisible = true)

        val sb = StringBuilder()
        if (options.includeStarterPrompt) {
            sb.append(DEFAULT_STARTER_PROMPT).append("\n\n")
        }

        sb.append("# Money Flow — Personal Finance Summary\n")
        sb.append("- **Period:** ").append(resolved.label).append('\n')
        sb.append("- **Transactions:** ").append(periodTxCount).append('\n')
        if (!options.percentagesOnly) {
            sb.append("- **Currency:** ").append(input.currencyCode).append('\n')
        } else {
            sb.append("- **Privacy Mode:** Percentages only (exact monetary amounts omitted)\n")
        }

        // 1. Cash Flow Summary
        sb.append("\n## Cash Flow Summary\n")
        if (options.percentagesOnly) {
            sb.append("- **Savings Rate:** ").append(formatPercentOrDash(savingsRatePct)).append('\n')
            sb.append("- **Expenses / Income Ratio:** ").append(formatPercentOrDash(expenseRatioPct)).append('\n')
            if (flow.totalRefundsMinor > 0L) {
                sb.append("- **Refunds Offset (% of Gross Spend):** ").append(formatPercentOrDash(refundRatioPct)).append('\n')
            }
        } else {
            sb.append("- **Total Income:** ").append(fmtMoney(flow.totalIncomeMinor)).append('\n')
            sb.append("- **Net Expenses (refund-netted):** ").append(fmtMoney(flow.netExpenseMinor)).append('\n')
            sb.append("- **Refunds:** ").append(fmtMoney(flow.totalRefundsMinor)).append('\n')
            sb.append("- **Net Cash Flow:** ").append(fmtMoney(flow.netSavingsMinor)).append('\n')
            sb.append("- **Savings Rate:** ").append(formatPercentOrDash(savingsRatePct)).append('\n')
        }

        // 2. Spending by Category + Sub-category
        sb.append("\n## Spending by Category\n")
        if (breakdown.isEmpty()) {
            sb.append("- No net expenses recorded in this period.\n")
        } else {
            for (row in breakdown) {
                val catPct = computePercent(row.netAmountMinor, flow.netExpenseMinor)
                if (options.percentagesOnly) {
                    sb.append("- **").append(row.name).append(":** ").append(formatPercentOrDash(catPct)).append('\n')
                } else {
                    sb.append("- **").append(row.name).append(":** ")
                        .append(fmtMoney(row.netAmountMinor))
                        .append(" (").append(formatPercentOrDash(catPct)).append(")\n")
                }
                for (sub in row.subCategories) {
                    val subPctOfTotal = computePercent(sub.netAmountMinor, flow.netExpenseMinor)
                    if (options.percentagesOnly) {
                        sb.append("  - ").append(sub.name).append(": ")
                            .append(formatPercentOrDash(subPctOfTotal)).append(" of total\n")
                    } else {
                        sb.append("  - ").append(sub.name).append(": ")
                            .append(fmtMoney(sub.netAmountMinor))
                            .append(" (").append(formatPercentOrDash(subPctOfTotal)).append(")\n")
                    }
                }
            }
        }

        // 2b. Income by Category + Sub-category (when income exists in period)
        if (incomeBreakdown.isNotEmpty()) {
            sb.append("\n## Income by Category\n")
            for (row in incomeBreakdown) {
                val catPct = computePercent(row.netAmountMinor, flow.totalIncomeMinor)
                if (options.percentagesOnly) {
                    sb.append("- **").append(row.name).append(":** ").append(formatPercentOrDash(catPct)).append('\n')
                } else {
                    sb.append("- **").append(row.name).append(":** ")
                        .append(fmtMoney(row.netAmountMinor))
                        .append(" (").append(formatPercentOrDash(catPct)).append(")\n")
                }
                for (sub in row.subCategories) {
                    val subPctOfTotal = computePercent(sub.netAmountMinor, flow.totalIncomeMinor)
                    if (options.percentagesOnly) {
                        sb.append("  - ").append(sub.name).append(": ")
                            .append(formatPercentOrDash(subPctOfTotal)).append(" of total\n")
                    } else {
                        sb.append("  - ").append(sub.name).append(": ")
                            .append(fmtMoney(sub.netAmountMinor))
                            .append(" (").append(formatPercentOrDash(subPctOfTotal)).append(")\n")
                    }
                }
            }
        }

        // 3. Active Budgets
        if (activeBudgets.isNotEmpty()) {
            sb.append("\n## Active Budgets\n")
            for (status in activeBudgets) {
                val pctUsed = computePercent(status.spentMinor, status.effectiveLimitMinor)
                if (options.percentagesOnly) {
                    sb.append("- **").append(status.budget.name).append("** (").append(status.window.label).append("): ")
                        .append(formatPercentOrDash(pctUsed)).append(" used")
                    if (status.budget.rolloverEnabled) sb.append(" · rollover enabled")
                    sb.append('\n')
                } else {
                    sb.append("- **").append(status.budget.name).append("** (").append(status.window.label).append("): ")
                        .append(fmtMoney(status.spentMinor)).append(" / ").append(fmtMoney(status.effectiveLimitMinor))
                        .append(" (").append(formatPercentOrDash(pctUsed)).append(")")
                    if (status.budget.rolloverEnabled && status.rolloverDeltaMinor != 0L) {
                        sb.append(" · rollover ").append(fmtMoney(status.rolloverDeltaMinor))
                    }
                    sb.append('\n')
                }
            }
        }

        // 4. Recurring Bills & Subscriptions
        if (activeRecurring.isNotEmpty()) {
            val recurringExpenseMonthly = activeRecurring
                .filter { it.type == TransactionType.EXPENSE }
                .sumOf { RecurringScheduleCalculator.monthlyNormalizedMinor(it.amountMinor, it.frequency, it.intervalCount) }
            sb.append("\n## Recurring Bills & Subscriptions\n")
            if (options.percentagesOnly) {
                sb.append("- **Active Rules:** ").append(activeRecurring.size)
                    .append(" (").append(input.subscriptionSummary.activeCount).append(" subscription(s))\n")
                val shareOfIncome = computePercent(recurringExpenseMonthly, input.trailingMonthlyAverages.avgMonthlyIncomeMinor)
                if (shareOfIncome != null) {
                    sb.append("- **Estimated Recurring Expense / Avg Monthly Income:** ")
                        .append(formatPercentOrDash(shareOfIncome)).append('\n')
                }
            } else {
                sb.append("- **Active Rules:** ").append(activeRecurring.size)
                    .append(" · **Monthly Recurring Expenses:** ").append(fmtMoney(recurringExpenseMonthly)).append('\n')
                if (input.subscriptionSummary.activeCount > 0) {
                    sb.append("- **Subscriptions:** ").append(input.subscriptionSummary.activeCount)
                        .append(" · ").append(fmtMoney(input.subscriptionSummary.normalizedMonthlyMinor))
                        .append("/mo (").append(fmtMoney(input.subscriptionSummary.normalizedYearlyMinor)).append("/yr)\n")
                }
                activeRecurring.take(8).forEachIndexed { idx, rule ->
                    val label = if (options.excludePayeesAndNotes) {
                        if (rule.isSubscription) "Subscription #${idx + 1}" else "Recurring #${idx + 1}"
                    } else {
                        rule.payeeName?.takeIf { it.isNotBlank() }
                            ?: rule.note?.takeIf { it.isNotBlank() }
                            ?: rule.categoryId?.let { input.categoriesById[it]?.name }
                            ?: "Recurring #${idx + 1}"
                    }
                    sb.append("  - ").append(label).append(" (").append(rule.frequency.name.lowercase(Locale.US))
                        .append("): ").append(fmtMoney(rule.amountMinor)).append('\n')
                }
            }
        }

        // 5. Savings Goals
        if (activeGoals.isNotEmpty()) {
            sb.append("\n## Savings Goals\n")
            for (item in activeGoals) {
                val pctFunded = computePercent(item.goal.savedMinor, item.goal.targetMinor)
                if (options.percentagesOnly) {
                    sb.append("- **").append(item.goal.name).append(":** ")
                        .append(formatPercentOrDash(pctFunded)).append(" funded\n")
                } else {
                    sb.append("- **").append(item.goal.name).append(":** ")
                        .append(fmtMoney(item.goal.savedMinor)).append(" / ").append(fmtMoney(item.goal.targetMinor))
                        .append(" (").append(formatPercentOrDash(pctFunded)).append(")\n")
                }
            }
        }

        // 6. Open Loans (Lend & Borrow)
        if (openLoans.isNotEmpty()) {
            sb.append("\n## Open Loans\n")
            openLoans.forEachIndexed { idx, summary ->
                val loan = summary.loanWithPayments.loan
                val who = if (options.excludePayeesAndNotes) "Counterparty #${idx + 1}" else loan.counterpartyName
                val paidPct = computePercent(summary.totalPrincipalPaidMinor, loan.principalMinor)
                if (options.percentagesOnly) {
                    sb.append("- **").append(who).append("** (").append(loan.kind.label).append("): ")
                        .append(formatPercentOrDash(paidPct)).append(" repaid\n")
                } else {
                    sb.append("- **").append(who).append("** (").append(loan.kind.label).append("): ")
                        .append(fmtMoney(summary.remainingPrincipalMinor)).append(" remaining of ")
                        .append(fmtMoney(loan.principalMinor))
                        .append(" (").append(formatPercentOrDash(paidPct)).append(" repaid)\n")
                }
            }
        }

        // 7. Accounts & Net Worth / FI Snapshot
        val hasSnapshotData = activeAccounts.isNotEmpty() || input.investmentHoldings.isNotEmpty() || fiProgressPct != null
        if (!options.excludeAccountsAndBalances && hasSnapshotData) {
            sb.append("\n## Accounts & Net Worth / FI Snapshot\n")
            if (options.percentagesOnly) {
                sb.append("- **Active Accounts:** ").append(activeAccounts.size).append('\n')
                sb.append("- **Investment Holdings:** ").append(input.investmentHoldings.size).append('\n')
                if (fiProgressPct != null) {
                    sb.append("- **FI Progress:** ").append(formatPercentOrDash(fiProgressPct)).append('\n')
                }
                if (yearsToFi != null) {
                    sb.append("- **Estimated Years to FI:** ")
                        .append(BigDecimal.valueOf(yearsToFi).setScale(1, RoundingMode.HALF_UP).toPlainString())
                        .append(" yrs\n")
                }
            } else {
                sb.append("- **Total Net Worth:** ").append(fmtMoney(input.netWorthSummary.totalNetWorthMinor)).append('\n')
                if (activeAccounts.isNotEmpty()) {
                    sb.append("- **Accounts Total:** ").append(fmtMoney(input.netWorthSummary.accountsTotalMinor)).append('\n')
                    activeAccounts.forEach { acc ->
                        sb.append("  - ").append(acc.account.name).append(": ")
                            .append(fmtMoney(acc.currentBalanceMinor)).append('\n')
                    }
                }
                if (input.investmentHoldings.isNotEmpty()) {
                    sb.append("- **Investments Total:** ").append(fmtMoney(input.netWorthSummary.holdingsTotalPrimaryMinor))
                        .append(" (").append(input.investmentHoldings.size).append(" holding(s))\n")
                }
                if (fiNumberMinor != null) {
                    sb.append("- **Illustrative FI Number:** ").append(fmtMoney(fiNumberMinor))
                        .append(" (").append(formatPercentOrDash(fiProgressPct)).append(" reached)")
                    if (yearsToFi != null) {
                        sb.append(" · ~")
                            .append(BigDecimal.valueOf(yearsToFi).setScale(1, RoundingMode.HALF_UP).toPlainString())
                            .append(" yrs")
                    }
                    sb.append('\n')
                }
            }
        } else if (options.excludeAccountsAndBalances && fiProgressPct != null) {
            sb.append("\n## FI Progress\n")
            sb.append("- **FI Progress:** ").append(formatPercentOrDash(fiProgressPct)).append('\n')
        }

        // 8. Top 5 Payees
        if (!options.excludePayeesAndNotes && topPayees.isNotEmpty()) {
            sb.append("\n## Top Payees\n")
            for (payee in topPayees) {
                val pct = computePercent(payee.totalNetExpenseMinor, flow.netExpenseMinor)
                if (options.percentagesOnly) {
                    sb.append("- **").append(payee.displayName).append(":** ")
                        .append(formatPercentOrDash(pct))
                        .append(" (").append(payee.visitCount).append(" visit(s))\n")
                } else {
                    sb.append("- **").append(payee.displayName).append(":** ")
                        .append(fmtMoney(payee.totalNetExpenseMinor))
                        .append(" (").append(formatPercentOrDash(pct))
                        .append(", ").append(payee.visitCount).append(" visit(s))\n")
                }
            }
        }

        return sb.toString().trimEnd()
    }

    private fun buildJson(
        input: AiSummaryInput,
        options: AiSummaryOptions,
        resolved: ResolvedSummaryPeriod,
        periodTxCount: Int,
        flow: com.expensetracker.app.domain.finance.CashFlowSummary,
        savingsRatePct: BigDecimal?,
        expenseRatioPct: BigDecimal?,
        refundRatioPct: BigDecimal?,
        breakdown: List<com.expensetracker.app.domain.finance.CategoryBreakdownRow>,
        incomeBreakdown: List<com.expensetracker.app.domain.finance.CategoryBreakdownRow>,
        activeBudgets: List<BudgetStatus>,
        activeRecurring: List<RecurringRuleEntity>,
        activeGoals: List<SavingsGoalWithContributions>,
        openLoans: List<LoanSummary>,
        activeAccounts: List<AccountWithBalance>,
        topPayees: List<com.expensetracker.app.domain.finance.PayeeSummary>,
        fiProgressPct: BigDecimal?,
        fiNumberMinor: Long?,
        yearsToFi: Double?,
    ): String {
        val root: JsonObject = buildJsonObject {
            if (options.includeStarterPrompt) {
                put("starterPrompt", DEFAULT_STARTER_PROMPT)
            }
            put(
                "period",
                buildJsonObject {
                    put("label", resolved.label)
                    put("startDate", resolved.startDate.format(isoDateFmt))
                    put("endDate", resolved.endDateInclusive.format(isoDateFmt))
                    put("transactionCount", periodTxCount)
                },
            )
            put(
                "privacy",
                buildJsonObject {
                    put("excludePayeesAndNotes", options.excludePayeesAndNotes)
                    put("excludeAccountsAndBalances", options.excludeAccountsAndBalances)
                    put("percentagesOnly", options.percentagesOnly)
                },
            )
            if (!options.percentagesOnly) {
                put("currency", input.currencyCode)
            }

            put(
                "cashFlow",
                buildJsonObject {
                    if (!options.percentagesOnly) {
                        put("income", MoneyFormatter.minorToPlainDecimal(flow.totalIncomeMinor))
                        put("netExpenses", MoneyFormatter.minorToPlainDecimal(flow.netExpenseMinor))
                        put("refunds", MoneyFormatter.minorToPlainDecimal(flow.totalRefundsMinor))
                        put("netCashFlow", MoneyFormatter.minorToPlainDecimal(flow.netSavingsMinor))
                    }
                    savingsRatePct?.let { put("savingsRatePercent", it.toDouble()) }
                    expenseRatioPct?.let { put("expensesToIncomePercent", it.toDouble()) }
                    if (flow.totalRefundsMinor > 0L) {
                        refundRatioPct?.let { put("refundsPercentOfGrossExpense", it.toDouble()) }
                    }
                },
            )

            put(
                "categories",
                buildJsonArray {
                    for (row in breakdown) {
                        val catPct = computePercent(row.netAmountMinor, flow.netExpenseMinor)
                        add(
                            buildJsonObject {
                                put("name", row.name)
                                if (!options.percentagesOnly) {
                                    put("netAmount", MoneyFormatter.minorToPlainDecimal(row.netAmountMinor))
                                }
                                catPct?.let { put("percentOfTotalSpend", it.toDouble()) }
                                if (row.subCategories.isNotEmpty()) {
                                    put(
                                        "subCategories",
                                        buildJsonArray {
                                            for (sub in row.subCategories) {
                                                val subPct = computePercent(sub.netAmountMinor, flow.netExpenseMinor)
                                                add(
                                                    buildJsonObject {
                                                        put("name", sub.name)
                                                        if (!options.percentagesOnly) {
                                                            put("netAmount", MoneyFormatter.minorToPlainDecimal(sub.netAmountMinor))
                                                        }
                                                        subPct?.let { put("percentOfTotalSpend", it.toDouble()) }
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            },
                        )
                    }
                },
            )

            if (incomeBreakdown.isNotEmpty()) {
                put(
                    "incomeCategories",
                    buildJsonArray {
                        for (row in incomeBreakdown) {
                            val catPct = computePercent(row.netAmountMinor, flow.totalIncomeMinor)
                            add(
                                buildJsonObject {
                                    put("name", row.name)
                                    if (!options.percentagesOnly) {
                                        put("amount", MoneyFormatter.minorToPlainDecimal(row.netAmountMinor))
                                    }
                                    catPct?.let { put("percentOfTotalIncome", it.toDouble()) }
                                    if (row.subCategories.isNotEmpty()) {
                                        put(
                                            "subCategories",
                                            buildJsonArray {
                                                for (sub in row.subCategories) {
                                                    val subPct = computePercent(sub.netAmountMinor, flow.totalIncomeMinor)
                                                    add(
                                                        buildJsonObject {
                                                            put("name", sub.name)
                                                            if (!options.percentagesOnly) {
                                                                put("amount", MoneyFormatter.minorToPlainDecimal(sub.netAmountMinor))
                                                            }
                                                            subPct?.let { put("percentOfTotalIncome", it.toDouble()) }
                                                        },
                                                    )
                                                }
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            }

            if (activeBudgets.isNotEmpty()) {
                put(
                    "budgets",
                    buildJsonArray {
                        for (status in activeBudgets) {
                            val pctUsed = computePercent(status.spentMinor, status.effectiveLimitMinor)
                            add(
                                buildJsonObject {
                                    put("name", status.budget.name)
                                    put("period", status.window.label)
                                    put("rolloverEnabled", status.budget.rolloverEnabled)
                                    if (!options.percentagesOnly) {
                                        put("spent", MoneyFormatter.minorToPlainDecimal(status.spentMinor))
                                        put("effectiveLimit", MoneyFormatter.minorToPlainDecimal(status.effectiveLimitMinor))
                                        put("rolloverDelta", MoneyFormatter.minorToPlainDecimal(status.rolloverDeltaMinor))
                                    }
                                    pctUsed?.let { put("percentUsed", it.toDouble()) }
                                },
                            )
                        }
                    },
                )
            }

            if (activeRecurring.isNotEmpty()) {
                val recurringExpenseMonthly = activeRecurring
                    .filter { it.type == TransactionType.EXPENSE }
                    .sumOf { RecurringScheduleCalculator.monthlyNormalizedMinor(it.amountMinor, it.frequency, it.intervalCount) }
                put(
                    "recurringAndSubscriptions",
                    buildJsonObject {
                        put("activeRulesCount", activeRecurring.size)
                        put("activeSubscriptionsCount", input.subscriptionSummary.activeCount)
                        if (options.percentagesOnly) {
                            computePercent(recurringExpenseMonthly, input.trailingMonthlyAverages.avgMonthlyIncomeMinor)
                                ?.let { put("monthlyRecurringPercentOfAvgIncome", it.toDouble()) }
                        } else {
                            put("monthlyRecurringExpense", MoneyFormatter.minorToPlainDecimal(recurringExpenseMonthly))
                            put("monthlySubscriptions", MoneyFormatter.minorToPlainDecimal(input.subscriptionSummary.normalizedMonthlyMinor))
                            put("yearlySubscriptions", MoneyFormatter.minorToPlainDecimal(input.subscriptionSummary.normalizedYearlyMinor))
                            put(
                                "items",
                                buildJsonArray {
                                    activeRecurring.take(8).forEachIndexed { idx, rule ->
                                        val label = if (options.excludePayeesAndNotes) {
                                            if (rule.isSubscription) "Subscription #${idx + 1}" else "Recurring #${idx + 1}"
                                        } else {
                                            rule.payeeName?.takeIf { it.isNotBlank() }
                                                ?: rule.note?.takeIf { it.isNotBlank() }
                                                ?: rule.categoryId?.let { input.categoriesById[it]?.name }
                                                ?: "Recurring #${idx + 1}"
                                        }
                                        add(
                                            buildJsonObject {
                                                put("label", label)
                                                put("frequency", rule.frequency.name)
                                                put("amount", MoneyFormatter.minorToPlainDecimal(rule.amountMinor))
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            }

            if (activeGoals.isNotEmpty()) {
                put(
                    "savingsGoals",
                    buildJsonArray {
                        for (item in activeGoals) {
                            val pct = computePercent(item.goal.savedMinor, item.goal.targetMinor)
                            add(
                                buildJsonObject {
                                    put("name", item.goal.name)
                                    if (!options.percentagesOnly) {
                                        put("saved", MoneyFormatter.minorToPlainDecimal(item.goal.savedMinor))
                                        put("target", MoneyFormatter.minorToPlainDecimal(item.goal.targetMinor))
                                    }
                                    pct?.let { put("percentFunded", it.toDouble()) }
                                },
                            )
                        }
                    },
                )
            }

            if (openLoans.isNotEmpty()) {
                put(
                    "openLoans",
                    buildJsonArray {
                        openLoans.forEachIndexed { idx, summary ->
                            val loan = summary.loanWithPayments.loan
                            val who = if (options.excludePayeesAndNotes) "Counterparty #${idx + 1}" else loan.counterpartyName
                            val paidPct = computePercent(summary.totalPrincipalPaidMinor, loan.principalMinor)
                            add(
                                buildJsonObject {
                                    put("counterparty", who)
                                    put("kind", loan.kind.name)
                                    if (!options.percentagesOnly) {
                                        put("remainingPrincipal", MoneyFormatter.minorToPlainDecimal(summary.remainingPrincipalMinor))
                                        put("originalPrincipal", MoneyFormatter.minorToPlainDecimal(loan.principalMinor))
                                    }
                                    paidPct?.let { put("percentRepaid", it.toDouble()) }
                                },
                            )
                        }
                    },
                )
            }

            if (!options.excludeAccountsAndBalances) {
                put(
                    "netWorthAndFi",
                    buildJsonObject {
                        put("activeAccountCount", activeAccounts.size)
                        put("investmentHoldingsCount", input.investmentHoldings.size)
                        if (!options.percentagesOnly) {
                            put("totalNetWorth", MoneyFormatter.minorToPlainDecimal(input.netWorthSummary.totalNetWorthMinor))
                            put("accountsTotal", MoneyFormatter.minorToPlainDecimal(input.netWorthSummary.accountsTotalMinor))
                            put("investmentsTotal", MoneyFormatter.minorToPlainDecimal(input.netWorthSummary.holdingsTotalPrimaryMinor))
                            put(
                                "accounts",
                                buildJsonArray {
                                    for (acc in activeAccounts) {
                                        add(
                                            buildJsonObject {
                                                put("name", acc.account.name)
                                                put("type", acc.account.type.name)
                                                put("balance", MoneyFormatter.minorToPlainDecimal(acc.currentBalanceMinor))
                                            },
                                        )
                                    }
                                },
                            )
                            fiNumberMinor?.let { put("illustrativeFiNumber", MoneyFormatter.minorToPlainDecimal(it)) }
                        }
                        fiProgressPct?.let { put("fiProgressPercent", it.toDouble()) }
                        yearsToFi?.let {
                            put("estimatedYearsToFi", BigDecimal.valueOf(it).setScale(1, RoundingMode.HALF_UP).toDouble())
                        }
                    },
                )
            } else if (fiProgressPct != null) {
                put(
                    "netWorthAndFi",
                    buildJsonObject {
                        put("fiProgressPercent", fiProgressPct.toDouble())
                    },
                )
            }

            if (!options.excludePayeesAndNotes && topPayees.isNotEmpty()) {
                val payeesArr: JsonArray = buildJsonArray {
                    for (payee in topPayees) {
                        val pct = computePercent(payee.totalNetExpenseMinor, flow.netExpenseMinor)
                        add(
                            buildJsonObject {
                                put("name", payee.displayName)
                                put("visitCount", payee.visitCount)
                                if (!options.percentagesOnly) {
                                    put("netSpend", MoneyFormatter.minorToPlainDecimal(payee.totalNetExpenseMinor))
                                }
                                pct?.let { put("percentOfTotalSpend", it.toDouble()) }
                            },
                        )
                    }
                }
                put("topPayees", payeesArr)
            }
        }
        return prettyJson.encodeToString(root)
    }

    private fun computePercent(numeratorMinor: Long, denominatorMinor: Long): BigDecimal? {
        if (denominatorMinor <= 0L) return null
        return BigDecimal.valueOf(numeratorMinor)
            .multiply(BigDecimal("100"))
            .divide(BigDecimal.valueOf(denominatorMinor), 1, RoundingMode.HALF_UP)
    }

    private fun formatPercentOrDash(pct: BigDecimal?): String =
        pct?.let { "${it.stripTrailingZeros().toPlainString()}%" } ?: "N/A"
}
