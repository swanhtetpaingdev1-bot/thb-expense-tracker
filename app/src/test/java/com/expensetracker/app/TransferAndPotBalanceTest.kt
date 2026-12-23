package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.AccountRepository
import com.expensetracker.app.data.repository.TransactionRepository
import com.expensetracker.app.domain.finance.MonthProjectionCalculator
import com.expensetracker.app.domain.finance.ReportCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TransferAndPotBalanceTest {

    @Test
    fun transferToPotUpdatesBothBalancesWithoutInflatingIncomeOrExpenseReports() {
        val bank = AccountEntity(
            id = 2L,
            name = "Bank",
            type = AccountType.BANK,
            openingBalanceMinor = 500_000L, // ฿5,000
            colorHex = "#0284C7",
            iconName = "bank",
            isPot = false,
        )
        val travelPot = AccountEntity(
            id = 10L,
            name = "Japan Pot",
            type = AccountType.BANK,
            openingBalanceMinor = 100_000L, // ฿1,000
            colorHex = "#0F766E",
            iconName = "pot",
            isPot = true,
        )
        val transfer = TransactionEntity(
            id = 1L,
            type = TransactionType.TRANSFER,
            amountMinor = 200_000L, // ฿2,000 Bank -> Japan Pot
            accountId = bank.id,
            toAccountId = travelPot.id,
        )
        val feeNote = TransactionRepository.buildTransferFeeNote(bank.name, travelPot.name, "PromptPay")
        assertEquals("Transfer fee: Bank -> Japan Pot · PromptPay", feeNote)
        assertTrue(feeNote.startsWith(TransactionRepository.TRANSFER_FEE_PREFIX))

        // Transfer alone updates both balances cleanly.
        assertEquals(300_000L, AccountRepository.computeAccountBalance(bank, listOf(transfer)))
        assertEquals(300_000L, AccountRepository.computeAccountBalance(travelPot, listOf(transfer)))

        // Reports and MonthProjection must strictly ignore TRANSFER principal.
        val categories = SeedDefaults.defaultParentCategories().associateBy { it.id }
        val report = ReportCalculator.buildReport(
            currentTransactions = listOf(TransactionWithDetails(transfer)),
            previousTransactions = null,
            categoriesById = categories,
        )
        assertEquals(0L, report.cashFlow.totalIncomeMinor)
        assertEquals(0L, report.cashFlow.grossExpenseMinor)
        assertEquals(0L, report.cashFlow.netExpenseMinor)
        assertTrue(report.expenseBreakdown.isEmpty())
        assertNull(MonthProjectionCalculator.calculate(report.cashFlow.netExpenseMinor, 100_000L, LocalDate.of(2026, 12, 15)))

        // Adding a companion fee expense deducts from source account and counts as expense only for the fee.
        val feeTx = TransactionEntity(
            id = 2L,
            type = TransactionType.EXPENSE,
            amountMinor = 1_500L,
            accountId = bank.id,
            categoryId = SeedDefaults.BILLS_CATEGORY_ID,
            note = feeNote,
        )
        assertEquals(298_500L, AccountRepository.computeAccountBalance(bank, listOf(transfer, feeTx)))
        assertEquals(300_000L, AccountRepository.computeAccountBalance(travelPot, listOf(transfer, feeTx)))
        val withFeeFlow = ReportCalculator.computeCashFlow(listOf(TransactionWithDetails(transfer), TransactionWithDetails(feeTx)))
        assertEquals(0L, withFeeFlow.totalIncomeMinor)
        assertEquals(1_500L, withFeeFlow.netExpenseMinor)
    }
}
