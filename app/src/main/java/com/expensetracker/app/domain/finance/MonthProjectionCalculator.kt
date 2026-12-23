package com.expensetracker.app.domain.finance

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

data class MonthProjection(
    val projectedSpendMinor: Long,
    val dailyAverageMinor: Long,
    val vsLastMonthDeltaMinor: Long?,
    val vsLastMonthPercent: Double?,
)

object MonthProjectionCalculator {
    fun calculate(
        currentMonthNetExpenseMinor: Long,
        lastMonthNetExpenseMinor: Long,
        today: LocalDate,
    ): MonthProjection? {
        if (currentMonthNetExpenseMinor <= 0L) return null
        val daysElapsed = today.dayOfMonth.coerceAtLeast(1)
        val daysInMonth = YearMonth.from(today).lengthOfMonth()

        val dailyAvg = BigDecimal.valueOf(currentMonthNetExpenseMinor)
            .divide(BigDecimal.valueOf(daysElapsed.toLong()), 4, RoundingMode.HALF_UP)
        val projected = dailyAvg
            .multiply(BigDecimal.valueOf(daysInMonth.toLong()))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
        val dailyAvgRounded = dailyAvg
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()

        val delta = if (lastMonthNetExpenseMinor > 0L) {
            projected - lastMonthNetExpenseMinor
        } else {
            null
        }
        val deltaPercent = if (lastMonthNetExpenseMinor > 0L && delta != null) {
            (delta.toDouble() / lastMonthNetExpenseMinor.toDouble()) * 100.0
        } else {
            null
        }
        return MonthProjection(
            projectedSpendMinor = projected,
            dailyAverageMinor = dailyAvgRounded,
            vsLastMonthDeltaMinor = delta,
            vsLastMonthPercent = deltaPercent,
        )
    }
}
