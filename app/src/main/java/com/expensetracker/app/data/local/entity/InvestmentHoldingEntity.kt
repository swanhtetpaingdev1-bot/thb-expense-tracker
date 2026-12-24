package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "investment_holdings",
    indices = [
        Index(value = ["kind"]),
    ],
)
data class InvestmentHoldingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val kind: InvestmentKind = InvestmentKind.INDEX_FUND,
    val quantity: Double = 1.0,
    val currentValueMinor: Long,
    val costBasisMinor: Long = 0L,
    val currencyCode: String = "THB",
    val updatedAtMillis: Long = System.currentTimeMillis(),
)
