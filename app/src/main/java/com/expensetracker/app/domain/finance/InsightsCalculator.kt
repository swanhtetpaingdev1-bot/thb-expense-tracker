package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class CreepingCategoryInsight(
    val categoryId: Long,
    val categoryName: String,
    val currentNetMinor: Long,
    val baselineAvgMinor: Long,
    val increaseMinor: Long,
    val increasePercent: Int,
)

data class RepeatChargeCandidate(
    val payeeName: String,
    val typicalAmountMinor: Long,
    val occurrenceCount: Int,
    val averageIntervalDays: Int,
    val suggestedFrequency: RecurringFrequency,
    val accountId: Long,
    val categoryId: Long?,
)

data class BudgetPaceInsight(
    val budgetId: Long,
    val budgetName: String,
    val spentMinor: Long,
    val effectiveLimitMinor: Long,
    val projectedEndMinor: Long,
    val projectedOverrunMinor: Long,
    val periodLabel: String,
)

data class ReportsInsights(
    val creepingCategories: List<CreepingCategoryInsight> = emptyList(),
    val repeatCharges: List<RepeatChargeCandidate> = emptyList(),
    val budgetPaceWarnings: List<BudgetPaceInsight> = emptyList(),
) {
    val isEmpty: Boolean
        get() = creepingCategories.isEmpty() && repeatCharges.isEmpty() && budgetPaceWarnings.isEmpty()
}

object InsightsCalculator {
    private const val MIN_CREEP_DELTA_MINOR = 20_000L // ฿200 minimum increase to avoid noise
    private const val MIN_CREEP_PERCENT = 20

