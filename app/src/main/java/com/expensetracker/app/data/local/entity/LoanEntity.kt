package com.expensetracker.app.data.local.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "loans",
    indices = [
        Index(value = ["kind"]),
        Index(value = ["isClosed"]),
    ],
)
data class LoanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val kind: LoanKind,
    val counterpartyName: String,
    val principalMinor: Long,
    val interestRateAnnualPct: Double? = null,
    val monthlyPaymentMinor: Long? = null,
    val dueDayOfMonth: Int? = null,
    val dueEpochDay: Long? = null,
    val startEpochDay: Long,
    val isClosed: Boolean = false,
    val note: String? = null,
    val reminderEnabled: Boolean = false,
)

@Serializable
@Entity(
    tableName = "loan_payments",
    foreignKeys = [
        ForeignKey(
            entity = LoanEntity::class,
            parentColumns = ["id"],
            childColumns = ["loanId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["loanId"]),
        Index(value = ["timestampMillis"]),
        Index(value = ["transactionId"]),
    ],
)
data class LoanPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val loanId: Long,
    val amountMinor: Long,
    val principalPortionMinor: Long,
    val interestPortionMinor: Long,
    val transactionId: Long? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val note: String? = null,
)

data class LoanWithPayments(
    @Embedded val loan: LoanEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "loanId",
    )
    val payments: List<LoanPaymentEntity> = emptyList(),
)
