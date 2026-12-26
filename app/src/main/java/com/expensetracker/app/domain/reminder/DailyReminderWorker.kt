package com.expensetracker.app.domain.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.ZoneId

class DailyReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.getInstance(applicationContext)
        val prefs = container.preferencesRepository.current()

        try {
            if (!prefs.dailyReminderEnabled) {
                return Result.success()
            }
            val zoneId = ZoneId.systemDefault()
            val today = LocalDate.now(zoneId)
            val todayRange = PeriodWindowCalculator.dayRange(today, zoneId)
            val txCountToday = container.database.transactionDao()
                .countBetweenSync(todayRange.startInclusive, todayRange.endExclusive)
            val checkIn = container.database.dailyCheckInDao().getByDateSync(today.toEpochDay())
            val nothingSpent = checkIn?.nothingSpent == true

            if (txCountToday == 0 && !nothingSpent) {
                NotificationHelper.showNotification(
                    context = applicationContext,
                    channelId = CHANNEL_ID,
                    channelName = "Daily Logging Reminder",
                    channelDescription = "Gentle nudge if nothing has been logged today",
                    notificationId = NOTIFICATION_ID,
                    title = "Any expenses today?",
                    body = "Log today's spending or tap \"Nothing spent today\" to keep your streak alive.",
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Keep schedule alive on transient errors.
        }

        // Chain tomorrow's exact OneTimeWorkRequest after this run succeeds (never REPLACE while running).
        if (prefs.dailyReminderEnabled) {
            DailyReminderScheduler.scheduleNextAfterRun(
                context = applicationContext,
                hour = prefs.dailyReminderHour,
                minute = prefs.dailyReminderMinute,
            )
        }

        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = NotificationHelper.CHANNEL_DAILY_REMINDER
        private const val NOTIFICATION_ID = 9001
    }
}
