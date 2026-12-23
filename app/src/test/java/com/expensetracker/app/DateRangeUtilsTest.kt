package com.expensetracker.app

import com.expensetracker.app.util.DateRangeUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class DateRangeUtilsTest {
    private val bangkokZone = ZoneId.of("Asia/Bangkok")
    private val fixedInstant = Instant.parse("2026-12-23T05:30:00Z") // 12:30 ICT on 23 Dec 2026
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
