package com.expensetracker.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY timestampMillis DESC, id DESC")
    fun observeAllExpenses(): Flow<List<ExpenseEntity>>

    @Query(
        "SELECT * FROM expenses " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive " +
            "ORDER BY timestampMillis DESC, id DESC",
    )
    fun observeExpensesBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<ExpenseEntity>>

    @Query("SELECT COUNT(*) FROM expenses")
    fun observeTotalExpenseCount(): Flow<Int>

    @Query("SELECT * FROM expenses ORDER BY timestampMillis DESC, id DESC")
    suspend fun getAllExpensesForExport(): List<ExpenseEntity>

    @Query(
        "SELECT COALESCE(SUM(amountSatang), 0) FROM expenses " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive",
    )
    fun observeTotalBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<Long>

    @Query(
        "SELECT COALESCE(SUM(amountSatang), 0) FROM expenses " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive",
    )
    suspend fun getTotalBetweenSync(
        startInclusive: Long,
        endExclusive: Long,
    ): Long

    @Query(
        "SELECT categoryId, COALESCE(SUM(amountSatang), 0) AS totalSatang FROM expenses " +
            "WHERE timestampMillis >= :startInclusive AND timestampMillis < :endExclusive " +
            "GROUP BY categoryId",
    )
    fun observeCategoryTotalsBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<CategorySpendTuple>>

    @Query("UPDATE expenses SET categoryId = :newCategoryId WHERE categoryId = :oldCategoryId")
    suspend fun reassignCategory(
        oldCategoryId: Long,
        newCategoryId: Long,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(expense: ExpenseEntity): Long

    @Update
    suspend fun update(expense: ExpenseEntity)

    @Delete
    suspend fun delete(expense: ExpenseEntity)
}
