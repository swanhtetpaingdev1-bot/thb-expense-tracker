package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyCheckInDao {
    @Query("SELECT * FROM daily_check_ins ORDER BY dateEpochDay DESC")
    fun observeAll(): Flow<List<DailyCheckInEntity>>

    @Query("SELECT * FROM daily_check_ins ORDER BY dateEpochDay ASC")
    suspend fun getAllSync(): List<DailyCheckInEntity>

    @Query("SELECT * FROM daily_check_ins WHERE dateEpochDay = :epochDay LIMIT 1")
    suspend fun getByDateSync(epochDay: Long): DailyCheckInEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(checkIn: DailyCheckInEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(checkIns: List<DailyCheckInEntity>)

    @Query("DELETE FROM daily_check_ins")
    suspend fun deleteAll()
}
