package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "recurring_rules",
    indices = [
        Index(value = ["nextDueEpochDay"]),
        Index(value = ["isPaused"]),
        Index(value = ["isSubscription"]),
        Index(value = ["accountId"]),
    ],
)
data class RecurringRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: TransactionType,
    val amountMinor: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val subCategoryId: Long? = null,
    val payeeName: String? = null,
    val note: String? = null,
    val frequency: RecurringFrequency = RecurringFrequency.MONTHLY,
    val intervalCount: Int = 1,
    val nextDueEpochDay: Long,
    val endEpochDay: Long? = null,
    val isSubscription: Boolean = false,
    val reminderDaysBefore: Int = 0,
    val isPaused: Boolean = false,
    val autoLog: Boolean = true,
    val currencyCode: String = "THB",
    val lastGeneratedEpochDay: Long? = null,
)
