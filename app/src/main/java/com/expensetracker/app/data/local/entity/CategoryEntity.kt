package com.expensetracker.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentCategoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["parentCategoryId"]),
        Index(value = ["type"]),
    ],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val type: CategoryType,
    val parentCategoryId: Long? = null,
    val iconName: String,
    val colorHex: String,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
    val isPinnedToWidget: Boolean = false,
) {
    val widgetButtonLabel: String
        get() = if (name.equals("Other", ignoreCase = true)) {
            "+ Other"
        } else {
            name.substringBefore(" &").substringBefore(" /")
        }
}
