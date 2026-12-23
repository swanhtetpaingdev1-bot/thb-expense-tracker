package com.expensetracker.app.domain.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object DailyReminderScheduler {
    const val UNIQUE_WORK_NAME = "daily_expense_reminder_exact"

    /**
     * Pure helper returning milliseconds until the next exact [targetHour]:[targetMinute] occurrence.
     * Guarantees at least 60 seconds so a self-rescheduling worker never re-fires immediately.
     */
    fun computeDelayUntilNextTriggerMillis(
        now: ZonedDateTime,
        targetHour: Int,
        targetMinute: Int,
    ): Long {
        val safeHour = targetHour.coerceIn(0, 23)
        val safeMinute = targetMinute.coerceIn(0, 59)
        var candidate = now
            .withHour(safeHour)
            .withMinute(safeMinute)
            .withSecond(0)
            .withNano(0)
        if (!candidate.isAfter(now.plusSeconds(60))) {
            candidate = candidate.plusDays(1)
        }
        return Duration.between(now, candidate).toMillis().coerceAtLeast(60_000L)
    }

    fun scheduleNext(
        context: Context,
        hour: Int,
        minute: Int,
    ) {
        val delayMillis = computeDelayUntilNextTriggerMillis(
            now = ZonedDateTime.now(),
            targetHour = hour,
            targetMinute = minute,
        )
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
