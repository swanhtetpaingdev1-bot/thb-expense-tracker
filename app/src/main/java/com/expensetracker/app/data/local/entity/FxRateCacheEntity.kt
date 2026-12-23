package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "fx_rate_cache",
    indices = [
        Index(value = ["baseCurrency", "quoteCurrency"]),
    ],
)
data class FxRateCacheEntity(
    @PrimaryKey val pairKey: String,
    val baseCurrency: String,
    val quoteCurrency: String,
    val rate: Double,
    val asOfDate: String,
    val updatedAtMillis: Long,
    val isManualOverride: Boolean = false,
)
