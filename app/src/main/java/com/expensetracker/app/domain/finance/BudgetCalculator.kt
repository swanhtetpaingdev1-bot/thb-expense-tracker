package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.MoneyBucket
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.MoneyPlanPrefs
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class BudgetPeriodWindow(
    val periodKey: String,
    val startDate: LocalDate,
    val endDateInclusive: LocalDate,
    val range: EpochWindow,
    val label: String,
)

data class BudgetStatus(
    val budget: BudgetEntity,
    val window: BudgetPeriodWindow,
    val baseLimitMinor: Long,
    val rolloverDeltaMinor: Long,
    val effectiveLimitMinor: Long,
    val spentMinor: Long,
    val remainingMinor: Long,
    val utilizationRatio: Float,
    val percentUsed: Int,
    val shouldAlert80: Boolean,
    val shouldAlert100: Boolean,
)

data class BucketProgress(
    val bucket: MoneyBucket,
    val targetPct: Int,
    val targetMinor: Long,
    val actualMinor: Long,
    val actualPctOfIncome: Int,
)

data class MoneyPlanSummary(
    val monthlyIncomeMinor: Long,
    val monthlyNetSpendMinor: Long,
    val upcomingBillsAndLoansMinor: Long,
    val remainingSafePoolMinor: Long,
    val dailySafeToSpendMinor: Long,
    val daysRemainingInMonth: Int,
    val bucketRows: List<BucketProgress>,
)

object BudgetCalculator {
    private val json = Json { ignoreUnknownKeys = true }
    private val ymFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val monthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val biweeklyAnchor = LocalDate.of(2024, 1, 1) // Monday anchor for deterministic biweekly windows

