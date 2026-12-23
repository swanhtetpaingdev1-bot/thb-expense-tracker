package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "daily_check_ins")
data class DailyCheckInEntity(
    @PrimaryKey val dateEpochDay: Long,
    val nothingSpent: Boolean = false,
    val loggedCount: Int = 0,
)
