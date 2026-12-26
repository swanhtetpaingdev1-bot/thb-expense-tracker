package com.expensetracker.app.domain.reminder

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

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
    const val ACTION_DAILY_REMINDER = "com.expensetracker.app.action.DAILY_REMINDER"
    private const val ALARM_REQUEST_CODE = 9001

    private val lastFiredAtMillis = AtomicLong(0L)

    fun policyFor(trigger: ScheduleTrigger): ExistingWorkPolicy = when (trigger) {
        ScheduleTrigger.APP_STARTUP -> ExistingWorkPolicy.KEEP
        ScheduleTrigger.USER_UPDATE -> ExistingWorkPolicy.REPLACE
        ScheduleTrigger.WORKER_SELF_RESCHEDULE -> ExistingWorkPolicy.APPEND_OR_REPLACE
    }

    /**
     * Pure helper returning the next [ZonedDateTime] occurrence of [targetHour]:[targetMinute].
     * - When [afterFire] is `false` (user picking a time or reboot), any time strictly after [now]
     *   fires today (e.g., picking 12:28 at 12:27:30 fires today at 12:28:00).
     * - When [afterFire] is `true` (rescheduling immediately after the alarm just fired),
     *   requires > 60 seconds lead time so an early wake-up never double-fires on the same day.
     */
    fun computeNextTriggerDateTime(
        now: ZonedDateTime,
        targetHour: Int,
        targetMinute: Int,
        afterFire: Boolean = false,
    ): ZonedDateTime {
        val safeHour = targetHour.coerceIn(0, 23)
        val safeMinute = targetMinute.coerceIn(0, 59)
        var candidate = now
            .withHour(safeHour)
            .withMinute(safeMinute)
            .withSecond(0)
            .withNano(0)
        val threshold = if (afterFire) now.plusSeconds(60) else now
        if (!candidate.isAfter(threshold)) {
            candidate = candidate.plusDays(1)
        }
        return candidate
    }

    /**
     * Pure helper returning milliseconds until the next exact [targetHour]:[targetMinute] occurrence
     * with a 60-second guard (used by self-rescheduling workers like RecurringAndReminderScheduler).
     */
    fun computeDelayUntilNextTriggerMillis(
        now: ZonedDateTime,
        targetHour: Int,
        targetMinute: Int,
    ): Long {
        val next = computeNextTriggerDateTime(
            now = now,
            targetHour = targetHour,
            targetMinute = targetMinute,
            afterFire = true,
        )
        return Duration.between(now, next).toMillis().coerceAtLeast(60_000L)
    }

    fun formatNextReminderLabel(
        now: ZonedDateTime,
        targetHour: Int,
        targetMinute: Int,
    ): String {
        val next = computeNextTriggerDateTime(
            now = now,
            targetHour = targetHour,
            targetMinute = targetMinute,
            afterFire = false,
        )
        val dayLabel = when (next.toLocalDate()) {
            now.toLocalDate() -> "Today"
            now.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> next.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US))
        }
        val timeLabel = String.format(Locale.US, "%02d:%02d", next.hour, next.minute)
        return "Next: $dayLabel at $timeLabel"
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    fun openExactAlarmSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.fromParts("package", context.packageName, null)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    internal fun markFiredNow() {
        lastFiredAtMillis.set(System.currentTimeMillis())
    }

    private fun wasFiredRecently(): Boolean {
        val elapsed = System.currentTimeMillis() - lastFiredAtMillis.get()
        return elapsed in 0L..65_000L
    }

    private fun buildPendingIntent(context: Context, flags: Int): PendingIntent? {
        val intent = Intent(context.applicationContext, DailyReminderReceiver::class.java).apply {
            action = ACTION_DAILY_REMINDER
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            ALARM_REQUEST_CODE,
            intent,
            flags,
        )
    }

    /**
     * Called on app startup. Skips overwriting if the receiver just fired and already scheduled tomorrow.
     */
    fun ensureScheduled(
        context: Context,
        hour: Int,
        minute: Int,
    ) {
        if (wasFiredRecently()) return
        scheduleNext(context, hour, minute, afterFire = false)
    }

    /**
     * Called from [DailyReminderReceiver] immediately after posting today's reminder.
     */
    fun scheduleNextAfterFire(
        context: Context,
        hour: Int,
        minute: Int,
    ): Boolean = scheduleNext(context, hour, minute, afterFire = true)

    /**
     * Schedules the daily reminder via [AlarmManager] (`setExactAndAllowWhileIdle` when permitted,
     * falling back cleanly to `setAndAllowWhileIdle` without crashing). Cancels any previous alarm
     * and any legacy WorkManager daily-reminder job so duplicates never fire.
     *
     * @return `true` if scheduled as an exact alarm, `false` if scheduled via inexact fallback.
     */
    fun scheduleNext(
        context: Context,
        hour: Int,
        minute: Int,
        afterFire: Boolean = false,
    ): Boolean {
        val appContext = context.applicationContext
        // Cancel any legacy WorkManager job left over from earlier builds.
        runCatching { WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_WORK_NAME) }

        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return false
        val pendingIntent = buildPendingIntent(
            appContext,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false

        alarmManager.cancel(pendingIntent)

        val nextTrigger = computeNextTriggerDateTime(
            now = ZonedDateTime.now(),
            targetHour = hour,
            targetMinute = minute,
            afterFire = afterFire,
        )
        val triggerAtMillis = nextTrigger.toInstant().toEpochMilli()

        return if (canScheduleExactAlarms(appContext)) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
                true
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent,
                )
                false
            }
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent,
            )
            false
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        runCatching { WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_WORK_NAME) }
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildPendingIntent(
            appContext,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }
}
