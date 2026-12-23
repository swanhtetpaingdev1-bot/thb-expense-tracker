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

@Serializable
enum class BudgetPeriodType(val label: String) {
    WEEKLY("Weekly"),
    BIWEEKLY("Biweekly"),
    SEMI_MONTHLY("Semi-Monthly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
}

@Serializable
enum class RecurringFrequency(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
}

@Serializable
enum class LoanKind(val label: String) {
    LEND("Lend (Owed to me)"),
    BORROW("Borrow (I owe)"),
    NAMED_LOAN("Named Loan"),
}

@Serializable
enum class MoneyBucket(val label: String) {
    NEEDS("Needs"),
    WANTS("Wants"),
    SAVINGS("Savings"),
}
