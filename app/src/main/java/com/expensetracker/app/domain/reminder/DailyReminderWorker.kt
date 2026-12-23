package com.expensetracker.app.domain.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.expensetracker.app.MainActivity
import com.expensetracker.app.R
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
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
                showReminderNotification(applicationContext)
            }
        } finally {
            // Self-reschedule next day's exact OneTimeWorkRequest so the trigger time never drifts.
            if (prefs.dailyReminderEnabled) {
                DailyReminderScheduler.scheduleNext(
                    context = applicationContext,
                    hour = prefs.dailyReminderHour,
                    minute = prefs.dailyReminderMinute,
                )
            }
        }

        return Result.success()
    }

    private fun showReminderNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Daily Logging Reminder",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Gentle nudge if nothing has been logged today"
        }
        manager.createNotificationChannel(channel)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Any expenses today?")
            .setContentText("Log today's spending or tap \"Nothing spent today\" to keep your streak alive.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "daily_expense_reminder"
        private const val NOTIFICATION_ID = 9001
    }
}
