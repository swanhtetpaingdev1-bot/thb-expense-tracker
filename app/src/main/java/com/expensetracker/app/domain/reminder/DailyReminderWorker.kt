package com.expensetracker.app.domain.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.expensetracker.app.data.repository.AppContainer

/**
 * Legacy WorkManager migration bridge: daily reminders now run via [DailyReminderReceiver]
 * and [android.app.AlarmManager]. Kept so any pre-upgrade queued WorkManager task finishes
 * cleanly without ClassNotFoundException and hands off scheduling to [DailyReminderScheduler].
 */
class DailyReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.getInstance(applicationContext)
        val prefs = container.preferencesRepository.current()
        if (prefs.dailyReminderEnabled) {
            DailyReminderScheduler.ensureScheduled(
                context = applicationContext,
                hour = prefs.dailyReminderHour,
                minute = prefs.dailyReminderMinute,
            )
        } else {
            DailyReminderScheduler.cancel(applicationContext)
        }
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = NotificationHelper.CHANNEL_DAILY_REMINDER
    }
}
