package com.expensetracker.app.data

import android.content.Context
import com.expensetracker.app.util.DateRangeUtils
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.ZoneId

class ExpenseRepository private constructor(
    private val appContext: Context,
    private val dao: ExpenseDao,
) {
    fun observeAllExpenses(): Flow<List<ExpenseEntity>> = dao.observeAllExpenses()

    fun observeExpensesBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<ExpenseEntity>> = dao.observeExpensesBetween(startInclusive, endExclusive)

    fun observeTotalExpenseCount(): Flow<Int> = dao.observeTotalExpenseCount()

    fun observeTotalBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<Long> = dao.observeTotalBetween(startInclusive, endExclusive)

    fun observeCategoryTotalsBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<CategorySpendTuple>> = dao.observeCategoryTotalsBetween(startInclusive, endExclusive)

    suspend fun getAllExpensesForExport(): List<ExpenseEntity> =
        withContext(Dispatchers.IO) {
            dao.getAllExpensesForExport()
        }

    suspend fun getSpendSummarySync(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): SpendSummary =
        withContext(Dispatchers.IO) {
            val todayRange = DateRangeUtils.todayRange(clock, zoneId)
            val monthRange = DateRangeUtils.currentMonthRange(clock, zoneId)
            SpendSummary(
                todaySatang = dao.getTotalBetweenSync(todayRange.startInclusive, todayRange.endExclusive),
                monthSatang = dao.getTotalBetweenSync(monthRange.startInclusive, monthRange.endExclusive),
            )
        }

    suspend fun addExpense(
        amountSatang: Long,
        categoryId: Long,
        note: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ): Long {
        val insertedId = withContext(Dispatchers.IO) {
            dao.insert(
                ExpenseEntity(
                    amountSatang = amountSatang,
                    categoryId = categoryId,
                    note = note.trim(),
                    timestampMillis = timestampMillis,
                ),
            )
        }
        WidgetUpdater.refreshAll(appContext)
        return insertedId
    }

    suspend fun restoreExpense(expense: ExpenseEntity) {
        withContext(Dispatchers.IO) {
            dao.insert(expense)
        }
        WidgetUpdater.refreshAll(appContext)
    }

    suspend fun updateExpense(expense: ExpenseEntity) {
        withContext(Dispatchers.IO) {
            dao.update(expense.copy(note = expense.note.trim()))
        }
        WidgetUpdater.refreshAll(appContext)
    }

    suspend fun deleteExpense(expense: ExpenseEntity) {
        withContext(Dispatchers.IO) {
            dao.delete(expense)
        }
        WidgetUpdater.refreshAll(appContext)
    }

    companion object {
        @Volatile
        private var instance: ExpenseRepository? = null

        fun getInstance(context: Context): ExpenseRepository =
            instance ?: synchronized(this) {
                val appContext = context.applicationContext
                instance ?: ExpenseRepository(
                    appContext = appContext,
                    dao = ExpenseDatabase.getInstance(appContext).expenseDao(),
                ).also { instance = it }
            }
    }
}
