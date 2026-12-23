package com.expensetracker.app

import com.expensetracker.app.util.DateRangeUtils
import com.expensetracker.app.util.PeriodMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class DateRangeUtilsTest {
    private val bangkokZone = ZoneId.of("Asia/Bangkok")
    private val fixedInstant = Instant.parse("2026-12-23T05:30:00Z") // Wed 12:30 ICT on 23 Dec 2026
    private val fixedClock = Clock.fixed(fixedInstant, bangkokZone)

    @Test
    fun todayRange_coversSingleLocalDayInBangkok() {
        val range = DateRangeUtils.todayRange(fixedClock, bangkokZone)
        val expectedStart = ZonedDateTime.of(2026, 12, 23, 0, 0, 0, 0, bangkokZone).toInstant().toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2026, 12, 24, 0, 0, 0, 0, bangkokZone).toInstant().toEpochMilli()
        assertEquals(expectedStart, range.startInclusive)
        assertEquals(expectedEnd, range.endExclusive)
    }

    @Test
    fun currentMonthRange_coversFullCalendarMonth() {
        val range = DateRangeUtils.currentMonthRange(fixedClock, bangkokZone)
        val expectedStart = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, bangkokZone).toInstant().toEpochMilli()
        val expectedEnd = ZonedDateTime.of(2027, 1, 1, 0, 0, 0, 0, bangkokZone).toInstant().toEpochMilli()
        assertEquals(expectedStart, range.startInclusive)
        assertEquals(expectedEnd, range.endExclusive)
    }

    @Test
    fun periodSelection_dayModeLabelsAndNavigation() {
        val today = DateRangeUtils.periodSelection(PeriodMode.DAY, 0, fixedClock, bangkokZone)
        assertEquals("Today, Dec 23", today.label)
        assertFalse(today.canGoNext)

        val clamped = DateRangeUtils.periodSelection(PeriodMode.DAY, 2, fixedClock, bangkokZone)
        assertEquals(0, clamped.offset)
        assertEquals("Today, Dec 23", clamped.label)
        assertFalse(clamped.canGoNext)

        val yesterday = DateRangeUtils.periodSelection(PeriodMode.DAY, -1, fixedClock, bangkokZone)
        assertEquals("Yesterday, Dec 22", yesterday.label)
        assertTrue(yesterday.canGoNext)

        val threeDaysAgo = DateRangeUtils.periodSelection(PeriodMode.DAY, -3, fixedClock, bangkokZone)
        assertEquals("Sun, Dec 20", threeDaysAgo.label)
        assertTrue(threeDaysAgo.canGoNext)
    }

    @Test
    fun periodSelection_weekModeUsesMondayToSunday() {
        val thisWeek = DateRangeUtils.periodSelection(PeriodMode.WEEK, 0, fixedClock, bangkokZone)
        assertEquals("Dec 21 – Dec 27", thisWeek.label)
        assertFalse(thisWeek.canGoNext)
        assertEquals(
            ZonedDateTime.of(2026, 12, 21, 0, 0, 0, 0, bangkokZone).toInstant().toEpochMilli(),
            thisWeek.range.startInclusive,
        )
        assertEquals(
            ZonedDateTime.of(2026, 12, 28, 0, 0, 0, 0, bangkokZone).toInstant().toEpochMilli(),
            thisWeek.range.endExclusive,
        )

        val prevWeek = DateRangeUtils.periodSelection(PeriodMode.WEEK, -1, fixedClock, bangkokZone)
        assertEquals("Dec 14 – Dec 20", prevWeek.label)
        assertTrue(prevWeek.canGoNext)

        val yearBoundaryClock = Clock.fixed(
            ZonedDateTime.of(2026, 12, 30, 10, 0, 0, 0, bangkokZone).toInstant(),
            bangkokZone,
        )
        val crossYearWeek = DateRangeUtils.periodSelection(PeriodMode.WEEK, 0, yearBoundaryClock, bangkokZone)
        assertEquals("Dec 28, 2026 – Jan 3, 2027", crossYearWeek.label)
    }

    @Test
    fun periodSelection_monthModeLabelsAndNavigation() {
        val thisMonth = DateRangeUtils.periodSelection(PeriodMode.MONTH, 0, fixedClock, bangkokZone)
        assertEquals("December 2026", thisMonth.label)
        assertFalse(thisMonth.canGoNext)

        val prevMonth = DateRangeUtils.periodSelection(PeriodMode.MONTH, -1, fixedClock, bangkokZone)
        assertEquals("November 2026", prevMonth.label)
        assertTrue(prevMonth.canGoNext)
    }

    @Test
    fun formatExpenseTimestamp_usesTodayAndYesterdayLabels() {
        val todayTs = ZonedDateTime.of(2026, 12, 23, 9, 15, 0, 0, bangkokZone).toInstant().toEpochMilli()
        val yesterdayTs = ZonedDateTime.of(2026, 12, 22, 18, 45, 0, 0, bangkokZone).toInstant().toEpochMilli()
        val olderTs = ZonedDateTime.of(2026, 12, 10, 14, 5, 0, 0, bangkokZone).toInstant().toEpochMilli()

        assertEquals("Today, 09:15", DateRangeUtils.formatExpenseTimestamp(todayTs, fixedClock, bangkokZone))
        assertEquals("Yesterday, 18:45", DateRangeUtils.formatExpenseTimestamp(yesterdayTs, fixedClock, bangkokZone))
        assertEquals("10 Dec 2026, 14:05", DateRangeUtils.formatExpenseTimestamp(olderTs, fixedClock, bangkokZone))
    }

    @Test
    fun midnightAndMonthRollover_resetsTodayAndMonthRanges() {
        val beforeMidnight = ZonedDateTime.of(2026, 12, 31, 23, 59, 59, 0, bangkokZone)
        val afterMidnight = ZonedDateTime.of(2027, 1, 1, 0, 0, 1, 0, bangkokZone)
        val beforeClock = Clock.fixed(beforeMidnight.toInstant(), bangkokZone)
        val afterClock = Clock.fixed(afterMidnight.toInstant(), bangkokZone)

        val beforeToday = DateRangeUtils.todayRange(beforeClock, bangkokZone)
        val afterToday = DateRangeUtils.todayRange(afterClock, bangkokZone)
        assertEquals(beforeToday.endExclusive, afterToday.startInclusive)

        val beforeMonth = DateRangeUtils.currentMonthRange(beforeClock, bangkokZone)
        val afterMonth = DateRangeUtils.currentMonthRange(afterClock, bangkokZone)
        assertEquals(beforeMonth.endExclusive, afterMonth.startInclusive)
        assertEquals("December 2026", DateRangeUtils.currentMonthLabel(beforeClock, bangkokZone))
        assertEquals("January 2027", DateRangeUtils.currentMonthLabel(afterClock, bangkokZone))
    }
}
