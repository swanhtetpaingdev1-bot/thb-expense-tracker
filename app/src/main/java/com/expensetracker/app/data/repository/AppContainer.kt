package com.expensetracker.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.expensetracker.app.data.local.AppDatabase
import com.expensetracker.app.data.local.preferences.UserPreferencesRepository
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.reminder.NotificationHelper
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AppContainer private constructor(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase = AppDatabase.getInstance(appContext)
    val preferencesRepository: UserPreferencesRepository = UserPreferencesRepository(appContext)

    private val runInDbTransaction: suspend (suspend () -> Unit) -> Unit = { block ->
        withContext(Dispatchers.IO) {
            database.withTransaction { block() }
        }
    }

    private val refreshWidgets: suspend () -> Unit = {
        WidgetUpdater.refreshAll(appContext)
    }

    val accountRepository: AccountRepository = AccountRepository(
        accountDao = database.accountDao(),
        transactionDao = database.transactionDao(),
    )

    val categoryRepository: CategoryRepository = CategoryRepository(
        categoryDao = database.categoryDao(),
        transactionDao = database.transactionDao(),
        runInTransaction = runInDbTransaction,
        onWidgetRefresh = refreshWidgets,
    )

    val streakRepository: StreakRepository = StreakRepository(
        dailyCheckInDao = database.dailyCheckInDao(),
        transactionDao = database.transactionDao(),
    )

    val budgetRepository: BudgetRepository = BudgetRepository(
        budgetDao = database.budgetDao(),
        transactionDao = database.transactionDao(),
        categoryDao = database.categoryDao(),
        runInTransaction = runInDbTransaction,
    )

    val recurringRepository: RecurringRepository = RecurringRepository(
        recurringRuleDao = database.recurringRuleDao(),
        transactionDao = database.transactionDao(),
        streakRepository = streakRepository,
        runInTransaction = runInDbTransaction,
        onWidgetRefresh = refreshWidgets,
    )

    val savingsGoalRepository: SavingsGoalRepository = SavingsGoalRepository(
        savingsGoalDao = database.savingsGoalDao(),
        runInTransaction = runInDbTransaction,
    )

    val loanRepository: LoanRepository = LoanRepository(
        loanDao = database.loanDao(),
        transactionDao = database.transactionDao(),
        streakRepository = streakRepository,
        runInTransaction = runInDbTransaction,
        onWidgetRefresh = refreshWidgets,
    )

    val fxRateRepository: FxRateRepository = FxRateRepository(
        fxRateDao = database.fxRateDao(),
    )

    val tripRepository: TripRepository = TripRepository(
        tripDao = database.tripDao(),
        transactionDao = database.transactionDao(),
        runInTransaction = runInDbTransaction,
    )

    val payeeRepository: PayeeRepository = PayeeRepository(
        transactionDao = database.transactionDao(),
        recurringRuleDao = database.recurringRuleDao(),
        runInTransaction = runInDbTransaction,
    )

    private val cleanupOrphanedReceipt: suspend (String) -> Unit = { relativePath ->
        withContext(Dispatchers.IO) {
            val txRefs = database.transactionDao().countByReceiptImagePath(relativePath)
            val captureRefs = database.pendingCaptureDao().countByReceiptImagePath(relativePath)
            if (txRefs == 0 && captureRefs == 0) {
                com.expensetracker.app.domain.capture.ReceiptStorageHelper.deleteReceiptFile(appContext, relativePath)
            }
        }
    }

    val transactionRepository: TransactionRepository = TransactionRepository(
        transactionDao = database.transactionDao(),
        tagDao = database.tagDao(),
        streakRepository = streakRepository,
        preferencesRepository = preferencesRepository,
        receiptLineItemDao = database.receiptLineItemDao(),
        runInTransaction = runInDbTransaction,
        onWidgetRefresh = refreshWidgets,
        onPostSaveAlertCheck = { checkAndNotifyBudgetAlerts() },
        onCleanupReceiptFile = cleanupOrphanedReceipt,
    )

    val captureRepository: CaptureRepository = CaptureRepository(
        pendingCaptureDao = database.pendingCaptureDao(),
        autoLogRuleDao = database.autoLogRuleDao(),
        transactionDao = database.transactionDao(),
        transactionRepository = transactionRepository,
        preferencesRepository = preferencesRepository,
        runInTransaction = runInDbTransaction,
        onCleanupReceiptFile = cleanupOrphanedReceipt,
    )

    val groupRepository: GroupRepository = GroupRepository(
        groupDao = database.groupDao(),
        transactionRepository = transactionRepository,
        runInTransaction = runInDbTransaction,
        onWidgetRefresh = refreshWidgets,
    )

    val investmentHoldingRepository: InvestmentHoldingRepository = InvestmentHoldingRepository(
        investmentHoldingDao = database.investmentHoldingDao(),
    )

    val backupRepository: BackupRepository = BackupRepository(
        accountDao = database.accountDao(),
        categoryDao = database.categoryDao(),
        tagDao = database.tagDao(),
        transactionDao = database.transactionDao(),
        dailyCheckInDao = database.dailyCheckInDao(),
        budgetDao = database.budgetDao(),
        recurringRuleDao = database.recurringRuleDao(),
        savingsGoalDao = database.savingsGoalDao(),
        loanDao = database.loanDao(),
        tripDao = database.tripDao(),
        fxRateDao = database.fxRateDao(),
        receiptLineItemDao = database.receiptLineItemDao(),
        autoLogRuleDao = database.autoLogRuleDao(),
        pendingCaptureDao = database.pendingCaptureDao(),
        groupDao = database.groupDao(),
        investmentHoldingDao = database.investmentHoldingDao(),
        runInTransaction = runInDbTransaction,
        ensureSeeded = { ensureSeeded() },
        onWidgetRefresh = refreshWidgets,
    )

    suspend fun ensureSeeded() {
        accountRepository.ensureSeeded()
        categoryRepository.ensureSeeded()
    }

    suspend fun checkAndNotifyBudgetAlerts(today: LocalDate = LocalDate.now()) {
        if (!NotificationHelper.canPostNotifications(appContext, NotificationHelper.CHANNEL_BUDGET_ALERTS)) {
            return
        }
        val alerts = budgetRepository.evaluateAndMarkAlerts(today = today)
        if (alerts.isEmpty()) return
        val prefs = preferencesRepository.current()
        val fmt = MoneyFormatConfig(prefs.currencySymbol, prefs.decimalMode, hideBalances = false)
        alerts.forEach { alert ->
            val title = if (alert.thresholdPercent >= 100) {
                "Budget reached: ${alert.budgetName}"
            } else {
                "80% budget alert: ${alert.budgetName}"
            }
            val spentText = MoneyFormatter.format(alert.spentMinor, fmt, forceVisible = true)
            val limitText = MoneyFormatter.format(alert.limitMinor, fmt, forceVisible = true)
            NotificationHelper.showNotification(
                context = appContext,
                channelId = NotificationHelper.CHANNEL_BUDGET_ALERTS,
                channelName = "Budget Alerts",
                channelDescription = "Notifies at 80% and 100% of a budget period limit",
                notificationId = 9200 + (alert.budgetId.toInt() % 500) + alert.thresholdPercent,
                title = title,
                body = "$spentText of $limitText spent (${alert.periodLabel}).",
            )
        }
    }

    companion object {
        @Volatile
        private var instance: AppContainer? = null

        fun getInstance(context: Context): AppContainer =
            instance ?: synchronized(this) {
                instance ?: AppContainer(context).also { instance = it }
            }
    }
}
