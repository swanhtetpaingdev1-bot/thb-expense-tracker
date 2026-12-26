package com.expensetracker.app

import android.app.Application
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.domain.reminder.DailyReminderScheduler
import com.expensetracker.app.domain.reminder.NotificationHelper
import com.expensetracker.app.domain.reminder.RecurringAndReminderScheduler
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ExpenseTrackerApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Register all notification channels synchronously at startup before any worker posts.
        NotificationHelper.ensureChannelsCreated(this)

        val container = AppContainer.getInstance(this)
        appScope.launch {
            container.ensureSeeded()
            // Idempotent due recurring rule processing on launch.
            val logged = container.recurringRepository.processDueAutoLogRules()
            if (logged > 0) {
                container.checkAndNotifyBudgetAlerts()
            }
            val prefs = container.preferencesRepository.current()
            if (prefs.dailyReminderEnabled) {
                // Use KEEP so cold-starting for a scheduled WorkManager run never cancels it.
                DailyReminderScheduler.ensureScheduled(
                    context = this@ExpenseTrackerApp,
                    hour = prefs.dailyReminderHour,
                    minute = prefs.dailyReminderMinute,
                )
            }
            RecurringAndReminderScheduler.ensureScheduled(this@ExpenseTrackerApp)
            WidgetUpdater.refreshAll(this@ExpenseTrackerApp)
        }
    }
}
