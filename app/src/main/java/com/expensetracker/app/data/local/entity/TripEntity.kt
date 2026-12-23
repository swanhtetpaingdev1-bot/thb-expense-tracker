package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "trips",
    indices = [
        Index(value = ["isActive"]),
        Index(value = ["startEpochDay"]),
    ],
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val currencyCode: String,
    val startEpochDay: Long,
    val endEpochDay: Long,
    val budgetMinor: Long? = null,
    val isActive: Boolean = true,
    val note: String? = null,
)
