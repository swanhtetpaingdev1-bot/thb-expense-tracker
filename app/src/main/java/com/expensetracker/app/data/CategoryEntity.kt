package com.expensetracker.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val iconKey: String,
    val colorHex: String,
    val sortOrder: Int,
    val isPinnedToWidget: Boolean,
) {
    val widgetButtonLabel: String
        get() = if (name.equals("Other", ignoreCase = true)) "+ Other" else name
}

object CategoryDefaults {
    const val FOOD_ID = 1L
    const val TRANSPORT_ID = 2L
    const val SHOPPING_ID = 3L
    const val OTHER_ID = 4L
    const val MAX_WIDGET_CATEGORIES = 4

    fun defaultCategories(): List<CategoryEntity> = listOf(
        CategoryEntity(
            id = FOOD_ID,
            name = "Food",
            iconKey = "food",
            colorHex = "#EA580C",
            sortOrder = 0,
            isPinnedToWidget = true,
        ),
        CategoryEntity(
            id = TRANSPORT_ID,
            name = "Transport",
            iconKey = "transport",
            colorHex = "#0284C7",
            sortOrder = 1,
            isPinnedToWidget = true,
        ),
        CategoryEntity(
            id = SHOPPING_ID,
            name = "Shopping",
            iconKey = "shopping",
            colorHex = "#7C3AED",
            sortOrder = 2,
            isPinnedToWidget = true,
        ),
        CategoryEntity(
            id = OTHER_ID,
            name = "Other",
            iconKey = "other",
            colorHex = "#0F766E",
            sortOrder = 3,
            isPinnedToWidget = true,
        ),
    )

    fun isProtectedOther(category: CategoryEntity): Boolean =
        category.id == OTHER_ID || category.name.equals("Other", ignoreCase = true)
}
