package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.expensetracker.app.data.local.entity.ReceiptLineItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReceiptLineItemDao {
    @Query("SELECT * FROM receipt_line_items WHERE transactionId = :transactionId ORDER BY id ASC")
    fun observeForTransaction(transactionId: Long): Flow<List<ReceiptLineItemEntity>>

    @Query("SELECT * FROM receipt_line_items WHERE transactionId = :transactionId ORDER BY id ASC")
    suspend fun getForTransactionSync(transactionId: Long): List<ReceiptLineItemEntity>

    @Query("SELECT * FROM receipt_line_items ORDER BY id ASC")
    suspend fun getAllSync(): List<ReceiptLineItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(items: List<ReceiptLineItemEntity>)

    @Query("DELETE FROM receipt_line_items WHERE transactionId = :transactionId")
    suspend fun deleteForTransaction(transactionId: Long)

    @Query("DELETE FROM receipt_line_items")
    suspend fun deleteAll()
}
