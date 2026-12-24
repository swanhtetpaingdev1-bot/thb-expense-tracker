package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import java.math.BigDecimal
import java.math.RoundingMode

data class PayeeSummary(
    val normalizedKey: String,
    val displayName: String,
    val rawVariants: List<String>,
    val visitCount: Int,
    val totalNetExpenseMinor: Long,
    val totalIncomeMinor: Long,
    val lastVisitMillis: Long,
    val minAmountMinor: Long,
    val maxAmountMinor: Long,
    val avgAmountMinor: Long,
    val latestAmountMinor: Long,
    val priceHistory: List<TransactionWithDetails>,
)

object PayeeStatsCalculator {
    fun normalizeKey(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").lowercase()

    fun buildSummaries(transactions: List<TransactionWithDetails>): List<PayeeSummary> {
        val grouped = linkedMapOf<String, MutableList<TransactionWithDetails>>()
        for (detail in transactions) {
            val raw = detail.transaction.payeeName?.trim().orEmpty()
            if (raw.isEmpty()) continue
            val key = normalizeKey(raw)
            grouped.getOrPut(key) { mutableListOf() }.add(detail)
        }

        return grouped.entries.map { (key, list) ->
            val sortedDesc = list.sortedWith(
                compareByDescending<TransactionWithDetails> { it.transaction.timestampMillis }
                    .thenByDescending { it.transaction.id },
            )
            val variants = sortedDesc
                .mapNotNull { it.transaction.payeeName?.trim()?.takeIf { n -> n.isNotEmpty() } }
            val displayName = variants
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key ?: variants.first()

            val flow = ReportCalculator.computeCashFlow(sortedDesc)
            val expenseAmounts = sortedDesc
                .filter { it.transaction.type == TransactionType.EXPENSE }
                .map { it.transaction.amountMinor }
            val priceAmounts = if (expenseAmounts.isNotEmpty()) {
                expenseAmounts
            } else {
                sortedDesc.map { it.transaction.amountMinor }
            }

            val sumAmt = priceAmounts.sum()
            val avgAmt = if (priceAmounts.isNotEmpty()) {
                BigDecimal.valueOf(sumAmt)
                    .divide(BigDecimal.valueOf(priceAmounts.size.toLong()), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            } else {
                0L
            }

            PayeeSummary(
                normalizedKey = key,
                displayName = displayName,
                rawVariants = variants.distinct(),
                visitCount = sortedDesc.size,
                totalNetExpenseMinor = flow.netExpenseMinor,
                totalIncomeMinor = flow.totalIncomeMinor,
                lastVisitMillis = sortedDesc.first().transaction.timestampMillis,
                minAmountMinor = priceAmounts.minOrNull() ?: 0L,
                maxAmountMinor = priceAmounts.maxOrNull() ?: 0L,
                avgAmountMinor = avgAmt,
                latestAmountMinor = priceAmounts.firstOrNull() ?: 0L,
                priceHistory = sortedDesc,
            )
        }.sortedWith(
            compareByDescending<PayeeSummary> { it.totalNetExpenseMinor }
                .thenByDescending { it.visitCount }
                .thenBy { it.displayName.lowercase() },
        )
    }
}
