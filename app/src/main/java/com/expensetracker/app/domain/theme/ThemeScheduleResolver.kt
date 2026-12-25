package com.expensetracker.app.domain.theme

import java.time.LocalTime
import java.util.Locale

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

data class ResolvedAppTheme(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val triggeredBySchedule: Boolean = false,
)

/**
 * Pure-Kotlin theme and scheduled Night Mode resolver.
 * Supports daytime windows (`start < end`) and overnight wrap windows (`start > end`,
 * e.g. `20:00 -> 07:00`) with inclusive start and exclusive end minute semantics.
 */
object ThemeScheduleResolver {
    const val DEFAULT_NIGHT_START_MINUTE: Int = 20 * 60 // 20:00
    const val DEFAULT_NIGHT_END_MINUTE: Int = 7 * 60    // 07:00
    private const val MINUTES_PER_DAY: Int = 24 * 60

    fun clampMinuteOfDay(minuteOfDay: Int): Int =
        minuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)

    fun minuteOfDay(hour: Int, minute: Int): Int =
        hour.coerceIn(0, 23) * 60 + minute.coerceIn(0, 59)

    fun hourOf(minuteOfDay: Int): Int = clampMinuteOfDay(minuteOfDay) / 60

    fun minutePartOf(minuteOfDay: Int): Int = clampMinuteOfDay(minuteOfDay) % 60

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val clamped = clampMinuteOfDay(minuteOfDay)
        return String.format(Locale.US, "%02d:%02d", clamped / 60, clamped % 60)
    }

    /**
     * Returns true when [now] lies inside `[startMinuteOfDay, endMinuteOfDay)`.
     * - Daytime range (`start < end`): `start <= now < end`
     * - Overnight wrap (`start > end`): `now >= start || now < end`
     * - Zero-length (`start == end`): always `false`
     */
    fun isWithinNightWindow(
        now: LocalTime,
        startMinuteOfDay: Int,
        endMinuteOfDay: Int,
    ): Boolean {
        val start = clampMinuteOfDay(startMinuteOfDay)
        val end = clampMinuteOfDay(endMinuteOfDay)
        if (start == end) return false
        val nowMinute = now.hour * 60 + now.minute
        return if (start < end) {
            nowMinute in start until end
        } else {
            nowMinute >= start || nowMinute < end
        }
    }

    fun resolve(
        themeMode: ThemeMode,
        systemIsDark: Boolean,
        amoledDarkEnabled: Boolean,
        nightScheduleEnabled: Boolean,
        nightStartMinuteOfDay: Int = DEFAULT_NIGHT_START_MINUTE,
        nightEndMinuteOfDay: Int = DEFAULT_NIGHT_END_MINUTE,
        now: LocalTime = LocalTime.now(),
    ): ResolvedAppTheme {
        val inNightWindow = nightScheduleEnabled && isWithinNightWindow(
            now = now,
            startMinuteOfDay = nightStartMinuteOfDay,
            endMinuteOfDay = nightEndMinuteOfDay,
        )
        val baseDark = when (themeMode) {
            ThemeMode.SYSTEM -> systemIsDark
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        val resolvedDark = baseDark || inNightWindow
        return ResolvedAppTheme(
            isDark = resolvedDark,
            isAmoled = resolvedDark && amoledDarkEnabled,
            triggeredBySchedule = inNightWindow && !baseDark,
        )
    }
}
