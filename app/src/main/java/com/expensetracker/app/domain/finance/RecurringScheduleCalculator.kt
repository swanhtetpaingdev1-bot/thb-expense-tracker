package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

data class SubscriptionSummary(
    val activeCount: Int,
    val normalizedMonthlyMinor: Long,
    val normalizedYearlyMinor: Long,
)

object RecurringScheduleCalculator {
    fun nextOccurrence(
        date: LocalDate,
        frequency: RecurringFrequency,
        intervalCount: Int = 1,
    ): LocalDate {
        val step = intervalCount.coerceAtLeast(1).toLong()
        return when (frequency) {
            RecurringFrequency.DAILY -> date.plusDays(step)
            RecurringFrequency.WEEKLY -> date.plusWeeks(step)
            RecurringFrequency.MONTHLY -> date.plusMonths(step)
            RecurringFrequency.YEARLY -> date.plusYears(step)
        }
    }

    /**
     * Generates all due occurrence dates from [startDate] through [upToInclusive], respecting optional [endDate].
     */
    fun generateDueDates(
        startDate: LocalDate,
        upToInclusive: LocalDate,
        frequency: RecurringFrequency,
        intervalCount: Int = 1,
        endDate: LocalDate? = null,
        maxOccurrences: Int = 120,
    ): List<LocalDate> {
        val capDate = if (endDate != null && endDate.isBefore(upToInclusive)) endDate else upToInclusive
        if (startDate.isAfter(capDate)) return emptyList()
        val result = mutableListOf<LocalDate>()
        var cursor = startDate
        var safety = 0
        while (!cursor.isAfter(capDate) && safety < maxOccurrences) {
            result.add(cursor)
            cursor = nextOccurrence(cursor, frequency, intervalCount)
            safety++
        }
        return result
    }

    /**
     * Exact BigDecimal monthly normalized cost (minor units).
     */
    fun monthlyNormalizedMinor(
        amountMinor: Long,
        frequency: RecurringFrequency,
        intervalCount: Int = 1,
    ): Long {
        if (amountMinor <= 0L) return 0L
        val amt = BigDecimal.valueOf(amountMinor)
        val interval = BigDecimal.valueOf(intervalCount.coerceAtLeast(1).toLong())
        val monthly = when (frequency) {
            RecurringFrequency.DAILY ->
                amt.multiply(BigDecimal("365")).divide(BigDecimal("12").multiply(interval), 0, RoundingMode.HALF_UP)
            RecurringFrequency.WEEKLY ->
                amt.multiply(BigDecimal("52")).divide(BigDecimal("12").multiply(interval), 0, RoundingMode.HALF_UP)
            RecurringFrequency.MONTHLY ->
                amt.divide(interval, 0, RoundingMode.HALF_UP)
            RecurringFrequency.YEARLY ->
                amt.divide(BigDecimal("12").multiply(interval), 0, RoundingMode.HALF_UP)
        }
        return monthly.longValueExact()
    }

    /**
     * Exact BigDecimal yearly normalized cost (minor units).
     */
    fun yearlyNormalizedMinor(
        amountMinor: Long,
        frequency: RecurringFrequency,
        intervalCount: Int = 1,
    ): Long {
        if (amountMinor <= 0L) return 0L
        val amt = BigDecimal.valueOf(amountMinor)
        val interval = BigDecimal.valueOf(intervalCount.coerceAtLeast(1).toLong())
        val yearly = when (frequency) {
            RecurringFrequency.DAILY ->
                amt.multiply(BigDecimal("365")).divide(interval, 0, RoundingMode.HALF_UP)
            RecurringFrequency.WEEKLY ->
                amt.multiply(BigDecimal("52")).divide(interval, 0, RoundingMode.HALF_UP)
            RecurringFrequency.MONTHLY ->
                amt.multiply(BigDecimal("12")).divide(interval, 0, RoundingMode.HALF_UP)
            RecurringFrequency.YEARLY ->
                amt.divide(interval, 0, RoundingMode.HALF_UP)
        }
        return yearly.longValueExact()
    }

    fun summarizeSubscriptions(rules: List<RecurringRuleEntity>): SubscriptionSummary {
        val activeSubs = rules.filter { it.isSubscription && !it.isPaused }
        val monthly = activeSubs.sumOf { monthlyNormalizedMinor(it.amountMinor, it.frequency, it.intervalCount) }
        val yearly = activeSubs.sumOf { yearlyNormalizedMinor(it.amountMinor, it.frequency, it.intervalCount) }
        return SubscriptionSummary(
            activeCount = activeSubs.size,
            normalizedMonthlyMinor = monthly,
            normalizedYearlyMinor = yearly,
        )
    }

    fun describeCadence(frequency: RecurringFrequency, intervalCount: Int): String {
        val n = intervalCount.coerceAtLeast(1)
        if (n == 1) return frequency.label
        val unit = when (frequency) {
            RecurringFrequency.DAILY -> "days"
            RecurringFrequency.WEEKLY -> "weeks"
            RecurringFrequency.MONTHLY -> "months"
            RecurringFrequency.YEARLY -> "years"
        }
        return "Every $n $unit"
    }
}
