package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.domain.fx.FxConverter
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class HoldingValuation(
    val holding: InvestmentHoldingEntity,
    val unrealizedGainMinor: Long,
    val unrealizedGainPct: Double?,
    val primaryCurrencyValueMinor: Long?,
    val missingFxRate: Boolean,
)

data class NetWorthSummary(
    val accountsTotalMinor: Long = 0L,
    val potsTotalMinor: Long = 0L,
    val holdingsTotalPrimaryMinor: Long = 0L,
    val lentRemainingMinor: Long = 0L,
    val borrowedRemainingMinor: Long = 0L,
    val loansIncluded: Boolean = true,
    val loansNetMinor: Long = 0L,
    val totalNetWorthMinor: Long = 0L,
    val holdingValuations: List<HoldingValuation> = emptyList(),
    val missingFxCurrencies: List<String> = emptyList(),
)

data class TrailingMonthlyAverages(
    val monthsSampled: Int = 0,
    val avgMonthlyIncomeMinor: Long = 0L,
    val avgMonthlyExpenseMinor: Long = 0L,
    val avgMonthlySavingsMinor: Long = 0L,
    val trailingSavingsRatePct: Double? = null,
)

data class FiProjectionInput(
    val currentNetWorthMinor: Long,
    val monthlyExpensesMinor: Long,
    val monthlySavingsMinor: Long,
    val expectedAnnualReturnPct: Double = 7.0,
    val safeWithdrawalRatePct: Double = 4.0,
    val currentAge: Int? = null,
    val targetFiAge: Int? = null,
)

data class FiProjectionResult(
    val annualExpensesMinor: Long,
    val fiNumberMinor: Long?,
    val fiProgressFraction: Float,
    val isAlreadyFi: Boolean,
    val yearsToFi: Double?,
    val cappedOverMaxYears: Boolean,
    val coastFiNumberMinor: Long?,
    val isCoastFiReached: Boolean,
    val impliedSavingsRatePct: Double?,
)

/**
 * Pure BigDecimal Net Worth & Path-to-FI calculator.
 * Canonical FX rate direction matches FxRateCacheEntity: `1 primary (THB) = rate quoteCurrency`,
 * so converting a foreign value back to primary uses `value / rate`.
 */
object FiCalculator {
    private const val MAX_PROJECTION_MONTHS = 1200 // 100 years cap

    fun computeNetWorth(
        accountsWithBalances: List<AccountWithBalance>,
        holdings: List<InvestmentHoldingEntity>,
        loanSummaries: List<LoanSummary>,
        includeLoans: Boolean,
        primaryCurrencyCode: String,
        ratesByPairKey: Map<String, FxRateCacheEntity>,
    ): NetWorthSummary {
        val primaryCode = primaryCurrencyCode.trim().uppercase().ifBlank { "THB" }
        val missingCurrencies = linkedSetOf<String>()

        var accountsTotal = 0L
        var potsTotal = 0L
        accountsWithBalances.filter { !it.account.isArchived }.forEach { item ->
            val cur = item.account.currencyCode.trim().uppercase().ifBlank { primaryCode }
            val converted = convertToPrimaryOrNull(item.currentBalanceMinor, cur, primaryCode, ratesByPairKey)
            if (converted != null) {
                accountsTotal += converted
                if (item.account.isPot) potsTotal += converted
            } else {
                missingCurrencies.add(cur)
            }
        }

        var holdingsTotal = 0L
        val valuations = holdings.map { h ->
            val cur = h.currencyCode.trim().uppercase().ifBlank { primaryCode }
            val gainMinor = h.currentValueMinor - h.costBasisMinor
            val gainPct = if (h.costBasisMinor > 0L) {
                BigDecimal.valueOf(gainMinor)
                    .multiply(BigDecimal("100"))
                    .divide(BigDecimal.valueOf(h.costBasisMinor), 2, RoundingMode.HALF_UP)
                    .toDouble()
            } else {
                null
            }
            val converted = convertToPrimaryOrNull(h.currentValueMinor, cur, primaryCode, ratesByPairKey)
            val missing = converted == null
            if (missing) {
                missingCurrencies.add(cur)
            } else {
                holdingsTotal += converted!!
            }
            HoldingValuation(
                holding = h,
                unrealizedGainMinor = gainMinor,
                unrealizedGainPct = gainPct,
                primaryCurrencyValueMinor = converted,
                missingFxRate = missing,
            )
        }

        val activeLoans = loanSummaries.filter { !it.loanWithPayments.loan.isClosed }
        val lentRemaining = activeLoans
            .filter { it.loanWithPayments.loan.kind == LoanKind.LEND }
            .sumOf { it.remainingPrincipalMinor }
        val borrowedRemaining = activeLoans
            .filter { it.loanWithPayments.loan.kind != LoanKind.LEND }
            .sumOf { it.remainingPrincipalMinor }
        val loansNet = if (includeLoans) lentRemaining - borrowedRemaining else 0L

        return NetWorthSummary(
            accountsTotalMinor = accountsTotal,
            potsTotalMinor = potsTotal,
            holdingsTotalPrimaryMinor = holdingsTotal,
            lentRemainingMinor = lentRemaining,
            borrowedRemainingMinor = borrowedRemaining,
            loansIncluded = includeLoans,
            loansNetMinor = loansNet,
            totalNetWorthMinor = accountsTotal + holdingsTotal + loansNet,
            holdingValuations = valuations,
            missingFxCurrencies = missingCurrencies.toList(),
        )
    }

