package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FxRateDao {
    @Query("SELECT * FROM fx_rate_cache ORDER BY pairKey ASC")
    fun observeAll(): Flow<List<FxRateCacheEntity>>

    @Query("SELECT * FROM fx_rate_cache ORDER BY pairKey ASC")
    suspend fun getAllSync(): List<FxRateCacheEntity>

    @Query("SELECT * FROM fx_rate_cache WHERE pairKey = :pairKey LIMIT 1")
    suspend fun getByPairKey(pairKey: String): FxRateCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rate: FxRateCacheEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(rates: List<FxRateCacheEntity>)

    @Query("DELETE FROM fx_rate_cache WHERE pairKey = :pairKey")
    suspend fun deleteByPairKey(pairKey: String)

    @Query("DELETE FROM fx_rate_cache")
    suspend fun deleteAll()
}
