package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "budgets",
    indices = [
        Index(value = ["categoryId"]),
        Index(value = ["subCategoryId"]),
        Index(value = ["isArchived"]),
    ],
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val categoryId: Long? = null,
    val subCategoryId: Long? = null,
    val periodType: BudgetPeriodType = BudgetPeriodType.MONTHLY,
    val limitMinor: Long,
    val monthlyOverridesJson: String? = null,
    val rolloverEnabled: Boolean = false,
    val startDayOfMonth: Int = 1,
    val isArchived: Boolean = false,
    val alert80LastPeriodKey: String? = null,
    val alert100LastPeriodKey: String? = null,
)
