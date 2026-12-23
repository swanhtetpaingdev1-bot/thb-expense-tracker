package com.expensetracker.app.data.local.entity

import kotlinx.serialization.Serializable

@Serializable
enum class AccountType(val label: String) {
    CASH("Cash"),
    BANK("Bank"),
    CREDIT_CARD("Credit Card"),
    E_WALLET("E-Wallet"),
}

@Serializable
enum class CategoryType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income"),
}

@Serializable
enum class TransactionType(val label: String) {
    EXPENSE("Expense"),
    INCOME("Income"),
    TRANSFER("Transfer"),
    REFUND("Refund"),
}
