package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AutoLogRuleDao {
    @Query("SELECT * FROM auto_log_rules ORDER BY id DESC")
    fun observeAll(): Flow<List<AutoLogRuleEntity>>

    @Query("SELECT * FROM auto_log_rules ORDER BY id ASC")
    suspend fun getAllSync(): List<AutoLogRuleEntity>

    @Query("SELECT * FROM auto_log_rules WHERE isEnabled = 1 ORDER BY id ASC")
    suspend fun getEnabledSync(): List<AutoLogRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: AutoLogRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(rules: List<AutoLogRuleEntity>)

    @Update
    suspend fun update(rule: AutoLogRuleEntity)

    @Query("DELETE FROM auto_log_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM auto_log_rules")
    suspend fun deleteAll()
}
