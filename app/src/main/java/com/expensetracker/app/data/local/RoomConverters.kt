package com.expensetracker.app.data.local

import androidx.room.TypeConverter
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.TransactionType

class RoomConverters {
    @TypeConverter
    fun fromAccountType(type: AccountType): String = type.name

    @TypeConverter
    fun toAccountType(value: String): AccountType =
        AccountType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: AccountType.CASH

    @TypeConverter
    fun fromCategoryType(type: CategoryType): String = type.name

    @TypeConverter
    fun toCategoryType(value: String): CategoryType =
        CategoryType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CategoryType.EXPENSE

    @TypeConverter
    fun fromTransactionType(type: TransactionType): String = type.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType =
        TransactionType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TransactionType.EXPENSE

    @TypeConverter
    fun fromBudgetPeriodType(type: BudgetPeriodType): String = type.name

    @TypeConverter
    fun toBudgetPeriodType(value: String): BudgetPeriodType =
        BudgetPeriodType.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: BudgetPeriodType.MONTHLY

    @TypeConverter
    fun fromRecurringFrequency(freq: RecurringFrequency): String = freq.name

    @TypeConverter
    fun toRecurringFrequency(value: String): RecurringFrequency =
        RecurringFrequency.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: RecurringFrequency.MONTHLY

    @TypeConverter
    fun fromLoanKind(kind: LoanKind): String = kind.name

    @TypeConverter
    fun toLoanKind(value: String): LoanKind =
        LoanKind.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LoanKind.LEND
}
