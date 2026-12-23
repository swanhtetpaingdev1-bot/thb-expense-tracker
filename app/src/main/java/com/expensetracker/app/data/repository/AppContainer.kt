package com.expensetracker.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.expensetracker.app.data.local.AppDatabase
import com.expensetracker.app.data.local.preferences.UserPreferencesRepository
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    val transactionRepository: TransactionRepository = TransactionRepository(
        transactionDao = database.transactionDao(),
        tagDao = database.tagDao(),
        streakRepository = streakRepository,
        preferencesRepository = preferencesRepository,
        runInTransaction = runInDbTransaction,
        onWidgetRefresh = refreshWidgets,
    )

    val backupRepository: BackupRepository = BackupRepository(
        accountDao = database.accountDao(),
        categoryDao = database.categoryDao(),
        tagDao = database.tagDao(),
        transactionDao = database.transactionDao(),
        dailyCheckInDao = database.dailyCheckInDao(),
        runInTransaction = runInDbTransaction,
        ensureSeeded = { ensureSeeded() },
        onWidgetRefresh = refreshWidgets,
    )

    suspend fun ensureSeeded() {
        accountRepository.ensureSeeded()
        categoryRepository.ensureSeeded()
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
