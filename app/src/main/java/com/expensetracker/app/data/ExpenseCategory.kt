package com.expensetracker.app.data

import androidx.annotation.DrawableRes
import com.expensetracker.app.R

enum class ExpenseCategory(
    val displayName: String,
    val widgetLabel: String,
    @DrawableRes val iconRes: Int,
) {
    FOOD("Food", "Food", R.drawable.ic_food),
    TRANSPORT("Transport", "Transport", R.drawable.ic_transport),
    SHOPPING("Shopping", "Shopping", R.drawable.ic_shopping),
    OTHER("Other", "+ Other", R.drawable.ic_other),
    ;

    companion object {
        fun fromNameOrDefault(name: String?): ExpenseCategory =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OTHER
    }
}
