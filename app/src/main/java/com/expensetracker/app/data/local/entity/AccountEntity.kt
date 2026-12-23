package com.expensetracker.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val type: AccountType,
    val openingBalanceMinor: Long = 0L,
    val currencyCode: String = "THB",
    val colorHex: String,
    val iconName: String,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isPot: Boolean = false,
)
