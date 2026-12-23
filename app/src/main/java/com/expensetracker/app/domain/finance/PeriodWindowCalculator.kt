package com.expensetracker.app.domain.finance

import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class EpochWindow(
    val startInclusive: Long,
    val endExclusive: Long,
)

enum class PeriodType(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
    YEAR("Year"),
    ALL_TIME("All Time"),
    CUSTOM("Custom"),
}

data class PeriodWindow(
    val type: PeriodType,
    val offset: Int,
    val range: EpochWindow,
    val label: String,
    val canGoPrevious: Boolean,
    val canGoNext: Boolean,
    val previousComparisonRange: EpochWindow?,
    val isCurrentMonth: Boolean = false,
)

object PeriodWindowCalculator {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
    private val dateOnlyFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
    private val monthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val monthDayFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val monthDayYearFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val weekdayMonthDayFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    fun compute(
        type: PeriodType,
        offset: Int,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PeriodWindow {
        val today = LocalDate.now(clock.withZone(zoneId))
        val safeOffset = offset.coerceAtMost(0)
        val canGoNext = safeOffset < 0

        return when (type) {
            PeriodType.DAY -> {
                val target = today.plusDays(safeOffset.toLong())
                val range = dayRange(target, zoneId)
                val prevRange = dayRange(target.minusDays(1), zoneId)
                val label = when {
                    safeOffset == 0 -> "Today, ${target.format(monthDayFormatter)}"
                    safeOffset == -1 -> "Yesterday, ${target.format(monthDayFormatter)}"
                    target.year == today.year -> target.format(weekdayMonthDayFormatter)
                    else -> target.format(monthDayYearFormatter)
                }
                PeriodWindow(
                    type = type,
                    offset = safeOffset,
                    range = range,
                    label = label,
                    canGoPrevious = true,
                    canGoNext = canGoNext,
                    previousComparisonRange = prevRange,
                )
            }

            PeriodType.WEEK -> {
                val currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val weekStart = currentMonday.plusWeeks(safeOffset.toLong())
                val weekEnd = weekStart.plusDays(6)
                val range = EpochWindow(
                    startInclusive = weekStart.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endExclusive = weekStart.plusWeeks(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                )
                val prevRange = EpochWindow(
                    startInclusive = weekStart.minusWeeks(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
                    endExclusive = weekStart.atStartOfDay(zoneId).toInstant().toEpochMilli(),
                )
                val label = formatRangeLabel(weekStart, weekEnd, today.year)
                PeriodWindow(
                    type = type,
                    offset = safeOffset,
                    range = range,
                    label = label,
                    canGoPrevious = true,
                    canGoNext = canGoNext,
                    previousComparisonRange = prevRange,
                )
            }

            PeriodType.MONTH -> {
                val targetMonth = YearMonth.from(today).plusMonths(safeOffset.toLong())
                val range = monthRange(targetMonth, zoneId)
                val prevRange = monthRange(targetMonth.minusMonths(1), zoneId)
                PeriodWindow(
                    type = type,
                    offset = safeOffset,
                    range = range,
                    label = targetMonth.format(monthYearFormatter),
                    canGoPrevious = true,
                    canGoNext = canGoNext,
                    previousComparisonRange = prevRange,
                    isCurrentMonth = safeOffset == 0,
                )
            }

            PeriodType.YEAR -> {
                val targetYear = today.year + safeOffset
                val start = LocalDate.of(targetYear, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val end = LocalDate.of(targetYear + 1, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val prevStart = LocalDate.of(targetYear - 1, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                PeriodWindow(
                    type = type,
                    offset = safeOffset,
                    range = EpochWindow(start, end),
                    label = targetYear.toString(),
                    canGoPrevious = true,
                    canGoNext = canGoNext,
                    previousComparisonRange = EpochWindow(prevStart, start),
                )
            }

            PeriodType.ALL_TIME -> PeriodWindow(
                type = type,
                offset = 0,
                range = EpochWindow(0L, Long.MAX_VALUE),
                label = "All Time",
                canGoPrevious = false,
                canGoNext = false,
                previousComparisonRange = null,
            )

            PeriodType.CUSTOM -> {
                val defaultStart = today.minusDays(29)
                val startDate = customStartMillis?.let {
                    Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
                } ?: defaultStart
                val endDate = customEndMillis?.let {
                    Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
                } ?: today
                val normalizedStart = if (startDate.isAfter(endDate)) endDate else startDate
                val normalizedEnd = if (startDate.isAfter(endDate)) startDate else endDate
                val startMillis = normalizedStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
                val endMillis = normalizedEnd.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val daysSpan = (normalizedEnd.toEpochDay() - normalizedStart.toEpochDay()) + 1L
                val prevStart = normalizedStart.minusDays(daysSpan).atStartOfDay(zoneId).toInstant().toEpochMilli()
                PeriodWindow(
                    type = type,
                    offset = 0,
                    range = EpochWindow(startMillis, endMillis),
                    label = formatRangeLabel(normalizedStart, normalizedEnd, today.year),
                    canGoPrevious = false,
                    canGoNext = false,
                    previousComparisonRange = EpochWindow(prevStart, startMillis),
                )
            }
        }
    }

    fun dayRange(date: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): EpochWindow = EpochWindow(
        startInclusive = date.atStartOfDay(zoneId).toInstant().toEpochMilli(),
        endExclusive = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
    )

    fun monthRange(month: YearMonth, zoneId: ZoneId = ZoneId.systemDefault()): EpochWindow = EpochWindow(
        startInclusive = month.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
        endExclusive = month.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli(),
    )

    fun formatTransactionTimestamp(
        timestampMillis: Long,
        hasTime: Boolean,
        showTimePreference: Boolean,
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId)
        val today = LocalDate.now(clock.withZone(zoneId))
        val includeTime = hasTime && showTimePreference
        return when (dateTime.toLocalDate()) {
            today -> if (includeTime) "Today, ${dateTime.format(timeFormatter)}" else "Today"
            today.minusDays(1) -> if (includeTime) "Yesterday, ${dateTime.format(timeFormatter)}" else "Yesterday"
            else -> if (includeTime) dateTime.format(dateTimeFormatter) else dateTime.format(dateOnlyFormatter)
        }
    }

    private fun formatRangeLabel(start: LocalDate, end: LocalDate, currentYear: Int): String = when {
        start == end -> if (start.year == currentYear) {
            start.format(monthDayFormatter)
        } else {
            start.format(monthDayYearFormatter)
        }
        start.year == end.year && start.year == currentYear ->
            "${start.format(monthDayFormatter)} – ${end.format(monthDayFormatter)}"
        start.year == end.year ->
            "${start.format(monthDayFormatter)} – ${end.format(monthDayYearFormatter)}"
        else ->
            "${start.format(monthDayYearFormatter)} – ${end.format(monthDayYearFormatter)}"
    }
}
