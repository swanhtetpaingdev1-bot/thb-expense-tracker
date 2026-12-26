package com.expensetracker.app.domain.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId

data class DailyReminderMessage(
    val title: String,
    val body: String,
)

object DailyReminderContent {
    const val TITLE = "Money Flow — Daily Check-in"
    const val BODY_UNLOGGED = "Don't forget to log today's spending or income."
    const val BODY_LOGGED = "Today's entries are logged. Tap to review or add anything missed."

    fun buildMessage(hasLoggedToday: Boolean): DailyReminderMessage = DailyReminderMessage(
        title = TITLE,
        body = if (hasLoggedToday) BODY_LOGGED else BODY_UNLOGGED,
    )
}

class DailyReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        DailyReminderScheduler.markFiredNow()
        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000L) {
                    NotificationHelper.ensureChannelsCreated(appContext)
                    val container = AppContainer.getInstance(appContext)
                    val prefs = container.preferencesRepository.current()
                    if (!prefs.dailyReminderEnabled) {
                        DailyReminderScheduler.cancel(appContext)
                        return@withTimeoutOrNull
                    }

                    val zoneId = ZoneId.systemDefault()
                    val today = LocalDate.now(zoneId)
                    val todayRange = PeriodWindowCalculator.dayRange(today, zoneId)
                    val txCountToday = runCatching {
                        container.database.transactionDao()
                            .countBetweenSync(todayRange.startInclusive, todayRange.endExclusive)
                    }.getOrDefault(0)
                    val nothingSpent = runCatching {
                        container.database.dailyCheckInDao()
                            .getByDateSync(today.toEpochDay())?.nothingSpent == true
                    }.getOrDefault(false)

                    val message = DailyReminderContent.buildMessage(
                        hasLoggedToday = txCountToday > 0 || nothingSpent,
                    )

                    NotificationHelper.showNotification(
                        context = appContext,
                        channelId = NotificationHelper.CHANNEL_DAILY_REMINDER,
                        channelName = "Daily Logging Reminder",
                        channelDescription = "Daily check-in reminder at your chosen time",
                        notificationId = NOTIFICATION_ID,
                        title = message.title,
                        body = message.body,
                    )

                    // Immediately schedule tomorrow's alarm so it repeats reliably every day.
                    DailyReminderScheduler.scheduleNextAfterFire(
                        context = appContext,
                        hour = prefs.dailyReminderHour,
                        minute = prefs.dailyReminderMinute,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val NOTIFICATION_ID = 9001
    }
}

class DailyReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val supported = action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
                action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
        if (!supported) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000L) {
                    NotificationHelper.ensureChannelsCreated(appContext)
                    val container = AppContainer.getInstance(appContext)
                    val prefs = container.preferencesRepository.current()
                    if (prefs.dailyReminderEnabled) {
                        DailyReminderScheduler.scheduleNext(
                            context = appContext,
                            hour = prefs.dailyReminderHour,
                            minute = prefs.dailyReminderMinute,
                            afterFire = false,
                        )
                    } else {
                        DailyReminderScheduler.cancel(appContext)
                    }
                    RecurringAndReminderScheduler.ensureScheduled(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
