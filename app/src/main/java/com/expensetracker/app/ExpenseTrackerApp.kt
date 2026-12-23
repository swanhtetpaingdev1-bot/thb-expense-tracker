package com.expensetracker.app

import android.app.Application
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.domain.reminder.DailyReminderScheduler
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ExpenseTrackerApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val container = AppContainer.getInstance(this)
        appScope.launch {
            // Safeguard #1: idempotent startup seeding check.
            container.ensureSeeded()
            val prefs = container.preferencesRepository.current()
            if (prefs.dailyReminderEnabled) {
                DailyReminderScheduler.scheduleNext(
                    context = this@ExpenseTrackerApp,
                    hour = prefs.dailyReminderHour,
                    minute = prefs.dailyReminderMinute,
                )
            }
            WidgetUpdater.refreshAll(this@ExpenseTrackerApp)
        }
    }
}