    private fun convertToPrimaryOrNull(
        valueMinor: Long,
        currencyCode: String,
        primaryCode: String,
        ratesByPairKey: Map<String, FxRateCacheEntity>,
    ): Long? {
        if (currencyCode.equals(primaryCode, ignoreCase = true)) return valueMinor
        val rate = ratesByPairKey[FxConverter.pairKey(primaryCode, currencyCode)]?.rate
        if (rate == null || rate <= 0.0 || rate.isNaN() || rate.isInfinite()) return null
        return runCatching {
            FxConverter.convertForeignToPrimaryMinor(valueMinor, rate)
        }.getOrNull()
    }

    fun estimateTrailingMonthlyAverages(
        transactions: List<TransactionWithDetails>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        maxMonths: Int = 3,
    ): TrailingMonthlyAverages {
        val currentYm = YearMonth.from(today)
        var totalIncome = BigDecimal.ZERO
        var totalExpense = BigDecimal.ZERO
        var activeMonths = 0

        for (i in 0 until maxMonths.coerceAtLeast(1)) {
            val ym = currentYm.minusMonths(i.toLong())
            val range = PeriodWindowCalculator.monthRange(ym, zoneId)
            val monthTx = transactions.filter {
                it.transaction.timestampMillis in range.startInclusive until range.endExclusive
            }
            val hasCashFlowTx = monthTx.any { it.transaction.type != TransactionType.TRANSFER }
            if (hasCashFlowTx) {
                val flow = ReportCalculator.computeCashFlow(monthTx)
                totalIncome = totalIncome.add(BigDecimal.valueOf(flow.totalIncomeMinor))
                totalExpense = totalExpense.add(BigDecimal.valueOf(flow.netExpenseMinor))
                activeMonths += 1
            }
        }

        val divisor = BigDecimal.valueOf(activeMonths.coerceAtLeast(1).toLong())
        val avgIncome = totalIncome.divide(divisor, 0, RoundingMode.HALF_UP).longValueExact()
        val avgExpense = totalExpense.divide(divisor, 0, RoundingMode.HALF_UP).longValueExact()
        val avgSavings = avgIncome - avgExpense
        val ratePct = if (avgIncome > 0L) {
            BigDecimal.valueOf(avgSavings)
                .multiply(BigDecimal("100"))
                .divide(BigDecimal.valueOf(avgIncome), 1, RoundingMode.HALF_UP)
                .toDouble()
        } else {
            null
        }

        return TrailingMonthlyAverages(
            monthsSampled = activeMonths,
            avgMonthlyIncomeMinor = avgIncome,
            avgMonthlyExpenseMinor = avgExpense,
            avgMonthlySavingsMinor = avgSavings,
            trailingSavingsRatePct = ratePct,
        )
    }

