package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanPaymentEntity
import com.expensetracker.app.data.local.entity.LoanWithPayments
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanDao {
    @Transaction
    @Query("SELECT * FROM loans ORDER BY isClosed ASC, startEpochDay DESC, id DESC")
    fun observeAllWithPayments(): Flow<List<LoanWithPayments>>

    @Transaction
    @Query("SELECT * FROM loans WHERE isClosed = 0 ORDER BY startEpochDay DESC, id DESC")
    suspend fun getActiveWithPaymentsSync(): List<LoanWithPayments>

    @Query("SELECT * FROM loans ORDER BY id ASC")
    suspend fun getAllLoansSync(): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): LoanEntity?

    @Query("SELECT * FROM loan_payments ORDER BY id ASC")
    suspend fun getAllPaymentsSync(): List<LoanPaymentEntity>

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId ORDER BY timestampMillis DESC, id DESC")
    suspend fun getPaymentsForLoanSync(loanId: Long): List<LoanPaymentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLoan(loan: LoanEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllLoansReplace(loans: List<LoanEntity>)

    @Update
    suspend fun updateLoan(loan: LoanEntity)

    @Query("DELETE FROM loans WHERE id = :id")
    suspend fun deleteLoanById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: LoanPaymentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllPaymentsReplace(payments: List<LoanPaymentEntity>)

    @Query("DELETE FROM loan_payments WHERE id = :id")
    suspend fun deletePaymentById(id: Long)

    @Query("DELETE FROM loan_payments")
    suspend fun deleteAllPayments()

    @Query("DELETE FROM loans")
    suspend fun deleteAllLoans()
}
