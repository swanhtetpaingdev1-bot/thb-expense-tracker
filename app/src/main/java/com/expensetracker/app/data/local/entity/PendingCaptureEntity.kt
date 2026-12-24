package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "pending_captures",
    indices = [
        Index(value = ["status"]),
        Index(value = ["fingerprintHash"]),
        Index(value = ["timestampMillis"]),
    ],
)
data class PendingCaptureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val source: CaptureSource,
    val sourcePackage: String? = null,
    val rawText: String,
    val detectedType: TransactionType = TransactionType.EXPENSE,
    val amountMinor: Long,
    val currencyCode: String = "THB",
    val merchantName: String? = null,
    val suggestedCategoryId: Long? = null,
    val suggestedAccountId: Long? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val receiptImagePath: String? = null,
    val duplicateOfTransactionId: Long? = null,
    val fingerprintHash: String,
    val status: CaptureStatus = CaptureStatus.PENDING,
)
