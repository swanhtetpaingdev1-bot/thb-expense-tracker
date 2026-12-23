package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.AccountDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class AccountWithBalance(
    val account: AccountEntity,
    val currentBalanceMinor: Long,
)

class AccountRepository(
    private val accountDao: AccountDao,
    private val transactionDao: TransactionDao,
) {
    fun observeAccounts(): Flow<List<AccountEntity>> = accountDao.observeAllAccounts()

    fun observeActiveAccounts(): Flow<List<AccountEntity>> = accountDao.observeActiveAccounts()

    fun observeAccountsWithBalances(): Flow<List<AccountWithBalance>> = combine(
        accountDao.observeAllAccounts(),
        transactionDao.observeAllTransactionsWithDetails(),
    ) { accounts, details ->
        val txList = details.map { it.transaction }
        accounts.map { account ->
            AccountWithBalance(
                account = account,
                currentBalanceMinor = computeAccountBalance(account, txList),
            )
        }
    }

    suspend fun ensureSeeded() {
        if (accountDao.count() == 0) {
            accountDao.insertAllIgnore(SeedDefaults.defaultAccounts())
        }
    }

    suspend fun getAllAccountsSync(): List<AccountEntity> {
        ensureSeeded()
        return accountDao.getAllAccountsSync()
    }

    suspend fun createAccount(
        name: String,
        type: AccountType,
        openingBalanceMinor: Long,
        currencyCode: String = "THB",
        iconName: String = defaultIconFor(type),
        colorHex: String = "#0F766E",
        isPot: Boolean = false,
    ): Result<AccountEntity> = runCatching {
        ensureSeeded()
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Account name cannot be empty" }
        val existing = accountDao.getAllAccountsSync()
        require(existing.none { it.name.equals(trimmed, ignoreCase = true) }) {
            "Account \"$trimmed\" already exists"
        }
        val sort = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        val account = AccountEntity(
            name = trimmed,
            type = type,
            openingBalanceMinor = openingBalanceMinor,
            currencyCode = currencyCode.trim().uppercase().ifBlank { "THB" },
            colorHex = CategoryVisuals.normalizeColorHex(colorHex),
            iconName = if (isPot && iconName == defaultIconFor(type)) "pot" else iconName,
            sortOrder = sort,
            isArchived = false,
            isPot = isPot,
        )
        val id = accountDao.insert(account)
        account.copy(id = id)
    }

    suspend fun updateAccount(account: AccountEntity): Result<AccountEntity> = runCatching {
        ensureSeeded()
        val trimmed = account.name.trim()
        require(trimmed.isNotEmpty()) { "Account name cannot be empty" }
        val existing = accountDao.getAllAccountsSync()
        require(existing.none { it.id != account.id && it.name.equals(trimmed, ignoreCase = true) }) {
            "Account \"$trimmed\" already exists"
        }
        val updated = account.copy(
            name = trimmed,
            currencyCode = account.currencyCode.trim().uppercase().ifBlank { "THB" },
            colorHex = CategoryVisuals.normalizeColorHex(account.colorHex),
        )
        accountDao.update(updated)
        updated
    }

    suspend fun setArchived(accountId: Long, archived: Boolean): Result<Unit> = runCatching {
        val all = accountDao.getAllAccountsSync()
        val target = all.firstOrNull { it.id == accountId } ?: error("Account not found")
        if (archived && all.count { !it.isArchived } <= 1) {
            throw IllegalStateException("At least 1 active account is required")
        }
        accountDao.update(target.copy(isArchived = archived))
    }

    companion object {
        fun computeAccountBalance(
            account: AccountEntity,
            transactions: List<TransactionEntity>,
        ): Long {
            var balance = account.openingBalanceMinor
            for (tx in transactions) {
                when (tx.type) {
                    TransactionType.EXPENSE -> {
                        if (tx.accountId == account.id) balance -= tx.amountMinor
                    }
                    TransactionType.INCOME,
                    TransactionType.REFUND,
                    -> {
                        if (tx.accountId == account.id) balance += tx.amountMinor
                    }
                    TransactionType.TRANSFER -> {
                        if (tx.accountId == account.id) balance -= tx.amountMinor
                        if (tx.toAccountId == account.id) balance += tx.amountMinor
                    }
                }
            }
            return balance
        }

        fun defaultIconFor(type: AccountType): String = when (type) {
            AccountType.CASH -> "wallet"
            AccountType.BANK -> "bank"
            AccountType.CREDIT_CARD -> "credit_card"
            AccountType.E_WALLET -> "ewallet"
        }
    }
}
