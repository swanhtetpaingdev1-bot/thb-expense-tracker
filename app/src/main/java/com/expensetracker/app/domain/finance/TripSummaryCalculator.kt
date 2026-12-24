package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.domain.fx.FxConverter
import java.math.BigDecimal
import java.math.RoundingMode

data class TripSummary(
    val trip: TripEntity,
    val primaryNetSpendMinor: Long,
    val tripCurrencyNetSpendMinor: Long?,
    val transactionCount: Int,
    val budgetUtilizationRatio: Float?,
    val remainingBudgetMinor: Long?,
    val transactions: List<TransactionWithDetails>,
)

object TripSummaryCalculator {
    fun summarize(
        trip: TripEntity,
        allTransactions: List<TransactionWithDetails>,
        primaryCurrencyCode: String,
        ratesByPairKey: Map<String, FxRateCacheEntity>,
    ): TripSummary {
        val tagged = allTransactions.filter { it.transaction.tripId == trip.id }
        val flow = ReportCalculator.computeCashFlow(tagged)
        val primaryNet = flow.netExpenseMinor

        val primaryCode = primaryCurrencyCode.trim().uppercase()
        val tripCode = trip.currencyCode.trim().uppercase()
        val tripRate = ratesByPairKey[FxConverter.pairKey(primaryCode, tripCode)]?.rate

        val tripCurrencyTotal: Long? = if (tripCode == primaryCode) {
            primaryNet
        } else {
            var acc = 0L
            var hasMissingRate = false
            for (detail in tagged) {
                val tx = detail.transaction
                val sign = when (tx.type) {
                    TransactionType.EXPENSE -> 1L
                    TransactionType.REFUND -> -1L
                    TransactionType.INCOME, TransactionType.TRANSFER -> continue
                }
                val inTripCur: Long? = when {
                    tx.originalCurrencyCode.equals(tripCode, ignoreCase = true) && tx.originalAmountMinor != null ->
                        tx.originalAmountMinor
                    tripRate != null && tripRate > 0.0 ->
                        FxConverter.convertPrimaryToQuoteMinor(tx.amountMinor, tripRate)
                    else -> null
                }
                if (inTripCur == null) {
                    hasMissingRate = true
                } else {
                    acc += sign * inTripCur
                }
            }
            if (hasMissingRate && tagged.isNotEmpty() && acc == 0L) null else acc
        }

        val budget = trip.budgetMinor?.takeIf { it > 0L }
        val ratio = budget?.let { lim ->
            BigDecimal.valueOf(primaryNet)
                .divide(BigDecimal.valueOf(lim), 4, RoundingMode.HALF_UP)
                .toFloat()
                .coerceAtLeast(0f)
        }
        val remaining = budget?.let { it - primaryNet }

        return TripSummary(
            trip = trip,
            primaryNetSpendMinor = primaryNet,
            tripCurrencyNetSpendMinor = tripCurrencyTotal,
            transactionCount = tagged.size,
            budgetUtilizationRatio = ratio,
            remainingBudgetMinor = remaining,
            transactions = tagged,
        )
    }
}
