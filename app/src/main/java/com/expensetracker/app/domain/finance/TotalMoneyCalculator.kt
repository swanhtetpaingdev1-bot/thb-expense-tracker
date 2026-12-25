package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.repository.AccountRepository
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.domain.fx.FxConverter

data class TotalMoneyBreakdownItem(
    val label: String,
    val amountMinor: Long,
    val isCreditCard: Boolean = false,
)

data class TotalMoneySummary(
    val totalMoneyMinor: Long = 0L,
    val cashMinor: Long = 0L,
    val bankMinor: Long = 0L,
    val eWalletMinor: Long = 0L,
    val potsMinor: Long = 0L,
    val creditCardMinor: Long = 0L,
    val activeAccountCount: Int = 0,
    val breakdownItems: List<TotalMoneyBreakdownItem> = emptyList(),
)

/**
 * Pure-Kotlin calculator for all-time liquid Total Money across non-archived accounts.
 *
 * - Uses [AccountRepository.computeAccountBalance] (`openingBalanceMinor + income + refunds - expenses + transfersIn - transfersOut`).
 * - Excludes archived accounts.
 * - Never double-counts `SavingsGoalEntity.savedMinor` or `GoalContributionEntity`.
 * - Groups Pot accounts (`isPot == true`) under `Pots` instead of their base [AccountType].
 * - Includes Credit Card balances in `totalMoneyMinor` (negative card debt lowers Total Money)
 *   and displays `Credit Card` in `breakdownItems` only when non-zero.
 */
object TotalMoneyCalculator {
    fun computeFromAccountsAndTransactions(
        accounts: List<AccountEntity>,
        transactions: List<TransactionEntity>,
        primaryCurrencyCode: String = "THB",
        ratesByPairKey: Map<String, FxRateCacheEntity> = emptyMap(),
    ): TotalMoneySummary {
        val accountsWithBalances = accounts.map { account ->
            AccountWithBalance(
                account = account,
                currentBalanceMinor = AccountRepository.computeAccountBalance(account, transactions),
            )
        }
        return compute(
            accountsWithBalances = accountsWithBalances,
            primaryCurrencyCode = primaryCurrencyCode,
            ratesByPairKey = ratesByPairKey,
        )
    }

    fun compute(
        accountsWithBalances: List<AccountWithBalance>,
        primaryCurrencyCode: String = "THB",
        ratesByPairKey: Map<String, FxRateCacheEntity> = emptyMap(),
    ): TotalMoneySummary {
        val primaryCode = primaryCurrencyCode.trim().uppercase().ifBlank { "THB" }
        val activeAccounts = accountsWithBalances.filter { !it.account.isArchived }

        var total = 0L
        var cash = 0L
        var bank = 0L
        var eWallet = 0L
        var pots = 0L
        var creditCard = 0L

        var hasCash = false
        var hasBank = false
        var hasEWallet = false
        var hasPots = false

        for (entry in activeAccounts) {
            val acc = entry.account
            val cur = acc.currencyCode.trim().uppercase().ifBlank { primaryCode }
            val balanceInPrimary = if (cur == primaryCode) {
                entry.currentBalanceMinor
            } else {
                val cachedRate = ratesByPairKey[FxConverter.pairKey(primaryCode, cur)]?.rate
                if (cachedRate != null && cachedRate > 0.0) {
                    FxConverter.convertForeignToPrimaryMinor(entry.currentBalanceMinor, cachedRate)
                } else {
                    entry.currentBalanceMinor
                }
            }

            total += balanceInPrimary

            if (acc.isPot) {
                hasPots = true
                pots += balanceInPrimary
            } else {
                when (acc.type) {
                    AccountType.CASH -> {
                        hasCash = true
                        cash += balanceInPrimary
                    }
                    AccountType.BANK -> {
                        hasBank = true
                        bank += balanceInPrimary
                    }
                    AccountType.E_WALLET -> {
                        hasEWallet = true
                        eWallet += balanceInPrimary
                    }
                    AccountType.CREDIT_CARD -> {
                        creditCard += balanceInPrimary
                    }
                }
            }
        }

        val breakdown = mutableListOf<TotalMoneyBreakdownItem>()
        if (hasCash) breakdown.add(TotalMoneyBreakdownItem(label = "Cash", amountMinor = cash))
        if (hasBank) breakdown.add(TotalMoneyBreakdownItem(label = "Bank", amountMinor = bank))
        if (hasEWallet) breakdown.add(TotalMoneyBreakdownItem(label = "E-Wallet", amountMinor = eWallet))
        if (hasPots) breakdown.add(TotalMoneyBreakdownItem(label = "Pots", amountMinor = pots))
        if (creditCard != 0L) {
            breakdown.add(
                TotalMoneyBreakdownItem(
                    label = "Credit Card",
                    amountMinor = creditCard,
                    isCreditCard = true,
                ),
            )
        }

        return TotalMoneySummary(
            totalMoneyMinor = total,
            cashMinor = cash,
            bankMinor = bank,
            eWalletMinor = eWallet,
            potsMinor = pots,
            creditCardMinor = creditCard,
            activeAccountCount = activeAccounts.size,
            breakdownItems = breakdown,
        )
    }

    /**
     * Explicit period net label that stays unmistakably distinct from all-time Total Money.
     */
    fun periodNetLabel(window: PeriodWindow): String = when (window.type) {
        PeriodType.DAY -> when (window.offset) {
            0 -> "Today Net"
            -1 -> "Yesterday Net"
            else -> "Day Net"
        }
        PeriodType.WEEK -> if (window.offset == 0) "This Week Net" else "Week Net"
        PeriodType.MONTH -> if (window.offset == 0) "This Month Net" else "Month Net"
        PeriodType.YEAR -> if (window.offset == 0) "This Year Net" else "Year Net"
        PeriodType.ALL_TIME -> "All-Time Net"
        PeriodType.CUSTOM -> "Period Net"
    }
}
