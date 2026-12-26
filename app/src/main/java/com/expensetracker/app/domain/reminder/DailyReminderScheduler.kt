package com.expensetracker.app.domain.reminder

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

enum class ScheduleTrigger {
    /** App process startup: keep any already-enqueued or currently-running worker intact. */
    APP_STARTUP,
    /** Explicit user toggle or time change: replace any existing or cancelled schedule immediately. */
    USER_UPDATE,
    /** Worker self-rescheduling for tomorrow: chain after current run without cancelling itself. */
    WORKER_SELF_RESCHEDULE,
}

object DailyReminderScheduler {
    const val UNIQUE_WORK_NAME = "daily_expense_reminder_exact"

    fun policyFor(trigger: ScheduleTrigger): ExistingWorkPolicy = when (trigger) {
        ScheduleTrigger.APP_STARTUP -> ExistingWorkPolicy.KEEP
        ScheduleTrigger.USER_UPDATE -> ExistingWorkPolicy.REPLACE
        ScheduleTrigger.WORKER_SELF_RESCHEDULE -> ExistingWorkPolicy.APPEND_OR_REPLACE
    }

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

    fun ensureScheduled(
        context: Context,
        hour: Int,
        minute: Int,
    ) {
        scheduleNext(context, hour, minute, trigger = ScheduleTrigger.APP_STARTUP)
    }

    fun scheduleNextAfterRun(
        context: Context,
        hour: Int,
        minute: Int,
    ) {
        scheduleNext(context, hour, minute, trigger = ScheduleTrigger.WORKER_SELF_RESCHEDULE)
    }

    fun scheduleNext(
        context: Context,
        hour: Int,
        minute: Int,
        trigger: ScheduleTrigger = ScheduleTrigger.USER_UPDATE,
    ) {
        val delayMillis = computeDelayUntilNextTriggerMillis(
            now = ZonedDateTime.now(),
            targetHour = hour,
            targetMinute = minute,
        )
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.NONE)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                policyFor(trigger),
                request,
            )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
