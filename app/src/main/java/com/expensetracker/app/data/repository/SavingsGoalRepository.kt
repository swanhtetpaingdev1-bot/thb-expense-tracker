package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.SavingsGoalDao
import com.expensetracker.app.data.local.entity.GoalContributionEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.SavingsGoalWithContributions
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.flow.Flow

class SavingsGoalRepository(
    private val savingsGoalDao: SavingsGoalDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
) {
    fun observeGoals(): Flow<List<SavingsGoalWithContributions>> = savingsGoalDao.observeAllWithContributions()

    suspend fun saveGoal(
        existingId: Long = 0L,
        name: String,
        targetMinor: Long,
        targetEpochDay: Long? = null,
        linkedAccountId: Long? = null,
        colorHex: String = "#0F766E",
        iconName: String = "goal",
    ): Result<SavingsGoalEntity> = runCatching {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Goal name cannot be empty" }
        require(targetMinor > 0L) { "Target amount must be greater than zero" }
        val existing = if (existingId > 0L) savingsGoalDao.getById(existingId) else null
        val all = savingsGoalDao.getAllGoalsSync()
        val sort = existing?.sortOrder ?: ((all.maxOfOrNull { it.sortOrder } ?: -1) + 1)

        val entity = SavingsGoalEntity(
            id = existingId,
            name = trimmed,
            targetMinor = targetMinor,
            savedMinor = existing?.savedMinor ?: 0L,
            targetEpochDay = targetEpochDay,
            linkedAccountId = linkedAccountId,
            colorHex = CategoryVisuals.normalizeColorHex(colorHex),
            iconName = iconName,
            sortOrder = sort,
            isArchived = existing?.isArchived ?: false,
        )
        val savedId = if (existingId > 0L) {
            savingsGoalDao.updateGoal(entity)
            existingId
        } else {
            savingsGoalDao.insertGoal(entity)
        }
        entity.copy(id = savedId)
    }

    suspend fun addContribution(
        goalId: Long,
        amountMinor: Long,
        note: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
    ): Result<Unit> = runCatching {
        require(amountMinor != 0L) { "Contribution amount cannot be zero" }
        runInTransaction {
            val goal = savingsGoalDao.getById(goalId) ?: error("Savings goal not found")
            val newSaved = (goal.savedMinor + amountMinor).coerceAtLeast(0L)
            savingsGoalDao.insertContribution(
                GoalContributionEntity(
                    goalId = goalId,
                    amountMinor = amountMinor,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                    timestampMillis = timestampMillis,
                ),
            )
            savingsGoalDao.updateGoal(goal.copy(savedMinor = newSaved))
        }
    }

    suspend fun moveGoal(goalId: Long, moveUp: Boolean): Result<Unit> = runCatching {
        val active = savingsGoalDao.getAllGoalsSync()
            .filter { !it.isArchived }
            .sortedWith(compareBy<SavingsGoalEntity> { it.sortOrder }.thenBy { it.id })
            .toMutableList()
        val idx = active.indexOfFirst { it.id == goalId }
        if (idx == -1) return@runCatching
        val nextIdx = if (moveUp) idx - 1 else idx + 1
        if (nextIdx !in active.indices) return@runCatching

        val moved = active.removeAt(idx)
        active.add(nextIdx, moved)
        val reindexed = active.mapIndexed { order, item -> item.copy(sortOrder = order) }
        runInTransaction { savingsGoalDao.updateAllGoals(reindexed) }
    }

    suspend fun setArchived(goalId: Long, archived: Boolean): Result<Unit> = runCatching {
        val current = savingsGoalDao.getById(goalId) ?: error("Savings goal not found")
        savingsGoalDao.updateGoal(current.copy(isArchived = archived))
    }

    suspend fun deleteGoal(goalId: Long): Result<Unit> = runCatching {
        savingsGoalDao.deleteGoalById(goalId)
    }
}
