package com.expensetracker.app

import com.expensetracker.app.data.local.dao.DailyCheckInDao
import com.expensetracker.app.data.local.dao.RecurringRuleDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.LoanPaymentEntity
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.RecurringRepository
import com.expensetracker.app.data.repository.StreakRepository
import com.expensetracker.app.domain.finance.LoanCalculator
import com.expensetracker.app.domain.finance.RecurringScheduleCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RecurringAndLoanCalculatorTest {

    @Test
    fun recurringSchedule_stepsIntervalsAndBackfillsMonthEndCleanly() {
        val dates = RecurringScheduleCalculator.generateDueDates(
            startDate = LocalDate.of(2026, 1, 31),
            upToInclusive = LocalDate.of(2026, 5, 31),
            frequency = RecurringFrequency.MONTHLY,
            intervalCount = 1,
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 28),
                LocalDate.of(2026, 4, 28),
                LocalDate.of(2026, 5, 28),
            ),
            dates,
        )

        // Quarterly subscription (฿900 every 3 months -> ฿300/mo, ฿3,600/yr)
        assertEquals(30_000L, RecurringScheduleCalculator.monthlyNormalizedMinor(90_000L, RecurringFrequency.MONTHLY, 3))
        assertEquals(360_000L, RecurringScheduleCalculator.yearlyNormalizedMinor(90_000L, RecurringFrequency.MONTHLY, 3))

        // Yearly subscription (฿1,200/yr -> ฿100/mo)
        assertEquals(10_000L, RecurringScheduleCalculator.monthlyNormalizedMinor(120_000L, RecurringFrequency.YEARLY, 1))
    }

    @Test
    fun processDueAutoLogRules_isIdempotentAcrossRepeatedRuns() = runBlocking {
        val zone = ZoneId.of("Asia/Bangkok")
        val today = LocalDate.of(2026, 12, 23)
        val ruleDao = InMemoryRecurringRuleDao().apply {
            items.add(
                RecurringRuleEntity(
                    id = 1L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 41_900L,
                    accountId = 2L,
                    categoryId = 7L,
                    payeeName = "Netflix",
                    frequency = RecurringFrequency.MONTHLY,
                    intervalCount = 1,
                    nextDueEpochDay = LocalDate.of(2026, 11, 20).toEpochDay(),
                    isSubscription = true,
                    autoLog = true,
                ),
            )
        }
        val txDao = MinimalTxDao()
        val checkInDao = MinimalCheckInDao()
        val repo = RecurringRepository(
            recurringRuleDao = ruleDao,
            transactionDao = txDao,
            streakRepository = StreakRepository(checkInDao, txDao),
        )

        // First run logs Nov 20 and Dec 20 (2 entries) and advances nextDue to Jan 20, 2027
        val firstCount = repo.processDueAutoLogRules(today = today, zoneId = zone)
        assertEquals(2, firstCount)
        assertEquals(2, txDao.txs.size)
        assertEquals(LocalDate.of(2027, 1, 20).toEpochDay(), ruleDao.items.single().nextDueEpochDay)
        assertEquals(LocalDate.of(2026, 12, 20).toEpochDay(), ruleDao.items.single().lastGeneratedEpochDay)

        // Second run on the same day must be a strict no-op (0 duplicates)
        val secondCount = repo.processDueAutoLogRules(today = today, zoneId = zone)
        assertEquals(0, secondCount)
        assertEquals(2, txDao.txs.size)
    }

    @Test
    fun loanCalculator_computesBigDecimalInterestSplitAndPayoffProjection() {
        // ฿100,000 principal at 12% APR -> monthly interest = 1% = ฿1,000 (100,000 minor)
        val split = LoanCalculator.suggestPaymentSplit(
            remainingPrincipalMinor = 10_000_000L,
            paymentAmountMinor = 500_000L,
            annualInterestRatePct = 12.0,
        )
        assertEquals(100_000L, split.interestPortionMinor)
        assertEquals(400_000L, split.principalPortionMinor)

        val loan = LoanEntity(
            id = 1L,
            kind = LoanKind.NAMED_LOAN,
            counterpartyName = "Car Loan",
            principalMinor = 10_000_000L,
            interestRateAnnualPct = 6.0,
            monthlyPaymentMinor = 1_000_000L,
            dueDayOfMonth = 5,
            startEpochDay = LocalDate.of(2026, 1, 1).toEpochDay(),
        )
        val summary = LoanCalculator.evaluate(
            LoanWithPayments(
                loan = loan,
                payments = listOf(
                    LoanPaymentEntity(1L, 1L, 1_000_000L, 950_000L, 50_000L),
                ),
            ),
            today = LocalDate.of(2026, 12, 23),
        )
        assertEquals(9_050_000L, summary.remainingPrincipalMinor)
        assertEquals(50_000L, summary.totalInterestPaidMinor)
        assertNotNull(summary.projectedMonthsRemaining)
        assertEquals(10, summary.projectedMonthsRemaining)

        // Payment below monthly interest cannot amortize -> null
        assertNull(LoanCalculator.projectMonthsToPayoff(10_000_000L, 50_000L, 12.0))
    }
}

