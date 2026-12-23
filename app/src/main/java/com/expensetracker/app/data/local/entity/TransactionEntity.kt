package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["timestampMillis"]),
        Index(value = ["accountId"]),
        Index(value = ["toAccountId"]),
        Index(value = ["categoryId"]),
        Index(value = ["subCategoryId"]),
        Index(value = ["refundForCategoryId"]),
        Index(value = ["type"]),
        Index(value = ["tripId"]),
        Index(value = ["recurringRuleId"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: TransactionType,
    val amountMinor: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val subCategoryId: Long? = null,
    val refundForCategoryId: Long? = null,
    val payeeName: String? = null,
    val note: String? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val hasTime: Boolean = true,
    val currencyCode: String = "THB",
    val originalCurrencyCode: String? = null,
    val originalAmountMinor: Long? = null,
    val exchangeRate: Double? = null,
    val tripId: Long? = null,
    val receiptImagePath: String? = null,
    val recurringRuleId: Long? = null,
    val isSplit: Boolean = false,
)
