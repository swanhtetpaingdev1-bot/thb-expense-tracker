package com.expensetracker.app

import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PeriodWindowCalculatorTest {
    private val bkk = ZoneId.of("Asia/Bangkok")
    private val fixedInstant = ZonedDateTime.of(2026, 12, 23, 14, 30, 0, 0, bkk).toInstant()
    private val clock = Clock.fixed(fixedInstant, bkk)

    @Test
    fun dayWindow_computesTodayYesterdayAndOlderLabels() {
        val today = PeriodWindowCalculator.compute(PeriodType.DAY, 0, clock = clock, zoneId = bkk)
        assertEquals("Today, Dec 23", today.label)
        assertFalse(today.canGoNext)
        assertTrue(today.canGoPrevious)
        assertEquals(
            LocalDate.of(2026, 12, 23).atStartOfDay(bkk).toInstant().toEpochMilli(),
            today.range.startInclusive,
        )
        assertEquals(
            LocalDate.of(2026, 12, 24).atStartOfDay(bkk).toInstant().toEpochMilli(),
            today.range.endExclusive,
        )

        val yesterday = PeriodWindowCalculator.compute(PeriodType.DAY, -1, clock = clock, zoneId = bkk)
        assertEquals("Yesterday, Dec 22", yesterday.label)
        assertTrue(yesterday.canGoNext)
        assertEquals(yesterday.range, today.previousComparisonRange)
    }

    @Test
    fun weekWindow_usesMondayToSundayAndClampsPositiveOffset() {
        val thisWeek = PeriodWindowCalculator.compute(PeriodType.WEEK, 3, clock = clock, zoneId = bkk)
        assertEquals(0, thisWeek.offset)
        assertFalse(thisWeek.canGoNext)
        assertEquals("Dec 21 – Dec 27", thisWeek.label)
        assertEquals(
            LocalDate.of(2026, 12, 21).atStartOfDay(bkk).toInstant().toEpochMilli(),
            thisWeek.range.startInclusive,
        )
        assertEquals(
            LocalDate.of(2026, 12, 28).atStartOfDay(bkk).toInstant().toEpochMilli(),
            thisWeek.range.endExclusive,
        )

        val nextYearCrossClock = Clock.fixed(
            ZonedDateTime.of(2026, 12, 30, 10, 0, 0, 0, bkk).toInstant(),
            bkk,
        )
        val crossYearWeek = PeriodWindowCalculator.compute(PeriodType.WEEK, 0, clock = nextYearCrossClock, zoneId = bkk)
        assertEquals("Dec 28, 2026 – Jan 3, 2027", crossYearWeek.label)
    }

    @Test
    fun monthYearAndAllTimeWindows_computeExpectedComparisonRanges() {
        val month = PeriodWindowCalculator.compute(PeriodType.MONTH, 0, clock = clock, zoneId = bkk)
        assertEquals("December 2026", month.label)
        assertTrue(month.isCurrentMonth)
        assertNotNull(month.previousComparisonRange)

        val prevMonth = PeriodWindowCalculator.compute(PeriodType.MONTH, -1, clock = clock, zoneId = bkk)
        assertEquals("November 2026", prevMonth.label)
        assertFalse(prevMonth.isCurrentMonth)
        assertEquals(prevMonth.range, month.previousComparisonRange)

        val year = PeriodWindowCalculator.compute(PeriodType.YEAR, 0, clock = clock, zoneId = bkk)
        assertEquals("2026", year.label)
        assertEquals(
            LocalDate.of(2025, 1, 1).atStartOfDay(bkk).toInstant().toEpochMilli(),
            year.previousComparisonRange?.startInclusive,
        )

        val allTime = PeriodWindowCalculator.compute(PeriodType.ALL_TIME, 0, clock = clock, zoneId = bkk)
        assertEquals("All Time", allTime.label)
        assertFalse(allTime.canGoPrevious)
        assertFalse(allTime.canGoNext)
        assertNull(allTime.previousComparisonRange)
    }

    @Test
    fun customWindow_normalizesSwappedDatesAndBuildsMatchingPriorSpan() {
        val startMillis = LocalDate.of(2026, 12, 10).atStartOfDay(bkk).toInstant().toEpochMilli()
        val endMillis = LocalDate.of(2026, 12, 15).atStartOfDay(bkk).toInstant().toEpochMilli()

        val swapped = PeriodWindowCalculator.compute(
            type = PeriodType.CUSTOM,
            offset = 0,
            customStartMillis = endMillis,
            customEndMillis = startMillis,
            clock = clock,
            zoneId = bkk,
        )
        assertEquals("Dec 10 – Dec 15", swapped.label)
        assertEquals(startMillis, swapped.range.startInclusive)
        assertEquals(
            LocalDate.of(2026, 12, 16).atStartOfDay(bkk).toInstant().toEpochMilli(),
            swapped.range.endExclusive,
        )
        assertEquals(
            LocalDate.of(2026, 12, 4).atStartOfDay(bkk).toInstant().toEpochMilli(),
            swapped.previousComparisonRange?.startInclusive,
        )
        assertEquals(startMillis, swapped.previousComparisonRange?.endExclusive)
    }

    @Test
    fun formatTransactionTimestamp_respectsHasTimeAndPreference() {
        val todayTs = ZonedDateTime.of(2026, 12, 23, 9, 5, 0, 0, bkk).toInstant().toEpochMilli()
        assertEquals("Today, 09:05", PeriodWindowCalculator.formatTransactionTimestamp(todayTs, true, true, clock, bkk))
        assertEquals("Today", PeriodWindowCalculator.formatTransactionTimestamp(todayTs, true, false, clock, bkk))
        assertEquals("Today", PeriodWindowCalculator.formatTransactionTimestamp(todayTs, false, true, clock, bkk))

        val olderTs = ZonedDateTime.of(2026, 12, 1, 18, 45, 0, 0, bkk).toInstant().toEpochMilli()
        assertEquals("1 Dec 2026, 18:45", PeriodWindowCalculator.formatTransactionTimestamp(olderTs, true, true, clock, bkk))
        assertEquals("1 Dec 2026", PeriodWindowCalculator.formatTransactionTimestamp(olderTs, true, false, clock, bkk))
    }
}
