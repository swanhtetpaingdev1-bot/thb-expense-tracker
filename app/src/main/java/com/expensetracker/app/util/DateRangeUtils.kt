package com.expensetracker.app.util

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class EpochRange(
    val startInclusive: Long,
    val endExclusive: Long,
)

object DateRangeUtils {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
    private val monthYearFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

    fun todayRange(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): EpochRange {
        val today = LocalDate.now(clock.withZone(zoneId))
        val start = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return EpochRange(startInclusive = start, endExclusive = end)
    }

    fun currentMonthRange(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): EpochRange {
        val month = YearMonth.now(clock.withZone(zoneId))
        val start = month.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return EpochRange(startInclusive = start, endExclusive = end)
    }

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