    fun projectFi(input: FiProjectionInput): FiProjectionResult {
        val annualExpenses = BigDecimal.valueOf(input.monthlyExpensesMinor.coerceAtLeast(0L))
            .multiply(BigDecimal("12"))
        val annualExpensesMinor = annualExpenses.longValueExact()

        val impliedIncome = input.monthlyExpensesMinor.coerceAtLeast(0L) + input.monthlySavingsMinor
        val impliedSavingsRate = if (impliedIncome > 0L) {
            BigDecimal.valueOf(input.monthlySavingsMinor)
                .multiply(BigDecimal("100"))
                .divide(BigDecimal.valueOf(impliedIncome), 1, RoundingMode.HALF_UP)
                .toDouble()
        } else {
            null
        }

        if (annualExpensesMinor <= 0L || !input.safeWithdrawalRatePct.isFinite() || input.safeWithdrawalRatePct <= 0.0) {
            return FiProjectionResult(
                annualExpensesMinor = annualExpensesMinor,
                fiNumberMinor = null,
                fiProgressFraction = 0f,
                isAlreadyFi = false,
                yearsToFi = null,
                cappedOverMaxYears = false,
                coastFiNumberMinor = null,
                isCoastFiReached = false,
                impliedSavingsRatePct = impliedSavingsRate,
            )
        }

        val swrFraction = BigDecimal.valueOf(input.safeWithdrawalRatePct)
            .divide(BigDecimal("100"), 10, RoundingMode.HALF_UP)
        val fiNumberBd = annualExpenses.divide(swrFraction, 0, RoundingMode.HALF_UP)
        val fiNumberMinor = fiNumberBd.toLong()
        val currentBd = BigDecimal.valueOf(input.currentNetWorthMinor)
        val isAlreadyFi = currentBd >= fiNumberBd
        val progress = if (fiNumberMinor > 0L) {
            currentBd.divide(fiNumberBd, 4, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

        val coastFiMinor: Long? = if (
            input.currentAge != null &&
            input.targetFiAge != null &&
            input.targetFiAge > input.currentAge &&
            input.expectedAnnualReturnPct.isFinite() &&
            input.expectedAnnualReturnPct > -100.0
        ) {
            val years = (input.targetFiAge - input.currentAge).coerceIn(1, 100)
            val annualRate = BigDecimal.valueOf(input.expectedAnnualReturnPct)
                .divide(BigDecimal("100"), 10, RoundingMode.HALF_UP)
            val factor = BigDecimal.ONE.add(annualRate).pow(years)
            if (factor > BigDecimal.ZERO) {
                fiNumberBd.divide(factor, 0, RoundingMode.HALF_UP).toLong()
            } else {
                null
            }
        } else {
            null
        }
        val isCoastFiReached = coastFiMinor != null && input.currentNetWorthMinor >= coastFiMinor

        if (isAlreadyFi) {
            return FiProjectionResult(
                annualExpensesMinor = annualExpensesMinor,
                fiNumberMinor = fiNumberMinor,
                fiProgressFraction = 1f,
                isAlreadyFi = true,
                yearsToFi = 0.0,
                cappedOverMaxYears = false,
                coastFiNumberMinor = coastFiMinor,
                isCoastFiReached = isCoastFiReached,
                impliedSavingsRatePct = impliedSavingsRate,
            )
        }

        if (!input.expectedAnnualReturnPct.isFinite() || input.expectedAnnualReturnPct <= -100.0) {
            return FiProjectionResult(
                annualExpensesMinor = annualExpensesMinor,
                fiNumberMinor = fiNumberMinor,
                fiProgressFraction = progress,
                isAlreadyFi = false,
                yearsToFi = null,
                cappedOverMaxYears = false,
                coastFiNumberMinor = coastFiMinor,
                isCoastFiReached = isCoastFiReached,
                impliedSavingsRatePct = impliedSavingsRate,
            )
        }

        // If savings <= 0 and either return <= 0 or net worth <= 0, FI is unreachable.
        val monthlySavingsBd = BigDecimal.valueOf(input.monthlySavingsMinor)
        if (input.monthlySavingsMinor <= 0L && (input.expectedAnnualReturnPct <= 0.0 || input.currentNetWorthMinor <= 0L)) {
            return FiProjectionResult(
                annualExpensesMinor = annualExpensesMinor,
                fiNumberMinor = fiNumberMinor,
                fiProgressFraction = progress,
                isAlreadyFi = false,
                yearsToFi = null,
                cappedOverMaxYears = false,
                coastFiNumberMinor = coastFiMinor,
                isCoastFiReached = isCoastFiReached,
                impliedSavingsRatePct = impliedSavingsRate,
            )
        }

        // Exact monthly compounding rate: (1 + r)^(1/12) - 1, computed safely in Double only when non-zero,
        // applied with BigDecimal rounding to avoid drift and prevent NaN/Infinity.
        val monthlyRateBd = if (input.expectedAnnualReturnPct == 0.0) {
            BigDecimal.ZERO
        } else {
            val nominalMonthly = Math.pow(1.0 + input.expectedAnnualReturnPct / 100.0, 1.0 / 12.0) - 1.0
            if (nominalMonthly.isFinite()) BigDecimal.valueOf(nominalMonthly) else BigDecimal.ZERO
        }

        var balance = currentBd
        var months = 0
        while (balance < fiNumberBd && months < MAX_PROJECTION_MONTHS) {
            balance = balance.multiply(BigDecimal.ONE.add(monthlyRateBd))
                .add(monthlySavingsBd)
                .setScale(2, RoundingMode.HALF_UP)
            months += 1
        }

        return if (balance >= fiNumberBd) {
            val years = BigDecimal.valueOf(months.toLong())
                .divide(BigDecimal("12"), 1, RoundingMode.HALF_UP)
                .toDouble()
            FiProjectionResult(
                annualExpensesMinor = annualExpensesMinor,
                fiNumberMinor = fiNumberMinor,
                fiProgressFraction = progress,
                isAlreadyFi = false,
                yearsToFi = years,
                cappedOverMaxYears = false,
                coastFiNumberMinor = coastFiMinor,
                isCoastFiReached = isCoastFiReached,
                impliedSavingsRatePct = impliedSavingsRate,
            )
        } else {
            FiProjectionResult(
                annualExpensesMinor = annualExpensesMinor,
                fiNumberMinor = fiNumberMinor,
                fiProgressFraction = progress,
                isAlreadyFi = false,
                yearsToFi = null,
                cappedOverMaxYears = true,
                coastFiNumberMinor = coastFiMinor,
                isCoastFiReached = isCoastFiReached,
                impliedSavingsRatePct = impliedSavingsRate,
            )
        }
    }
}