    fun compute(
        allTransactions: List<TransactionWithDetails>,
        currentPeriodTransactions: List<TransactionWithDetails>,
        previousPeriodTransactions: List<TransactionWithDetails>?,
        budgetStatuses: List<BudgetStatus>,
        existingRecurringRules: List<RecurringRuleEntity>,
        categoriesById: Map<Long, CategoryEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ReportsInsights {
        val creeping = detectCreepingCategories(
            allTransactions = allTransactions,
            currentPeriodTransactions = currentPeriodTransactions,
            previousPeriodTransactions = previousPeriodTransactions,
            categoriesById = categoriesById,
            today = today,
            zoneId = zoneId,
        )
        val repeats = detectRepeatCharges(
            allTransactions = allTransactions,
            existingRecurringRules = existingRecurringRules,
            zoneId = zoneId,
        )
        val pace = detectBudgetPaceOverruns(
            budgetStatuses = budgetStatuses,
            today = today,
        )
        return ReportsInsights(
            creepingCategories = creeping,
            repeatCharges = repeats,
            budgetPaceWarnings = pace,
        )
    }

    fun detectCreepingCategories(
        allTransactions: List<TransactionWithDetails>,
        currentPeriodTransactions: List<TransactionWithDetails>,
        previousPeriodTransactions: List<TransactionWithDetails>?,
        categoriesById: Map<Long, CategoryEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<CreepingCategoryInsight> {
        val currentByCat = ReportCalculator.computeExpenseBreakdown(currentPeriodTransactions, categoriesById)
            .associateBy { it.categoryId }
        if (currentByCat.isEmpty()) return emptyList()

        // Compute trailing 3 complete months average per category; fall back to previousPeriodTransactions if sparse.
        val ym = YearMonth.from(today)
        val trailingMonthMaps = (1L..3L).map { back ->
            val range = PeriodWindowCalculator.monthRange(ym.minusMonths(back), zoneId)
            val txs = allTransactions.filter {
                it.transaction.timestampMillis in range.startInclusive until range.endExclusive
            }
            ReportCalculator.computeExpenseBreakdown(txs, categoriesById).associate { it.categoryId to it.netAmountMinor }
        }.filter { it.isNotEmpty() }

        val prevSingleMap = previousPeriodTransactions?.let {
            ReportCalculator.computeExpenseBreakdown(it, categoriesById).associate { r -> r.categoryId to r.netAmountMinor }
        }.orEmpty()

        val results = mutableListOf<CreepingCategoryInsight>()
        for ((catId, row) in currentByCat) {
            val baselineMinor = if (trailingMonthMaps.size >= 2) {
                val sum = trailingMonthMaps.sumOf { it[catId] ?: 0L }
                BigDecimal.valueOf(sum)
                    .divide(BigDecimal.valueOf(trailingMonthMaps.size.toLong()), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            } else {
                prevSingleMap[catId] ?: 0L
            }
            if (baselineMinor <= 0L) continue

            val delta = row.netAmountMinor - baselineMinor
            if (delta < MIN_CREEP_DELTA_MINOR) continue

            val pct = BigDecimal.valueOf(delta)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(baselineMinor), 0, RoundingMode.HALF_UP)
                .toInt()
            if (pct >= MIN_CREEP_PERCENT) {
                results.add(
                    CreepingCategoryInsight(
                        categoryId = catId,
                        categoryName = row.name,
                        currentNetMinor = row.netAmountMinor,
                        baselineAvgMinor = baselineMinor,
                        increaseMinor = delta,
                        increasePercent = pct,
                    ),
                )
            }
        }
        return results.sortedByDescending { it.increaseMinor }.take(5)
    }

    fun detectRepeatCharges(
        allTransactions: List<TransactionWithDetails>,
        existingRecurringRules: List<RecurringRuleEntity>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<RepeatChargeCandidate> {
        val existingRulePayees = existingRecurringRules
            .filter { !it.isPaused }
            .mapNotNull { it.payeeName?.takeIf { p -> p.isNotBlank() } }
            .map { PayeeStatsCalculator.normalizeKey(it) }
            .toSet()

        val expensesWithPayee = allTransactions
            .map { it.transaction }
            .filter {
                it.type == TransactionType.EXPENSE &&
                    it.recurringRuleId == null &&
                    !it.payeeName.isNullOrBlank() &&
                    !(it.note?.startsWith("Transfer fee:") ?: false)
            }
            .groupBy { PayeeStatsCalculator.normalizeKey(it.payeeName.orEmpty()) }

        val candidates = mutableListOf<RepeatChargeCandidate>()
        for ((normPayee, txs) in expensesWithPayee) {
            if (normPayee in existingRulePayees) continue
            if (txs.size < 2) continue

            // Cluster by similar amount (within 5% tolerance using BigDecimal)
            val sortedByTime = txs.sortedBy { it.timestampMillis }
            val clusters = mutableListOf<MutableList<com.expensetracker.app.data.local.entity.TransactionEntity>>()
            for (tx in sortedByTime) {
                val match = clusters.firstOrNull { cluster ->
                    val ref = BigDecimal.valueOf(cluster.first().amountMinor)
                    val diff = BigDecimal.valueOf(tx.amountMinor).subtract(ref).abs()
                    val threshold = ref.multiply(BigDecimal("0.05"))
                    diff <= threshold
                }
                if (match != null) {
                    match.add(tx)
                } else {
                    clusters.add(mutableListOf(tx))
                }
            }

            val bestCluster = clusters.filter { it.size >= 2 }.maxByOrNull { it.size } ?: continue
            val dates = bestCluster.map {
                Instant.ofEpochMilli(it.timestampMillis).atZone(zoneId).toLocalDate()
            }.distinct().sorted()
            if (dates.size < 2) continue

            val gaps = (1 until dates.size).map { idx ->
                ChronoUnit.DAYS.between(dates[idx - 1], dates[idx]).toInt()
            }.filter { it >= 5 }
            if (gaps.isEmpty()) continue

            val avgGap = BigDecimal.valueOf(gaps.sum().toLong())
                .divide(BigDecimal.valueOf(gaps.size.toLong()), 0, RoundingMode.HALF_UP)
                .toInt()
            if (avgGap < 6) continue

            val suggestedFreq = when {
                avgGap <= 10 -> RecurringFrequency.WEEKLY
                avgGap <= 45 -> RecurringFrequency.MONTHLY
                else -> RecurringFrequency.YEARLY
            }
            val latest = bestCluster.last()
            val avgAmount = BigDecimal.valueOf(bestCluster.sumOf { it.amountMinor })
                .divide(BigDecimal.valueOf(bestCluster.size.toLong()), 0, RoundingMode.HALF_UP)
                .longValueExact()

            candidates.add(
                RepeatChargeCandidate(
                    payeeName = latest.payeeName.orEmpty().trim(),
                    typicalAmountMinor = avgAmount,
                    occurrenceCount = bestCluster.size,
                    averageIntervalDays = avgGap,
                    suggestedFrequency = suggestedFreq,
                    accountId = latest.accountId,
                    categoryId = latest.categoryId,
                ),
            )
        }
        return candidates.sortedByDescending { it.occurrenceCount }.take(5)
    }

    fun detectBudgetPaceOverruns(
        budgetStatuses: List<BudgetStatus>,
        today: LocalDate = LocalDate.now(),
    ): List<BudgetPaceInsight> {
        val warnings = mutableListOf<BudgetPaceInsight>()
        for (status in budgetStatuses) {
            if (status.budget.isArchived || status.effectiveLimitMinor <= 0L || status.spentMinor <= 0L) continue
            val totalDays = (ChronoUnit.DAYS.between(status.window.startDate, status.window.endDateInclusive).toInt() + 1)
                .coerceAtLeast(1)
            val elapsedDays = (ChronoUnit.DAYS.between(status.window.startDate, today).toInt() + 1)
                .coerceIn(1, totalDays)

            val projected = BigDecimal.valueOf(status.spentMinor)
                .multiply(BigDecimal.valueOf(totalDays.toLong()))
                .divide(BigDecimal.valueOf(elapsedDays.toLong()), 0, RoundingMode.HALF_UP)
                .longValueExact()

            if (projected > status.effectiveLimitMinor) {
                warnings.add(
                    BudgetPaceInsight(
                        budgetId = status.budget.id,
                        budgetName = status.budget.name,
                        spentMinor = status.spentMinor,
                        effectiveLimitMinor = status.effectiveLimitMinor,
                        projectedEndMinor = projected,
                        projectedOverrunMinor = projected - status.effectiveLimitMinor,
                        periodLabel = status.window.label,
                    ),
                )
            }
        }
        return warnings.sortedByDescending { it.projectedOverrunMinor }.take(5)
    }
}