private class InMemoryRecurringRuleDao : RecurringRuleDao {
    val items = mutableListOf<RecurringRuleEntity>()
    override fun observeAll(): Flow<List<RecurringRuleEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<RecurringRuleEntity> = items.toList()
    override suspend fun getActiveSync(): List<RecurringRuleEntity> = items.filter { !it.isPaused }
    override suspend fun getById(id: Long): RecurringRuleEntity? = items.firstOrNull { it.id == id }
    override suspend fun insert(rule: RecurringRuleEntity): Long {
        val nextId = if (rule.id == 0L) (items.maxOfOrNull { it.id } ?: 0L) + 1L else rule.id
        items.add(rule.copy(id = nextId))
        return nextId
    }
    override suspend fun insertAllReplace(rules: List<RecurringRuleEntity>) { items.addAll(rules) }
    override suspend fun update(rule: RecurringRuleEntity) {
        val idx = items.indexOfFirst { it.id == rule.id }
        if (idx >= 0) items[idx] = rule
    }
    override suspend fun renamePayee(oldPayee: String, newPayee: String) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { items.clear() }
}

private class MinimalTxDao : TransactionDao {
    val txs = mutableListOf<TransactionEntity>()
    override fun observeAllTransactionsWithDetails(): Flow<List<TransactionWithDetails>> = MutableStateFlow(emptyList())
    override fun observeTransactionsWithDetailsBetween(startInclusive: Long, endExclusive: Long): Flow<List<TransactionWithDetails>> = MutableStateFlow(emptyList())
    override suspend fun getTransactionsWithDetailsBetweenSync(startInclusive: Long, endExclusive: Long): List<TransactionWithDetails> = emptyList()
    override suspend fun getAllTransactionsWithDetailsSync(): List<TransactionWithDetails> = emptyList()
    override suspend fun getByIdSync(id: Long): TransactionEntity? = txs.firstOrNull { it.id == id }
    override suspend fun countByReceiptImagePath(path: String): Int = txs.count { it.receiptImagePath == path }
    override suspend fun getAllTransactionsSync(): List<TransactionEntity> = txs.toList()
    override suspend fun getAllSplitsSync(): List<TransactionSplitEntity> = emptyList()
    override suspend fun getAllTagCrossRefsSync(): List<TransactionTagCrossRef> = emptyList()
    override suspend fun countBetweenSync(startInclusive: Long, endExclusive: Long): Int =
        txs.count { it.timestampMillis in startInclusive until endExclusive && !(it.note?.startsWith("Transfer fee:") ?: false) }
    override fun observeRecentPayees(): Flow<List<String>> = MutableStateFlow(emptyList())
    override suspend fun insertTransaction(transaction: TransactionEntity): Long {
        val nextId = if (transaction.id == 0L) (txs.maxOfOrNull { it.id } ?: 0L) + 1L else transaction.id
        txs.add(transaction.copy(id = nextId))
        return nextId
    }
    override suspend fun insertTransactionsReplace(transactions: List<TransactionEntity>) { txs.addAll(transactions) }
    override suspend fun updateTransaction(transaction: TransactionEntity) = Unit
    override suspend fun deleteTransaction(transaction: TransactionEntity) { txs.removeAll { it.id == transaction.id } }
    override suspend fun insertSplits(splits: List<TransactionSplitEntity>) = Unit
    override suspend fun deleteSplitsForTransaction(transactionId: Long) = Unit
    override suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>) = Unit
    override suspend fun deleteTagCrossRefsForTransaction(transactionId: Long) = Unit
    override suspend fun reassignParentCategoryOnTransactions(oldCategoryId: Long, newCategoryId: Long) = Unit
    override suspend fun clearSubCategoryOnTransactions(oldSubCategoryId: Long) = Unit
    override suspend fun reassignRefundCategoryOnTransactions(oldCategoryId: Long, newCategoryId: Long) = Unit
    override suspend fun reassignParentCategoryOnSplits(oldCategoryId: Long, newCategoryId: Long) = Unit
    override suspend fun clearSubCategoryOnSplits(oldSubCategoryId: Long) = Unit
    override suspend fun renamePayee(oldPayee: String, newPayee: String) = Unit
    override suspend fun clearTripOnTransactions(tripId: Long) = Unit
    override suspend fun deleteAllTagCrossRefs() = Unit
    override suspend fun deleteAllSplits() = Unit
    override suspend fun deleteAllTransactions() { txs.clear() }
}

private class MinimalCheckInDao : DailyCheckInDao {
    val items = mutableListOf<DailyCheckInEntity>()
    override fun observeAll(): Flow<List<DailyCheckInEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<DailyCheckInEntity> = items.toList()
    override suspend fun getByDateSync(epochDay: Long): DailyCheckInEntity? = items.firstOrNull { it.dateEpochDay == epochDay }
    override suspend fun upsert(checkIn: DailyCheckInEntity) {
        items.removeAll { it.dateEpochDay == checkIn.dateEpochDay }
        items.add(checkIn)
    }
    override suspend fun insertAllReplace(checkIns: List<DailyCheckInEntity>) { items.addAll(checkIns) }
    override suspend fun deleteAll() { items.clear() }
}
