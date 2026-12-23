package com.expensetracker.app.data.local

import androidx.room.TypeConverter
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.CategoryType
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
}
