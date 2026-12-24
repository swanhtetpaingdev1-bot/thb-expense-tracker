package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Transaction
    @Query("SELECT * FROM transactions ORDER BY timestampMillis DESC, id DESC")
    fun observeAllTransactionsWithDetails(): Flow<List<TransactionWithDetails>>

    @Transaction
    @Query(
        "SELECT * FROM transactions " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive " +
            "ORDER BY timestampMillis DESC, id DESC",
    )
    fun observeTransactionsWithDetailsBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<TransactionWithDetails>>

    @Transaction
    @Query(
        "SELECT * FROM transactions " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive " +
            "ORDER BY timestampMillis DESC, id DESC",
    )
    suspend fun getTransactionsWithDetailsBetweenSync(
        startInclusive: Long,
        endExclusive: Long,
    ): List<TransactionWithDetails>

    @Transaction
    @Query("SELECT * FROM transactions ORDER BY timestampMillis DESC, id DESC")
    suspend fun getAllTransactionsWithDetailsSync(): List<TransactionWithDetails>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getByIdSync(id: Long): TransactionEntity?

    @Query("SELECT COUNT(*) FROM transactions WHERE receiptImagePath = :path")
    suspend fun countByReceiptImagePath(path: String): Int

    @Query("SELECT * FROM transactions ORDER BY id ASC")
    suspend fun getAllTransactionsSync(): List<TransactionEntity>

    @Query("SELECT * FROM transaction_splits ORDER BY id ASC")
    suspend fun getAllSplitsSync(): List<TransactionSplitEntity>

    @Query("SELECT * FROM transaction_tag_cross_ref ORDER BY transactionId ASC, tagId ASC")
    suspend fun getAllTagCrossRefsSync(): List<TransactionTagCrossRef>

    @Query(
        "SELECT COUNT(*) FROM transactions " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive " +
            "AND (note IS NULL OR note NOT LIKE 'Transfer fee:%')",
    )
    suspend fun countBetweenSync(
        startInclusive: Long,
        endExclusive: Long,
    ): Int

    @Query(
        "SELECT payeeName FROM transactions " +
            "WHERE payeeName IS NOT NULL AND TRIM(payeeName) != '' " +
            "GROUP BY payeeName " +
            "ORDER BY MAX(timestampMillis) DESC LIMIT 60",
    )
    fun observeRecentPayees(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactionsReplace(transactions: List<TransactionEntity>)

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSplits(splits: List<TransactionSplitEntity>)

    @Query("DELETE FROM transaction_splits WHERE transactionId = :transactionId")
    suspend fun deleteSplitsForTransaction(transactionId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>)

    @Query("DELETE FROM transaction_tag_cross_ref WHERE transactionId = :transactionId")
    suspend fun deleteTagCrossRefsForTransaction(transactionId: Long)

    @Query("UPDATE transactions SET categoryId = :newCategoryId, subCategoryId = NULL WHERE categoryId = :oldCategoryId")
    suspend fun reassignParentCategoryOnTransactions(
        oldCategoryId: Long,
        newCategoryId: Long,
    )

    @Query("UPDATE transactions SET subCategoryId = NULL WHERE subCategoryId = :oldSubCategoryId")
    suspend fun clearSubCategoryOnTransactions(oldSubCategoryId: Long)

    @Query("UPDATE transactions SET refundForCategoryId = :newCategoryId WHERE refundForCategoryId = :oldCategoryId")
    suspend fun reassignRefundCategoryOnTransactions(
        oldCategoryId: Long,
        newCategoryId: Long,
    )

    @Query("UPDATE transaction_splits SET categoryId = :newCategoryId, subCategoryId = NULL WHERE categoryId = :oldCategoryId")
    suspend fun reassignParentCategoryOnSplits(
        oldCategoryId: Long,
        newCategoryId: Long,
    )

    @Query("UPDATE transaction_splits SET subCategoryId = NULL WHERE subCategoryId = :oldSubCategoryId")
    suspend fun clearSubCategoryOnSplits(oldSubCategoryId: Long)

    @Query("UPDATE transactions SET payeeName = :newPayee WHERE LOWER(TRIM(payeeName)) = LOWER(TRIM(:oldPayee))")
    suspend fun renamePayee(
        oldPayee: String,
        newPayee: String,
    )

    @Query("UPDATE transactions SET tripId = NULL WHERE tripId = :tripId")
    suspend fun clearTripOnTransactions(tripId: Long)

    @Query("DELETE FROM transaction_tag_cross_ref")
    suspend fun deleteAllTagCrossRefs()

    @Query("DELETE FROM transaction_splits")
    suspend fun deleteAllSplits()

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()
}
