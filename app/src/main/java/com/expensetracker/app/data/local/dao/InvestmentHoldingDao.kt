package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InvestmentHoldingDao {
    @Query("SELECT * FROM investment_holdings ORDER BY currentValueMinor DESC, id ASC")
    fun observeAll(): Flow<List<InvestmentHoldingEntity>>

    @Query("SELECT * FROM investment_holdings ORDER BY id ASC")
    suspend fun getAllSync(): List<InvestmentHoldingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(holding: InvestmentHoldingEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(holdings: List<InvestmentHoldingEntity>)

    @Update
    suspend fun update(holding: InvestmentHoldingEntity)

    @Query("DELETE FROM investment_holdings WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM investment_holdings")
    suspend fun deleteAll()
}
