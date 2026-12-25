package com.expensetracker.app

import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.GoalContributionEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.TotalMoneyCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

class TotalMoneyCalculatorTest {

    private fun account(
        id: Long,
        name: String,
        type: AccountType,
        openingMinor: Long,
        isArchived: Boolean = false,
        isPot: Boolean = false,
    ) = AccountEntity(
        id = id,
        name = name,
        type = type,
        openingBalanceMinor = openingMinor,
        currencyCode = "THB",
        colorHex = "#0F766E",
        iconName = "wallet",
        sortOrder = id.toInt(),
        isArchived = isArchived,
        isPot = isPot,
    )

    private fun tx(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        accountId: Long,
        toAccountId: Long? = null,
    ) = TransactionEntity(
        id = id,
        type = type,
        amountMinor = amountMinor,
        accountId = accountId,
        toAccountId = toAccountId,
        timestampMillis = 1_700_000_000_000L + id,
        hasTime = true,
    )

    @Test
    fun sumsOpeningBalancesIncomeRefundsMinusExpensesAcrossAccounts() {
        val cash = account(1L, "Cash", AccountType.CASH, openingMinor = 100_000L) // ฿1,000
        val bank = account(2L, "Bank", AccountType.BANK, openingMinor = 500_000L) // ฿5,000
        val card = account(3L, "Credit Card", AccountType.CREDIT_CARD, openingMinor = 0L)

        val transactions = listOf(
            tx(1L, TransactionType.INCOME, 300_000L, accountId = 2L),   // +฿3,000 to Bank -> ฿8,000
            tx(2L, TransactionType.EXPENSE, 45_000L, accountId = 1L),   // -฿450 from Cash -> ฿550
            tx(3L, TransactionType.REFUND, 15_000L, accountId = 1L),    // +฿150 refund to Cash -> ฿700
            tx(4L, TransactionType.EXPENSE, 120_000L, accountId = 2L),  // -฿1,200 from Bank -> ฿6,800
        )

        val summary = TotalMoneyCalculator.computeFromAccountsAndTransactions(
            accounts = listOf(cash, bank, card),
            transactions = transactions,
        )

        assertEquals(70_000L, summary.cashMinor)
        assertEquals(680_000L, summary.bankMinor)
        assertEquals(0L, summary.creditCardMinor)
        assertEquals(750_000L, summary.totalMoneyMinor)
        assertEquals(listOf("Cash", "Bank"), summary.breakdownItems.map { it.label })
    }

    @Test
    fun interAccountTransfersStayNetNeutralOnTotalMoney() {
        val cash = account(1L, "Cash", AccountType.CASH, openingMinor = 100_000L)
        val bank = account(2L, "Bank", AccountType.BANK, openingMinor = 400_000L)
        val pot = account(3L, "Emergency Pot", AccountType.BANK, openingMinor = 50_000L, isPot = true)

        val before = TotalMoneyCalculator.computeFromAccountsAndTransactions(
            accounts = listOf(cash, bank, pot),
            transactions = emptyList(),
        )
        assertEquals(550_000L, before.totalMoneyMinor)

        val transfers = listOf(
            tx(1L, TransactionType.TRANSFER, 150_000L, accountId = 2L, toAccountId = 3L), // Bank -> Pot
            tx(2L, TransactionType.TRANSFER, 25_000L, accountId = 1L, toAccountId = 2L),  // Cash -> Bank
        )

        val after = TotalMoneyCalculator.computeFromAccountsAndTransactions(
            accounts = listOf(cash, bank, pot),
            transactions = transfers,
        )

        assertEquals(before.totalMoneyMinor, after.totalMoneyMinor)
        assertEquals(75_000L, after.cashMinor)
        assertEquals(275_000L, after.bankMinor)
        assertEquals(200_000L, after.potsMinor)
        assertEquals(listOf("Cash", "Bank", "Pots"), after.breakdownItems.map { it.label })
    }

    @Test
    fun archivedAccountsAreExcludedFromTotalMoney() {
        val activeBank = account(1L, "Bank", AccountType.BANK, openingMinor = 300_000L)
        val archivedOldBank = account(2L, "Closed Bank", AccountType.BANK, openingMinor = 900_000L, isArchived = true)

        val summary = TotalMoneyCalculator.computeFromAccountsAndTransactions(
            accounts = listOf(activeBank, archivedOldBank),
            transactions = listOf(
                tx(1L, TransactionType.INCOME, 50_000L, accountId = 1L),
                tx(2L, TransactionType.INCOME, 100_000L, accountId = 2L),
            ),
        )

        assertEquals(1, summary.activeAccountCount)
        assertEquals(350_000L, summary.bankMinor)
        assertEquals(350_000L, summary.totalMoneyMinor)
    }

