package com.expensetracker.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.expensetracker.app.R

data class CategoryIconOption(
    val key: String,
    val label: String,
    @DrawableRes val iconRes: Int,
)

object CategoryVisuals {
    val iconOptions: List<CategoryIconOption> = listOf(
        CategoryIconOption("food", "Food", R.drawable.ic_food),
        CategoryIconOption("transport", "Transport", R.drawable.ic_transport),
        CategoryIconOption("shopping", "Shopping", R.drawable.ic_shopping),
        CategoryIconOption("other", "Other", R.drawable.ic_other),
        CategoryIconOption("coffee", "Coffee", R.drawable.ic_cat_coffee),
        CategoryIconOption("groceries", "Groceries", R.drawable.ic_cat_groceries),
        CategoryIconOption("bills", "Bills", R.drawable.ic_cat_bills),
        CategoryIconOption("health", "Health", R.drawable.ic_cat_health),
        CategoryIconOption("entertainment", "Fun", R.drawable.ic_cat_entertainment),
        CategoryIconOption("home", "Home", R.drawable.ic_cat_home),
        CategoryIconOption("gift", "Gift", R.drawable.ic_cat_gift),
        CategoryIconOption("education", "Study", R.drawable.ic_cat_education),
        CategoryIconOption("fitness", "Fitness", R.drawable.ic_cat_fitness),
        CategoryIconOption("travel", "Travel", R.drawable.ic_cat_travel),
        CategoryIconOption("pets", "Pets", R.drawable.ic_cat_pets),
        CategoryIconOption("work", "Work", R.drawable.ic_cat_work),
        CategoryIconOption("salary", "Salary", R.drawable.ic_salary),
        CategoryIconOption("freelance", "Freelance", R.drawable.ic_freelance),
        CategoryIconOption("investment", "Invest", R.drawable.ic_investment),
        CategoryIconOption("ewallet", "Mobile", R.drawable.ic_ewallet),
    )

    val accountIcons: List<CategoryIconOption> = listOf(
        CategoryIconOption("wallet", "Cash", R.drawable.ic_wallet),
        CategoryIconOption("bank", "Bank", R.drawable.ic_bank),
        CategoryIconOption("credit_card", "Card", R.drawable.ic_credit_card),
        CategoryIconOption("ewallet", "E-Wallet", R.drawable.ic_ewallet),
        CategoryIconOption("pot", "Pot", R.drawable.ic_pot),
        CategoryIconOption("goal", "Goal", R.drawable.ic_goal),
    )

    val presetColors: List<String> = listOf(
        "#EA580C",
        "#0284C7",
        "#7C3AED",
        "#0F766E",
        "#D97706",
        "#16A34A",
        "#DC2626",
        "#DB2777",
        "#2563EB",
        "#4F46E5",
        "#0891B2",
        "#65A30D",
    )

    private val iconsByKey: Map<String, Int> = (iconOptions + accountIcons)
        .associate { it.key to it.iconRes }

    @DrawableRes
    fun iconResFor(iconKey: String): Int = iconsByKey[iconKey.lowercase()] ?: R.drawable.ic_other

    fun normalizeColorHex(colorHex: String): String {
        val cleaned = colorHex.trim().removePrefix("#").uppercase()
        return if (cleaned.length == 6 && cleaned.all { it in '0'..'9' || it in 'A'..'F' }) {
            "#$cleaned"
        } else {
            presetColors[3]
        }
    }

    fun parseColorHex(
        colorHex: String,
        fallbackArgb: Long = 0xFF0F766EL,
    ): Color {
        val cleaned = colorHex.trim().removePrefix("#")
        val argb = when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.or(0xFF000000L)
            8 -> cleaned.toLongOrNull(16)
            else -> null
        } ?: fallbackArgb
        return Color(argb)
    }
}
