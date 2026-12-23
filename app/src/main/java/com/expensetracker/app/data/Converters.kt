package com.expensetracker.app.data

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromCategory(category: ExpenseCategory): String = category.name

    @TypeConverter
    fun toCategory(value: String): ExpenseCategory = ExpenseCategory.fromNameOrDefault(value)
}
