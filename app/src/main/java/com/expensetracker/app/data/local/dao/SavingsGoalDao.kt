package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.expensetracker.app.data.local.entity.GoalContributionEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.SavingsGoalWithContributions
import kotlinx.coroutines.flow.Flow

@Dao
interface SavingsGoalDao {
    @Transaction
    @Query("SELECT * FROM savings_goals ORDER BY isArchived ASC, sortOrder ASC, id ASC")
    fun observeAllWithContributions(): Flow<List<SavingsGoalWithContributions>>

    @Query("SELECT * FROM savings_goals ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllGoalsSync(): List<SavingsGoalEntity>

    @Query("SELECT * FROM savings_goals WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavingsGoalEntity?

    @Query("SELECT * FROM goal_contributions ORDER BY id ASC")
    suspend fun getAllContributionsSync(): List<GoalContributionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoal(goal: SavingsGoalEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllGoalsReplace(goals: List<SavingsGoalEntity>)

    @Update
    suspend fun updateGoal(goal: SavingsGoalEntity)

    @Update
    suspend fun updateAllGoals(goals: List<SavingsGoalEntity>)

    @Query("DELETE FROM savings_goals WHERE id = :id")
    suspend fun deleteGoalById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContribution(contribution: GoalContributionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllContributionsReplace(contributions: List<GoalContributionEntity>)

    @Query("DELETE FROM goal_contributions WHERE id = :id")
    suspend fun deleteContributionById(id: Long)

    @Query("DELETE FROM goal_contributions")
    suspend fun deleteAllContributions()

    @Query("DELETE FROM savings_goals")
    suspend fun deleteAllGoals()
}
