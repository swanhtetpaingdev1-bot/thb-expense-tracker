package com.expensetracker.app

import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.repository.AccountRepository
import com.expensetracker.app.data.repository.StreakRepository
import com.expensetracker.app.domain.reminder.DailyReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AccountStreakAndReminderTest {

    @Test
    fun computeAccountBalance_handlesAllTransactionTypes() {
        val bank = AccountEntity(
            id = 2L,
            name = "Bank",
            type = AccountType.BANK,
            openingBalanceMinor = 100_000L,
            currencyCode = "THB",
            colorHex = "#0284C7",
            iconName = "bank",
        )
        val txs = listOf(
            TransactionEntity(1L, TransactionType.INCOME, 50_000L, accountId = 2L),
            TransactionEntity(2L, TransactionType.EXPENSE, 20_000L, accountId = 2L),
            TransactionEntity(3L, TransactionType.REFUND, 5_000L, accountId = 2L),
            TransactionEntity(4L, TransactionType.TRANSFER, 15_000L, accountId = 2L, toAccountId = 1L),
            TransactionEntity(5L, TransactionType.TRANSFER, 10_000L, accountId = 3L, toAccountId = 2L),
            // Unrelated transaction on account 1
            TransactionEntity(6L, TransactionType.EXPENSE, 99_999L, accountId = 1L),
        )
        // 1000 + 500 - 200 + 50 - 150 + 100 = 1300.00 -> 130_000L
        assertEquals(130_000L, AccountRepository.computeAccountBalance(bank, txs))
    }

    @Test
    fun computeStreakSummary_handlesNothingSpentUnloggedTodayAndPowerScore() {
        val today = LocalDate.of(2026, 12, 23).toEpochDay()
        val checkIns = listOf(
            DailyCheckInEntity(today - 3, nothingSpent = false, loggedCount = 2),
            DailyCheckInEntity(today - 2, nothingSpent = true, loggedCount = 0),
            DailyCheckInEntity(today - 1, nothingSpent = false, loggedCount = 1),
        )

        // Today unlogged preserves streak through yesterday (3 days)
        val unloggedToday = StreakRepository.computeStreakSummary(checkIns, today)
        assertEquals(3, unloggedToday.currentStreakDays)
        assertEquals(10, unloggedToday.powerScore) // 3 / 30 * 100
        assertEquals(0, unloggedToday.todayLoggedCount)
        assertFalse(unloggedToday.todayMarkedNothingSpent)

        // Marking today as "Nothing spent today" increments streak to 4
        val withTodayNothingSpent = checkIns + DailyCheckInEntity(today, nothingSpent = true, loggedCount = 0)
        val marked = StreakRepository.computeStreakSummary(withTodayNothingSpent, today)
        assertEquals(4, marked.currentStreakDays)
        assertEquals(13, marked.powerScore) // floor(4 / 30 * 100)
        assertTrue(marked.todayMarkedNothingSpent)
    }

    @Test
    fun computeDelayUntilNextTriggerMillis_targetsExactNextTimeWithoutImmediateRefire() {
        val zone = ZoneId.of("Asia/Bangkok")
        // Morning -> same evening at 21:00
        val morning = ZonedDateTime.of(2026, 12, 23, 9, 0, 0, 0, zone)
        assertEquals(
            Duration.ofHours(12).toMillis(),
            DailyReminderScheduler.computeDelayUntilNextTriggerMillis(morning, 21, 0),
        )

        // Already passed 21:00 -> next day 21:00
        val late = ZonedDateTime.of(2026, 12, 23, 22, 0, 0, 0, zone)
        assertEquals(
            Duration.ofHours(23).toMillis(),
            DailyReminderScheduler.computeDelayUntilNextTriggerMillis(late, 21, 0),
        )

        // Within 60 seconds of target -> pushes to tomorrow so worker won't double-fire
        val almostNow = ZonedDateTime.of(2026, 12, 23, 20, 59, 30, 0, zone)
        assertEquals(
            Duration.ofHours(24).plusSeconds(30).toMillis(),
            DailyReminderScheduler.computeDelayUntilNextTriggerMillis(almostNow, 21, 0),
        )
    }

    @Test
    fun policyFor_preventsColdStartAndSelfRescheduleCancellation() {
        assertEquals(
            androidx.work.ExistingWorkPolicy.KEEP,
            DailyReminderScheduler.policyFor(com.expensetracker.app.domain.reminder.ScheduleTrigger.APP_STARTUP),
        )
        assertEquals(
            androidx.work.ExistingWorkPolicy.REPLACE,
            DailyReminderScheduler.policyFor(com.expensetracker.app.domain.reminder.ScheduleTrigger.USER_UPDATE),
        )
        assertEquals(
            androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE,
            DailyReminderScheduler.policyFor(com.expensetracker.app.domain.reminder.ScheduleTrigger.WORKER_SELF_RESCHEDULE),
        )
    }

    @Test
    fun notificationHealthStatus_reportsActionableReasonWhenBlocked() {
        val ready = com.expensetracker.app.domain.reminder.NotificationHealthStatus(
            hasRuntimePermission = true,
            appNotificationsEnabled = true,
            dailyChannelEnabled = true,
        )
        assertTrue(ready.isReady)

        val denied = com.expensetracker.app.domain.reminder.NotificationHealthStatus(
            hasRuntimePermission = false,
            appNotificationsEnabled = true,
            dailyChannelEnabled = true,
        )
        assertFalse(denied.isReady)
        assertTrue(denied.summaryMessage().contains("permission", ignoreCase = true))

        val disabled = com.expensetracker.app.domain.reminder.NotificationHealthStatus(
            hasRuntimePermission = true,
            appNotificationsEnabled = false,
            dailyChannelEnabled = true,
        )
        assertFalse(disabled.isReady)
        assertTrue(disabled.summaryMessage().contains("turned off", ignoreCase = true))

        val muted = com.expensetracker.app.domain.reminder.NotificationHealthStatus(
            hasRuntimePermission = true,
            appNotificationsEnabled = true,
            dailyChannelEnabled = false,
        )
        assertFalse(muted.isReady)
        assertTrue(muted.summaryMessage().contains("muted", ignoreCase = true))
    }

    @Test
    fun computeNextTriggerDateTime_firesTodayWhenPickedSecondsAheadAndRollsTomorrowAfterFire() {
        val zone = ZoneId.of("Asia/Bangkok")
        // User at 12:27:30 sets reminder to 12:28 -> should fire TODAY at 12:28:00 (not skipped to tomorrow)
        val thirtySecondsBefore = ZonedDateTime.of(2026, 12, 26, 12, 27, 30, 0, zone)
        val userScheduled = DailyReminderScheduler.computeNextTriggerDateTime(
            now = thirtySecondsBefore,
            targetHour = 12,
            targetMinute = 28,
            afterFire = false,
        )
        assertEquals(ZonedDateTime.of(2026, 12, 26, 12, 28, 0, 0, zone), userScheduled)
        assertEquals(
            "Next: Today at 12:28",
            DailyReminderScheduler.formatNextReminderLabel(thirtySecondsBefore, 12, 28),
        )

        // When receiver fires slightly early (12:27:59) and reschedules with afterFire = true -> rolls to TOMORROW
        val earlyWake = ZonedDateTime.of(2026, 12, 26, 12, 27, 59, 0, zone)
        val afterFireScheduled = DailyReminderScheduler.computeNextTriggerDateTime(
            now = earlyWake,
            targetHour = 12,
            targetMinute = 28,
            afterFire = true,
        )
        assertEquals(ZonedDateTime.of(2026, 12, 27, 12, 28, 0, 0, zone), afterFireScheduled)

        // Past target time -> label shows Tomorrow
        val pastTime = ZonedDateTime.of(2026, 12, 26, 21, 5, 0, 0, zone)
        assertEquals(
            "Next: Tomorrow at 21:00",
            DailyReminderScheduler.formatNextReminderLabel(pastTime, 21, 0),
        )
    }

    @Test
    fun dailyReminderContent_alwaysProvidesNotificationForLoggedAndUnloggedDays() {
        val unlogged = com.expensetracker.app.domain.reminder.DailyReminderContent.buildMessage(hasLoggedToday = false)
        assertEquals("Money Flow — Daily Check-in", unlogged.title)
        assertTrue(unlogged.body.contains("log today", ignoreCase = true))

        val logged = com.expensetracker.app.domain.reminder.DailyReminderContent.buildMessage(hasLoggedToday = true)
        assertEquals("Money Flow — Daily Check-in", logged.title)
        assertTrue(logged.body.contains("logged", ignoreCase = true))
    }
}
