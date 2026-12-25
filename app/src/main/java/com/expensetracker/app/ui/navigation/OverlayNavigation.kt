package com.expensetracker.app.ui.navigation

enum class OverlayRoute {
    ADD_EDIT,
    CAPTURE,
    AUTO_LOG_SETTINGS,
    CATCH_UP_WEEK,
    POWER_SCORE,
    MANAGE_CATEGORIES,
    MANAGE_ACCOUNTS,
    MANAGE_PAYEES,
    FX_RATES,
    BUDGETS,
    RECURRING,
    SAVINGS_GOALS,
    LOANS,
    TRIPS,
    GROUPS,
    FI_NET_WORTH,
    SECURITY_SETTINGS,
}

/**
 * Pure-Kotlin immutable back-stack helper for full-screen overlay destinations.
 * Uses index-based removal (`removeAt(lastIndex)`) for full compatibility across Android API levels.
 */
object OverlayBackStack {
    fun current(stack: List<OverlayRoute>): OverlayRoute? = stack.lastOrNull()

    fun push(stack: List<OverlayRoute>, route: OverlayRoute): List<OverlayRoute> {
        if (stack.lastOrNull() == route) return stack
        return stack + route
    }

    fun replaceRoot(route: OverlayRoute): List<OverlayRoute> = listOf(route)

    fun pop(stack: List<OverlayRoute>): List<OverlayRoute> {
        if (stack.isEmpty()) return emptyList()
        val copy = stack.toMutableList()
        copy.removeAt(copy.lastIndex)
        return copy
    }

    fun clear(): List<OverlayRoute> = emptyList()

    fun encode(stack: List<OverlayRoute>): List<String> = stack.map { it.name }

    fun decode(names: List<String>): List<OverlayRoute> =
        names.mapNotNull { name -> OverlayRoute.entries.firstOrNull { it.name == name } }
}
