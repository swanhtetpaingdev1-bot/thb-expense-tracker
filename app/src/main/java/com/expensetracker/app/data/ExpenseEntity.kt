package com.expensetracker.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "expenses",
    indices = [
        Index(value = ["timestampMillis"]),
        Index(value = ["categoryId"]),
    ],
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val amountSatang: Long,
    val categoryId: Long,
    val note: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class CategorySpendTuple(
    val categoryId: Long,
    val totalSatang: Long,
)

data class SpendSummary(
    val todaySatang: Long,
    val monthSatang: Long,
)
