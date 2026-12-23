package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.LoanWithPayments
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

data class LoanPaymentSplit(
    val principalPortionMinor: Long,
    val interestPortionMinor: Long,
)

data class LoanSummary(
    val loanWithPayments: LoanWithPayments,
    val totalPaidMinor: Long,
    val totalPrincipalPaidMinor: Long,
    val totalInterestPaidMinor: Long,
    val remainingPrincipalMinor: Long,
    val progressFraction: Float,
    val projectedPayoffDate: LocalDate?,
    val projectedMonthsRemaining: Int?,
)

object LoanCalculator {
    private const val MAX_AMORTIZATION_MONTHS = 600

    /**
     * Computes suggested interest and principal portions for a payment using BigDecimal.
     */
    fun suggestPaymentSplit(
        remainingPrincipalMinor: Long,
        paymentAmountMinor: Long,
        annualInterestRatePct: Double?,
    ): LoanPaymentSplit {
        if (paymentAmountMinor <= 0L) return LoanPaymentSplit(0L, 0L)
        val ratePct = annualInterestRatePct?.takeIf { it > 0.0 } ?: 0.0
        if (ratePct == 0.0 || remainingPrincipalMinor <= 0L) {
            val principal = paymentAmountMinor.coerceAtMost(remainingPrincipalMinor.coerceAtLeast(0L))
            return LoanPaymentSplit(principalPortionMinor = principal, interestPortionMinor = paymentAmountMinor - principal)
        }
        val monthlyRate = BigDecimal.valueOf(ratePct)
            .divide(BigDecimal("1200"), 10, RoundingMode.HALF_UP)
        val monthlyInterest = BigDecimal.valueOf(remainingPrincipalMinor)
            .multiply(monthlyRate)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
            .coerceAtLeast(0L)
        val interestPortion = monthlyInterest.coerceAtMost(paymentAmountMinor)
        val principalPortion = (paymentAmountMinor - interestPortion).coerceAtMost(remainingPrincipalMinor)
        return LoanPaymentSplit(
            principalPortionMinor = principalPortion,
            interestPortionMinor = paymentAmountMinor - principalPortion,
        )
    }

    fun evaluate(
        loanWithPayments: LoanWithPayments,
        today: LocalDate = LocalDate.now(),
    ): LoanSummary {
        val loan = loanWithPayments.loan
        val totalPaid = loanWithPayments.payments.sumOf { it.amountMinor }
        val totalPrincipalPaid = loanWithPayments.payments.sumOf { it.principalPortionMinor }
        val totalInterestPaid = loanWithPayments.payments.sumOf { it.interestPortionMinor }
        val remaining = (loan.principalMinor - totalPrincipalPaid).coerceAtLeast(0L)
        val progress = if (loan.principalMinor > 0L) {
            (totalPrincipalPaid.toFloat() / loan.principalMinor.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }

        val monthlyPayment = loan.monthlyPaymentMinor?.takeIf { it > 0L }
        val monthsRemaining = if (loan.isClosed || remaining == 0L) {
            0
        } else if (monthlyPayment != null) {
            projectMonthsToPayoff(remaining, monthlyPayment, loan.interestRateAnnualPct)
        } else {
            null
        }

        val projectedDate = when {
            loan.isClosed || remaining == 0L -> today
            monthsRemaining != null -> today.plusMonths(monthsRemaining.toLong())
            loan.dueEpochDay != null -> LocalDate.ofEpochDay(loan.dueEpochDay)
            else -> null
        }

        return LoanSummary(
            loanWithPayments = loanWithPayments,
            totalPaidMinor = totalPaid,
            totalPrincipalPaidMinor = totalPrincipalPaid,
            totalInterestPaidMinor = totalInterestPaid,
            remainingPrincipalMinor = remaining,
            progressFraction = progress,
            projectedPayoffDate = projectedDate,
            projectedMonthsRemaining = monthsRemaining,
        )
    }

    fun projectMonthsToPayoff(
        remainingPrincipalMinor: Long,
        monthlyPaymentMinor: Long,
        annualInterestRatePct: Double?,
    ): Int? {
        if (remainingPrincipalMinor <= 0L) return 0
        if (monthlyPaymentMinor <= 0L) return null
        val ratePct = annualInterestRatePct?.takeIf { it > 0.0 } ?: 0.0
        if (ratePct == 0.0) {
            return BigDecimal.valueOf(remainingPrincipalMinor)
                .divide(BigDecimal.valueOf(monthlyPaymentMinor), 0, RoundingMode.CEILING)
                .toInt()
        }

        val monthlyRate = BigDecimal.valueOf(ratePct)
            .divide(BigDecimal("1200"), 10, RoundingMode.HALF_UP)
        var balance = BigDecimal.valueOf(remainingPrincipalMinor)
        val payment = BigDecimal.valueOf(monthlyPaymentMinor)
        var months = 0
        while (balance > BigDecimal.ZERO && months < MAX_AMORTIZATION_MONTHS) {
            val interest = balance.multiply(monthlyRate).setScale(0, RoundingMode.HALF_UP)
            val principalPay = payment.subtract(interest)
            if (principalPay <= BigDecimal.ZERO) {
                return null // Payment does not cover interest; will never amortize
            }
            balance = balance.subtract(principalPay)
            months++
        }
        return if (balance <= BigDecimal.ZERO) months else null
    }
}
