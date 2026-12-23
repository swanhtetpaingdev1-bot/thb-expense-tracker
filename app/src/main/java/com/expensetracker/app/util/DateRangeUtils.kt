package com.expensetracker.app.util

import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class EpochRange(
    val startInclusive: Long,
    val endExclusive: Long,
)

enum class PeriodMode(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
}

data class PeriodSelection(
    val mode: PeriodMode,
    val offset: Int,
    val range: EpochRange,
    val label: String,
    val canGoNext: Boolean,
)

object DateRangeUtils {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
    private val monthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
    private val monthDayFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val monthDayYearFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val weekdayMonthDayFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    fun periodSelection(
        mode: PeriodMode,
        offset: Int,
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PeriodSelection {
        val safeOffset = offset.coerceAtMost(0)
        val canGoNext = safeOffset < 0
        val today = LocalDate.now(clock.withZone(zoneId))

        return when (mode) {
            PeriodMode.DAY -> {
                val target = today.plusDays(safeOffset.toLong())
                val start = target.atStartOfDay(zoneId).toInstant().toEpochMilli()
                val end = target.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val label = when {
                    safeOffset == 0 -> "Today, ${target.format(monthDayFormatter)}"
                    safeOffset == -1 -> "Yesterday, ${target.format(monthDayFormatter)}"
                    target.year == today.year -> target.format(weekdayMonthDayFormatter)
                    else -> target.format(monthDayYearFormatter)
                }
                PeriodSelection(
                    mode = mode,
                    offset = safeOffset,
                    range = EpochRange(startInclusive = start, endExclusive = end),
                    label = label,
                    canGoNext = canGoNext,
                )
            }

            PeriodMode.WEEK -> {
                val currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val weekStart = currentMonday.plusWeeks(safeOffset.toLong())
                val weekEnd = weekStart.plusDays(6)
                val start = weekStart.atStartOfDay(zoneId).toInstant().toEpochMilli()
                val end = weekStart.plusWeeks(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val label = when {
                    weekStart.year == weekEnd.year && weekStart.year == today.year ->
                        "${weekStart.format(monthDayFormatter)} – ${weekEnd.format(monthDayFormatter)}"
                    weekStart.year == weekEnd.year ->
                        "${weekStart.format(monthDayFormatter)} – ${weekEnd.format(monthDayYearFormatter)}"
                    else ->
                        "${weekStart.format(monthDayYearFormatter)} – ${weekEnd.format(monthDayYearFormatter)}"
                }
                PeriodSelection(
                    mode = mode,
                    offset = safeOffset,
                    range = EpochRange(startInclusive = start, endExclusive = end),
                    label = label,
                    canGoNext = canGoNext,
                )
            }

            PeriodMode.MONTH -> {
                val targetMonth = YearMonth.from(today).plusMonths(safeOffset.toLong())
                val start = targetMonth.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val end = targetMonth.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                PeriodSelection(
                    mode = mode,
                    offset = safeOffset,
                    range = EpochRange(startInclusive = start, endExclusive = end),
                    label = targetMonth.format(monthYearFormatter),
                    canGoNext = canGoNext,
                )
            }
        }
    }

    fun todayRange(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): EpochRange = periodSelection(PeriodMode.DAY, 0, clock, zoneId).range

    fun currentMonthRange(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): EpochRange = periodSelection(PeriodMode.MONTH, 0, clock, zoneId).range

    fun currentMonthLabel(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String = YearMonth.now(clock.withZone(zoneId)).format(monthYearFormatter)

    fun formatExpenseTimestamp(
        timestampMillis: Long,
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dateTime = Instant.ofEpochMilli(timestampMillis).atZone(zoneId)
        val today = LocalDate.now(clock.withZone(zoneId))
        return when (dateTime.toLocalDate()) {
            today -> "Today, ${dateTime.format(timeFormatter)}"
            today.minusDays(1) -> "Yesterday, ${dateTime.format(timeFormatter)}"
            else -> dateTime.format(dateTimeFormatter)
        }
    }
}
