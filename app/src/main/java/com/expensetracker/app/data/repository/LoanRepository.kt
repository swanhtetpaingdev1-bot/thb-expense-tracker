package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.LoanDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.LoanPaymentEntity
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class LoanRepository(
    private val loanDao: LoanDao,
    private val transactionDao: TransactionDao,
    private val streakRepository: StreakRepository,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onWidgetRefresh: suspend () -> Unit = {},
) {
    fun observeLoans(): Flow<List<LoanWithPayments>> = loanDao.observeAllWithPayments()

    suspend fun saveLoan(
        existingId: Long = 0L,
        kind: LoanKind,
        counterpartyName: String,
        principalMinor: Long,
        interestRateAnnualPct: Double? = null,
        monthlyPaymentMinor: Long? = null,
        dueDayOfMonth: Int? = null,
        dueEpochDay: Long? = null,
        startEpochDay: Long = LocalDate.now().toEpochDay(),
        note: String? = null,
        reminderEnabled: Boolean = false,
    ): Result<LoanEntity> = runCatching {
        val trimmed = counterpartyName.trim()
        require(trimmed.isNotEmpty()) { "Name cannot be empty" }
        require(principalMinor > 0L) { "Principal must be greater than zero" }
        val existing = if (existingId > 0L) loanDao.getById(existingId) else null
        val entity = LoanEntity(
            id = existingId,
            kind = kind,
            counterpartyName = trimmed,
            principalMinor = principalMinor,
            interestRateAnnualPct = interestRateAnnualPct?.takeIf { it >= 0.0 },
            monthlyPaymentMinor = monthlyPaymentMinor?.takeIf { it > 0L },
            dueDayOfMonth = dueDayOfMonth?.coerceIn(1, 28),
            dueEpochDay = dueEpochDay,
            startEpochDay = startEpochDay,
            isClosed = existing?.isClosed ?: false,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            reminderEnabled = reminderEnabled,
        )
        val savedId = if (existingId > 0L) {
            loanDao.updateLoan(entity)
            existingId
        } else {
            loanDao.insertLoan(entity)
        }
        entity.copy(id = savedId)
    }

    suspend fun recordPayment(
        loanId: Long,
        amountMinor: Long,
        principalPortionMinor: Long,
        interestPortionMinor: Long,
        accountIdForTransaction: Long? = null,
        currencyCode: String = "THB",
        note: String? = null,
        timestampMillis: Long = System.currentTimeMillis(),
    ): Result<Unit> {
        var loggedTx = false
        val result = runCatching {
            require(amountMinor > 0L) { "Payment amount must be greater than zero" }
            require(principalPortionMinor >= 0L && interestPortionMinor >= 0L) {
                "Principal and interest portions cannot be negative"
            }
            require(principalPortionMinor + interestPortionMinor == amountMinor) {
                "Principal + Interest must equal payment amount"
            }
            runInTransaction {
                val loan = loanDao.getById(loanId) ?: error("Loan not found")
                val txId = if (accountIdForTransaction != null) {
                    val txType = if (loan.kind == LoanKind.LEND) TransactionType.INCOME else TransactionType.EXPENSE
                    val catId = if (txType == TransactionType.INCOME) {
                        SeedDefaults.OTHER_INCOME_CATEGORY_ID
                    } else {
                        SeedDefaults.BILLS_CATEGORY_ID
                    }
                    loggedTx = true
                    transactionDao.insertTransaction(
                        TransactionEntity(
                            type = txType,
                            amountMinor = amountMinor,
                            accountId = accountIdForTransaction,
                            categoryId = catId,
                            payeeName = loan.counterpartyName,
                            note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Loan payment: ${loan.counterpartyName}",
                            timestampMillis = timestampMillis,
                            hasTime = true,
                            currencyCode = currencyCode,
                        ),
                    )
                } else {
                    null
                }

                loanDao.insertPayment(
                    LoanPaymentEntity(
                        loanId = loanId,
                        amountMinor = amountMinor,
                        principalPortionMinor = principalPortionMinor,
                        interestPortionMinor = interestPortionMinor,
                        transactionId = txId,
                        timestampMillis = timestampMillis,
                        note = note?.trim()?.takeIf { it.isNotEmpty() },
                    ),
                )

                val allPayments = loanDao.getPaymentsForLoanSync(loanId)
                val totalPrincipalPaid = allPayments.sumOf { it.principalPortionMinor }
                if (totalPrincipalPaid >= loan.principalMinor && !loan.isClosed) {
                    loanDao.updateLoan(loan.copy(isClosed = true))
                }
            }
            if (loggedTx) {
                val zoneId = ZoneId.systemDefault()
                val date = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
                streakRepository.syncCountForDate(date, zoneId)
            }
        }
        if (result.isSuccess && loggedTx) onWidgetRefresh()
        return result
    }

    suspend fun setClosed(loanId: Long, closed: Boolean): Result<Unit> = runCatching {
        val loan = loanDao.getById(loanId) ?: error("Loan not found")
        loanDao.updateLoan(loan.copy(isClosed = closed))
    }

    suspend fun deleteLoan(loanId: Long): Result<Unit> = runCatching {
        loanDao.deleteLoanById(loanId)
    }

    suspend fun getLoansDueForReminder(today: LocalDate = LocalDate.now()): List<LoanEntity> {
        val todayEpoch = today.toEpochDay()
        val dayOfMonth = today.dayOfMonth
        return loanDao.getAllLoansSync().filter { loan ->
            if (loan.isClosed || !loan.reminderEnabled) return@filter false
            val matchesFixedDue = loan.dueEpochDay != null && (loan.dueEpochDay - todayEpoch) in 0L..2L
            val matchesMonthlyDue = loan.dueDayOfMonth != null && loan.dueDayOfMonth == dayOfMonth
            matchesFixedDue || matchesMonthlyDue
        }
    }
}