    fun parseMonthlyOverrides(rawJson: String?): Map<String, Long> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, Long>>(rawJson)
        }.getOrElse { emptyMap() }
    }

    fun encodeMonthlyOverrides(overrides: Map<String, Long>): String? {
        if (overrides.isEmpty()) return null
        return json.encodeToString(overrides)
    }

    fun periodWindowForDate(
        periodType: BudgetPeriodType,
        date: LocalDate,
        startDayOfMonth: Int = 1,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): BudgetPeriodWindow {
        val safeStartDay = startDayOfMonth.coerceIn(1, 28)
        val (start, endInclusive, key, label) = when (periodType) {
            BudgetPeriodType.WEEKLY -> {
                val s = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val e = s.plusDays(6)
                Quad(s, e, "W-$s", "${s.format(shortDateFormatter)} – ${e.format(shortDateFormatter)}")
            }
            BudgetPeriodType.BIWEEKLY -> {
                val daysBetween = ChronoUnit.DAYS.between(biweeklyAnchor, date)
                val periodIndex = Math.floorDiv(daysBetween, 14L)
                val s = biweeklyAnchor.plusDays(periodIndex * 14L)
                val e = s.plusDays(13)
                Quad(s, e, "B-$s", "${s.format(shortDateFormatter)} – ${e.format(shortDateFormatter)}")
            }
            BudgetPeriodType.SEMI_MONTHLY -> {
                val ym = YearMonth.from(date)
                if (date.dayOfMonth <= 15) {
                    val s = ym.atDay(1)
                    val e = ym.atDay(15)
                    Quad(s, e, "SM-${ym.format(ymFormatter)}-1", "${s.format(shortDateFormatter)} – ${e.format(shortDateFormatter)}")
                } else {
                    val s = ym.atDay(16)
                    val e = ym.atEndOfMonth()
                    Quad(s, e, "SM-${ym.format(ymFormatter)}-2", "${s.format(shortDateFormatter)} – ${e.format(shortDateFormatter)}")
                }
            }
            BudgetPeriodType.MONTHLY -> {
                val s = if (date.dayOfMonth >= safeStartDay) {
                    LocalDate.of(date.year, date.month, safeStartDay)
                } else {
                    val prev = YearMonth.from(date).minusMonths(1)
                    LocalDate.of(prev.year, prev.month, safeStartDay)
                }
                val nextStart = s.plusMonths(1)
                val e = nextStart.minusDays(1)
                val labelText = if (safeStartDay == 1) {
                    YearMonth.from(s).format(monthYearFormatter)
                } else {
                    "${s.format(shortDateFormatter)} – ${e.format(shortDateFormatter)}"
                }
                Quad(s, e, "M-${s.format(ymFormatter)}-D$safeStartDay", labelText)
            }
            BudgetPeriodType.YEARLY -> {
                val s = LocalDate.of(date.year, 1, 1)
                val e = LocalDate.of(date.year, 12, 31)
                Quad(s, e, "Y-${date.year}", date.year.toString())
            }
        }
        val range = EpochWindow(
            startInclusive = start.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            endExclusive = endInclusive.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
        )
        return BudgetPeriodWindow(
            periodKey = key,
            startDate = start,
            endDateInclusive = endInclusive,
            range = range,
            label = label,
        )
    }

    fun previousPeriodWindow(
        periodType: BudgetPeriodType,
        current: BudgetPeriodWindow,
        startDayOfMonth: Int = 1,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): BudgetPeriodWindow = periodWindowForDate(
        periodType = periodType,
        date = current.startDate.minusDays(1),
        startDayOfMonth = startDayOfMonth,
        zoneId = zoneId,
    )

    fun baseLimitForWindow(budget: BudgetEntity, window: BudgetPeriodWindow): Long {
        val overrides = parseMonthlyOverrides(budget.monthlyOverridesJson)
        val ymKey = window.startDate.format(ymFormatter)
        return overrides[ymKey] ?: budget.limitMinor
    }

    /**
     * Computes net expense spent against [budget] inside [window].
     * Strictly excludes TRANSFER and INCOME rows.
     * Refunds subtract from their linked category (or overall budget), restoring budget room.
     */
    fun computeSpentMinor(
        budget: BudgetEntity,
        window: BudgetPeriodWindow,
        transactions: List<TransactionWithDetails>,
        categoriesById: Map<Long, CategoryEntity>,
    ): Long {
        var netSpent = 0L
        for (detail in transactions) {
            val tx = detail.transaction
            if (tx.timestampMillis !in window.range.startInclusive until window.range.endExclusive) {
                continue
            }
            when (tx.type) {
                TransactionType.TRANSFER,
                TransactionType.INCOME,
                -> Unit

                TransactionType.EXPENSE -> {
                    if (tx.isSplit && detail.splits.isNotEmpty()) {
                        for (split in detail.splits) {
                            if (matchesBudget(budget, split.categoryId, split.subCategoryId, categoriesById)) {
                                netSpent += if (split.isRefund) -split.amountMinor else split.amountMinor
                            }
                        }
                    } else {
                        val catId = tx.categoryId ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                        if (matchesBudget(budget, catId, tx.subCategoryId, categoriesById)) {
                            netSpent += tx.amountMinor
                        }
                    }
                }

                TransactionType.REFUND -> {
                    val linkedCatId = tx.refundForCategoryId ?: tx.categoryId ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                    if (matchesBudget(budget, linkedCatId, tx.subCategoryId, categoriesById)) {
                        netSpent -= tx.amountMinor
                    }
                }
            }
        }
        return netSpent
    }

    fun evaluateBudget(
        budget: BudgetEntity,
        transactions: List<TransactionWithDetails>,
        categoriesById: Map<Long, CategoryEntity>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        maxRolloverPeriods: Int = 12,
    ): BudgetStatus {
        val currentWindow = periodWindowForDate(budget.periodType, today, budget.startDayOfMonth, zoneId)
        val baseLimit = baseLimitForWindow(budget, currentWindow)

        var rolloverDelta = 0L
        if (budget.rolloverEnabled) {
            val earliestTxDate = transactions
                .asSequence()
                .filter { it.transaction.type == TransactionType.EXPENSE || it.transaction.type == TransactionType.REFUND }
                .minOfOrNull { Instant.ofEpochMilli(it.transaction.timestampMillis).atZone(zoneId).toLocalDate() }

            if (earliestTxDate != null && earliestTxDate.isBefore(currentWindow.startDate)) {
                val priorWindows = mutableListOf<BudgetPeriodWindow>()
                var cursor = previousPeriodWindow(budget.periodType, currentWindow, budget.startDayOfMonth, zoneId)
                var count = 0
                while (count < maxRolloverPeriods && !cursor.endDateInclusive.isBefore(earliestTxDate)) {
                    priorWindows.add(cursor)
                    cursor = previousPeriodWindow(budget.periodType, cursor, budget.startDayOfMonth, zoneId)
                    count++
                }
                // Walk chronologically from oldest prior period forward so surplus/deficit carries cleanly.
                for (i in priorWindows.lastIndex downTo 0) {
                    val w = priorWindows[i]
                    val periodLimit = baseLimitForWindow(budget, w)
                    val periodSpent = computeSpentMinor(budget, w, transactions, categoriesById)
                    rolloverDelta += (periodLimit - periodSpent)
                }
            }
        }

        val effectiveLimit = baseLimit + rolloverDelta
        val spent = computeSpentMinor(budget, currentWindow, transactions, categoriesById)
        val remaining = effectiveLimit - spent

        val ratio = if (effectiveLimit > 0L) {
            BigDecimal.valueOf(spent)
                .divide(BigDecimal.valueOf(effectiveLimit), 4, RoundingMode.HALF_UP)
                .toFloat()
        } else if (spent > 0L) {
            1f
        } else {
            0f
        }
        val pctUsed = if (effectiveLimit > 0L) {
            BigDecimal.valueOf(spent)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(effectiveLimit), 0, RoundingMode.HALF_UP)
                .toInt()
        } else if (spent > 0L) {
            100
        } else {
            0
        }

        val alert100 = !budget.isArchived &&
            effectiveLimit > 0L &&
            spent >= effectiveLimit &&
            budget.alert100LastPeriodKey != currentWindow.periodKey
        val alert80 = !budget.isArchived &&
            !alert100 &&
            effectiveLimit > 0L &&
            BigDecimal.valueOf(spent).multiply(BigDecimal.valueOf(100)) >=
            BigDecimal.valueOf(effectiveLimit).multiply(BigDecimal.valueOf(80)) &&
            budget.alert80LastPeriodKey != currentWindow.periodKey

        return BudgetStatus(
            budget = budget,
            window = currentWindow,
            baseLimitMinor = baseLimit,
            rolloverDeltaMinor = rolloverDelta,
            effectiveLimitMinor = effectiveLimit,
            spentMinor = spent,
            remainingMinor = remaining,
            utilizationRatio = ratio.coerceAtLeast(0f),
            percentUsed = pctUsed.coerceAtLeast(0),
            shouldAlert80 = alert80,
            shouldAlert100 = alert100,
        )
    }

    fun computeMoneyPlan(
        prefs: MoneyPlanPrefs,
        monthTransactions: List<TransactionWithDetails>,
        budgetStatuses: List<BudgetStatus>,
        activeRecurringRules: List<RecurringRuleEntity>,
        activeLoans: List<LoanWithPayments>,
        categoriesById: Map<Long, CategoryEntity>,
        today: LocalDate = LocalDate.now(),
    ): MoneyPlanSummary {
        val cashFlow = ReportCalculator.computeCashFlow(monthTransactions)
        val ym = YearMonth.from(today)
        val monthEnd = ym.atEndOfMonth()
        val daysRemaining = (ChronoUnit.DAYS.between(today, monthEnd).toInt() + 1).coerceAtLeast(1)

        // Sum upcoming recurring expense occurrences remaining in the current month (today..monthEnd)
        var upcomingBills = 0L
        for (rule in activeRecurringRules) {
            if (rule.isPaused || rule.type != TransactionType.EXPENSE) continue
            val startDue = LocalDate.ofEpochDay(rule.nextDueEpochDay)
            val endRule = rule.endEpochDay?.let { LocalDate.ofEpochDay(it) }
            val dueDates = RecurringScheduleCalculator.generateDueDates(
                startDate = startDue,
                upToInclusive = monthEnd,
                frequency = rule.frequency,
                intervalCount = rule.intervalCount,
                endDate = endRule,
                maxOccurrences = 31,
            )
            for (d in dueDates) {
                if (!d.isBefore(today)) {
                    upcomingBills += rule.amountMinor
                }
            }
        }

        // Sum upcoming named-loan monthly payments due later this month
        for (loanWrap in activeLoans) {
            val loan = loanWrap.loan
            if (loan.isClosed) continue
            val monthlyPay = loan.monthlyPaymentMinor ?: continue
            val dueDay = loan.dueDayOfMonth?.coerceIn(1, ym.lengthOfMonth()) ?: continue
            val dueDate = ym.atDay(dueDay)
            if (!dueDate.isBefore(today) && LoanCalculator.evaluate(loanWrap, today).remainingPrincipalMinor > 0L) {
                upcomingBills += monthlyPay
            }
        }

        // Determine remaining spending pool: prefer active overall monthly budget if present, else income - spend
        val overallBudget = budgetStatuses.firstOrNull {
            !it.budget.isArchived && it.budget.categoryId == null && it.budget.periodType == BudgetPeriodType.MONTHLY
        }
        val baseRemainingPool = if (overallBudget != null) {
            overallBudget.remainingMinor - upcomingBills
        } else {
            val totalBudgeted = budgetStatuses
                .filter { !it.budget.isArchived && it.budget.periodType == BudgetPeriodType.MONTHLY }
                .sumOf { it.effectiveLimitMinor }
            val spendingCap = when {
                cashFlow.totalIncomeMinor > 0L -> cashFlow.totalIncomeMinor
                totalBudgeted > 0L -> totalBudgeted
                else -> 0L
            }
            spendingCap - cashFlow.netExpenseMinor - upcomingBills
        }

        val dailySafe = if (baseRemainingPool > 0L) {
            BigDecimal.valueOf(baseRemainingPool)
                .divide(BigDecimal.valueOf(daysRemaining.toLong()), 0, RoundingMode.HALF_UP)
                .longValueExact()
        } else {
            0L
        }

        // 50/30/20 Needs / Wants / Savings breakdown
        val breakdown = ReportCalculator.computeExpenseBreakdown(monthTransactions, categoriesById)
        var needsActual = 0L
        var wantsActual = 0L
        for (row in breakdown) {
            val bucket = prefs.categoryBucketMap[row.categoryId] ?: MoneyBucket.WANTS
            when (bucket) {
                MoneyBucket.NEEDS -> needsActual += row.netAmountMinor
                MoneyBucket.WANTS -> wantsActual += row.netAmountMinor
                MoneyBucket.SAVINGS -> Unit
            }
        }
        val savingsActual = (cashFlow.totalIncomeMinor - cashFlow.netExpenseMinor).coerceAtLeast(0L)
        val incomeBasis = cashFlow.totalIncomeMinor

        fun pctOfIncome(amount: Long): Int = if (incomeBasis > 0L) {
            BigDecimal.valueOf(amount)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(incomeBasis), 0, RoundingMode.HALF_UP)
                .toInt()
        } else {
            0
        }

        fun targetFor(pct: Int): Long = if (incomeBasis > 0L) {
            BigDecimal.valueOf(incomeBasis)
                .multiply(BigDecimal.valueOf(pct.toLong()))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact()
        } else {
            0L
        }

        val buckets = listOf(
            BucketProgress(MoneyBucket.NEEDS, prefs.needsPct, targetFor(prefs.needsPct), needsActual, pctOfIncome(needsActual)),
            BucketProgress(MoneyBucket.WANTS, prefs.wantsPct, targetFor(prefs.wantsPct), wantsActual, pctOfIncome(wantsActual)),
            BucketProgress(MoneyBucket.SAVINGS, prefs.savingsPct, targetFor(prefs.savingsPct), savingsActual, pctOfIncome(savingsActual)),
        )

        return MoneyPlanSummary(
            monthlyIncomeMinor = cashFlow.totalIncomeMinor,
            monthlyNetSpendMinor = cashFlow.netExpenseMinor,
            upcomingBillsAndLoansMinor = upcomingBills,
            remainingSafePoolMinor = baseRemainingPool,
            dailySafeToSpendMinor = dailySafe,
            daysRemainingInMonth = daysRemaining,
            bucketRows = buckets,
        )
    }

    private fun matchesBudget(
        budget: BudgetEntity,
        categoryId: Long,
        subCategoryId: Long?,
        categoriesById: Map<Long, CategoryEntity>,
    ): Boolean {
        val targetCat = budget.categoryId ?: return true // Overall spending budget
        val resolvedCat = categoriesById[categoryId]
        val parentId = resolvedCat?.parentCategoryId ?: categoryId
        val resolvedSubId = subCategoryId ?: resolvedCat?.takeIf { it.parentCategoryId != null }?.id
        if (parentId != targetCat) return false
        val targetSub = budget.subCategoryId ?: return true
        return resolvedSubId == targetSub
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
