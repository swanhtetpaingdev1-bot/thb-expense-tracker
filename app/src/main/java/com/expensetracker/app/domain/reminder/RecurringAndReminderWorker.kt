package com.expensetracker.app.domain.reminder

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object RecurringAndReminderScheduler {
    const val UNIQUE_WORK_NAME = "recurring_and_bill_reminder_daily"
    private const val DEFAULT_HOUR = 8
    private const val DEFAULT_MINUTE = 30

    fun ensureScheduled(context: Context) {
        scheduleNext(context, trigger = ScheduleTrigger.APP_STARTUP)
    }

    fun scheduleNextAfterRun(context: Context) {
        scheduleNext(context, trigger = ScheduleTrigger.WORKER_SELF_RESCHEDULE)
    }

    fun scheduleNext(
        context: Context,
        trigger: ScheduleTrigger = ScheduleTrigger.USER_UPDATE,
    ) {
        val delayMillis = DailyReminderScheduler.computeDelayUntilNextTriggerMillis(
            now = ZonedDateTime.now(),
            targetHour = DEFAULT_HOUR,
            targetMinute = DEFAULT_MINUTE,
        )
        val request = OneTimeWorkRequestBuilder<RecurringAndReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.NONE)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                DailyReminderScheduler.policyFor(trigger),
                request,
            )
    }
}

class RecurringAndReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = AppContainer.getInstance(applicationContext)
        try {
            container.ensureSeeded()
            val today = LocalDate.now()
            val todayEpoch = today.toEpochDay()

            // 1. Idempotent transactional auto-log for due recurring rules.
            val autoLogged = container.recurringRepository.processDueAutoLogRules(today = today)

            // 2. Evaluate budget 80%/100% alerts (fires once per threshold per period key).
            container.checkAndNotifyBudgetAlerts(today)

            // 3. Fire upcoming bill/subscription & loan due-day reminders at most once per day.
            val lastNotifDay = container.preferencesRepository.getLastRecurringNotifEpochDay()
            if (lastNotifDay != todayEpoch) {
                val prefs = container.preferencesRepository.current()
                val fmt = MoneyFormatConfig(prefs.currencySymbol, prefs.decimalMode, hideBalances = false)
                val upcomingRules = container.recurringRepository.getUpcomingReminderRules(today)
                val dueLoans = container.loanRepository.getLoansDueForReminder(today)

                val lines = mutableListOf<String>()
                if (autoLogged > 0) {
                    lines.add("Auto-logged $autoLogged due recurring entry(s)")
                }
                upcomingRules.take(3).forEach { rule ->
                    val label = rule.payeeName ?: rule.note ?: rule.type.label
                    val days = (rule.nextDueEpochDay - todayEpoch).toInt()
                    val whenLabel = if (days <= 0) "today" else "in ${days}d"
                    lines.add("$label (${MoneyFormatter.format(rule.amountMinor, fmt, forceVisible = true)}) due $whenLabel")
                }
                dueLoans.take(2).forEach { loan ->
                    lines.add("Loan reminder: ${loan.counterpartyName}")
                }

                if (lines.isNotEmpty()) {
                    val result = NotificationHelper.showNotification(
                        context = applicationContext,
                        channelId = NotificationHelper.CHANNEL_BILL_REMINDERS,
                        channelName = "Upcoming Bills & Loans",
                        channelDescription = "Reminders for upcoming recurring bills, subscriptions, and loans",
                        notificationId = 9100,
                        title = "Upcoming Money Reminders",
                        body = lines.joinToString(" · "),
                    )
                    if (result is NotificationPostResult.Posted) {
                        container.preferencesRepository.setLastRecurringNotifEpochDay(todayEpoch)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Keep schedule alive on transient errors.
        }

        // Chain tomorrow's exact OneTimeWorkRequest without cancelling the current run.
        RecurringAndReminderScheduler.scheduleNextAfterRun(applicationContext)
        return Result.success()
    }
}
