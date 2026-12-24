package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "auto_log_rules",
    indices = [
        Index(value = ["isEnabled"]),
        Index(value = ["packageName"]),
    ],
)
data class AutoLogRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String? = null,
    val merchantPattern: String,
    val action: AutoLogAction = AutoLogAction.QUEUE_DRAFT,
    val defaultCategoryId: Long? = null,
    val defaultSubCategoryId: Long? = null,
    val defaultAccountId: Long? = null,
    val isEnabled: Boolean = true,
)
