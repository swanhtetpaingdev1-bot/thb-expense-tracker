package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.BudgetDao
import com.expensetracker.app.data.local.dao.CategoryDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.domain.finance.BudgetCalculator
import com.expensetracker.app.domain.finance.BudgetStatus
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId

data class TriggeredBudgetAlert(
    val budgetId: Long,
    val budgetName: String,
    val thresholdPercent: Int, // 80 or 100
    val spentMinor: Long,
    val limitMinor: Long,
    val periodLabel: String,
)

class BudgetRepository(
    private val budgetDao: BudgetDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
) {
    fun observeBudgets(): Flow<List<BudgetEntity>> = budgetDao.observeAll()

    suspend fun saveBudget(
        existingId: Long = 0L,
        name: String,
        categoryId: Long?,
        subCategoryId: Long?,
        periodType: BudgetPeriodType,
        limitMinor: Long,
        monthlyOverrides: Map<String, Long> = emptyMap(),
        rolloverEnabled: Boolean,
        startDayOfMonth: Int = 1,
    ): Result<BudgetEntity> = runCatching {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Budget name cannot be empty" }
        require(limitMinor > 0L) { "Budget limit must be greater than zero" }
        val existing = if (existingId > 0L) budgetDao.getById(existingId) else null
        val entity = BudgetEntity(
            id = existingId,
            name = trimmed,
            categoryId = categoryId,
            subCategoryId = if (categoryId == null) null else subCategoryId,
            periodType = periodType,
            limitMinor = limitMinor,
            monthlyOverridesJson = BudgetCalculator.encodeMonthlyOverrides(monthlyOverrides),
            rolloverEnabled = rolloverEnabled,
            startDayOfMonth = startDayOfMonth.coerceIn(1, 28),
            isArchived = existing?.isArchived ?: false,
            alert80LastPeriodKey = existing?.alert80LastPeriodKey,
            alert100LastPeriodKey = existing?.alert100LastPeriodKey,
        )
        val savedId = if (existingId > 0L) {
            budgetDao.update(entity)
            existingId
        } else {
            budgetDao.insert(entity)
        }
        entity.copy(id = savedId)
    }

    suspend fun setArchived(id: Long, archived: Boolean): Result<Unit> = runCatching {
        val current = budgetDao.getById(id) ?: error("Budget not found")
        budgetDao.update(current.copy(isArchived = archived))
    }

    suspend fun deleteBudget(id: Long): Result<Unit> = runCatching {
        budgetDao.deleteById(id)
    }

    /**
     * Evaluates active budgets and atomically marks alert keys so each threshold fires at most once per period.
     */
    suspend fun evaluateAndMarkAlerts(
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<TriggeredBudgetAlert> {
        val triggered = mutableListOf<TriggeredBudgetAlert>()
        runInTransaction {
            val budgets = budgetDao.getActiveSync()
            if (budgets.isEmpty()) return@runInTransaction
            val transactions = transactionDao.getAllTransactionsWithDetailsSync()
            val categoriesById = categoryDao.getAllCategoriesSync().associateBy { it.id }

            for (budget in budgets) {
                val status: BudgetStatus = BudgetCalculator.evaluateBudget(
                    budget = budget,
                    transactions = transactions,
                    categoriesById = categoriesById,
                    today = today,
                    zoneId = zoneId,
                )
                if (status.shouldAlert100) {
                    budgetDao.update(
                        budget.copy(
                            alert80LastPeriodKey = status.window.periodKey,
                            alert100LastPeriodKey = status.window.periodKey,
                        ),
                    )
                    triggered.add(
                        TriggeredBudgetAlert(
                            budgetId = budget.id,
                            budgetName = budget.name,
                            thresholdPercent = 100,
                            spentMinor = status.spentMinor,
                            limitMinor = status.effectiveLimitMinor,
                            periodLabel = status.window.label,
                        ),
                    )
                } else if (status.shouldAlert80) {
                    budgetDao.update(budget.copy(alert80LastPeriodKey = status.window.periodKey))
                    triggered.add(
                        TriggeredBudgetAlert(
                            budgetId = budget.id,
                            budgetName = budget.name,
                            thresholdPercent = 80,
                            spentMinor = status.spentMinor,
                            limitMinor = status.effectiveLimitMinor,
                            periodLabel = status.window.label,
                        ),
                    )
                }
            }
        }
        return triggered
    }
}