    @Test
    fun savingsGoalsLinkedToAccountsAreNotDoubleCounted() {
        val bank = account(1L, "Bank", AccountType.BANK, openingMinor = 500_000L)
        val travelPot = account(2L, "Japan Pot", AccountType.BANK, openingMinor = 200_000L, isPot = true)

        // Goals pointing at existing accounts/pots represent earmarked portions, NOT extra money
        val linkedGoal = SavingsGoalEntity(
            id = 10L,
            name = "Japan Trip",
            targetMinor = 300_000L,
            savedMinor = 200_000L,
            linkedAccountId = travelPot.id,
            colorHex = "#0F766E",
            iconName = "savings",
        )
        val contribution = GoalContributionEntity(
            id = 1L,
            goalId = linkedGoal.id,
            amountMinor = 200_000L,
            timestampMillis = 1_700_000_000_000L,
        )
        assertEquals(200_000L, linkedGoal.savedMinor)
        assertEquals(200_000L, contribution.amountMinor)

        val summary = TotalMoneyCalculator.computeFromAccountsAndTransactions(
            accounts = listOf(bank, travelPot),
            transactions = emptyList(),
        )

        // Exactly 500k + 200k = 700k (NOT 900k)
        assertEquals(700_000L, summary.totalMoneyMinor)
        assertEquals(500_000L, summary.bankMinor)
        assertEquals(200_000L, summary.potsMinor)
    }

    @Test
    fun negativeCreditCardBalanceReducesTotalMoneyAndAppearsInBreakdown() {
        val cash = account(1L, "Cash", AccountType.CASH, openingMinor = 100_000L)
        val bank = account(2L, "Bank", AccountType.BANK, openingMinor = 400_000L)
        val card = account(3L, "Credit Card", AccountType.CREDIT_CARD, openingMinor = 0L)

        val summary = TotalMoneyCalculator.computeFromAccountsAndTransactions(
            accounts = listOf(cash, bank, card),
            transactions = listOf(
                tx(1L, TransactionType.EXPENSE, 125_000L, accountId = 3L), // -฿1,250 on Credit Card
            ),
        )

        assertEquals(-125_000L, summary.creditCardMinor)
        assertEquals(375_000L, summary.totalMoneyMinor)
        val cardItem = summary.breakdownItems.firstOrNull { it.isCreditCard }
        assertTrue(cardItem != null && cardItem.label == "Credit Card" && cardItem.amountMinor == -125_000L)
    }

    @Test
    fun periodNetLabelsDistinguishFromAllTimeTotalMoney() {
        val zone = ZoneId.of("Asia/Bangkok")
        val clock = Clock.fixed(LocalDate.of(2026, 12, 25).atStartOfDay(zone).toInstant(), zone)

        val todayWin = PeriodWindowCalculator.compute(PeriodType.DAY, 0, clock = clock, zoneId = zone)
        val yesterdayWin = PeriodWindowCalculator.compute(PeriodType.DAY, -1, clock = clock, zoneId = zone)
        val thisWeekWin = PeriodWindowCalculator.compute(PeriodType.WEEK, 0, clock = clock, zoneId = zone)
        val thisMonthWin = PeriodWindowCalculator.compute(PeriodType.MONTH, 0, clock = clock, zoneId = zone)
        val prevMonthWin = PeriodWindowCalculator.compute(PeriodType.MONTH, -1, clock = clock, zoneId = zone)

        assertEquals("Today Net", TotalMoneyCalculator.periodNetLabel(todayWin))
        assertEquals("Yesterday Net", TotalMoneyCalculator.periodNetLabel(yesterdayWin))
        assertEquals("This Week Net", TotalMoneyCalculator.periodNetLabel(thisWeekWin))
        assertEquals("This Month Net", TotalMoneyCalculator.periodNetLabel(thisMonthWin))
        assertEquals("Month Net", TotalMoneyCalculator.periodNetLabel(prevMonthWin))
        assertFalse(TotalMoneyCalculator.periodNetLabel(thisMonthWin).equals("Balance", ignoreCase = true))
    }
}
