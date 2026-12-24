package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import java.time.LocalDate
import java.time.ZoneId

enum class PowerLevel(
    val label: String,
    val minScore: Int,
    val maxScore: Int,
) {
    STARTER("Starter", 0, 19),
    TRACKER("Tracker", 20, 39),
    CONSISTENT("Consistent", 40, 64),
    DISCIPLINED("Disciplined", 65, 84),
    MASTER("Master", 85, 100),
    ;

    companion object {
        fun forScore(score: Int): PowerLevel {
            val clamped = score.coerceIn(0, 100)
            return entries.firstOrNull { clamped in it.minScore..it.maxScore } ?: STARTER
        }

        fun nextAfter(level: PowerLevel): PowerLevel? {
            val idx = entries.indexOf(level)
            return if (idx in 0 until entries.lastIndex) entries[idx + 1] else null
        }
    }
}

enum class PowerBadgeId {
    FIRST_ENTRY,
    STREAK_7,
    STREAK_30,
    ENTRIES_50,
    ENTRIES_100,
    FIRST_BUDGET,
    FIRST_GOAL,
    FIRST_RECEIPT,
}

data class PowerBadge(
    val id: PowerBadgeId,
    val title: String,
    val description: String,
    val isUnlocked: Boolean,
    val progressText: String,
)

data class CatchUpDayStatus(
    val date: LocalDate,
    val epochDay: Long,
    val isToday: Boolean,
    val entryCount: Int,
    val totalSpendMinor: Long,
    val nothingSpent: Boolean,
    val isFrozen: Boolean,
) {
    val isUnlogged: Boolean
        get() = entryCount == 0 && !nothingSpent
}

data class StreakFreezeUpdate(
    val availableFreezes: Int,
    val usedFreezeDays: Set<Long>,
    val lastAwardedDay: Long?,
    val autoAppliedFreezeDay: Long?,
    val changed: Boolean,
)

data class PowerScoreSummary(
    val score: Int = 0,
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val activeDaysInLast30: Int = 0,
    val level: PowerLevel = PowerLevel.STARTER,
    val nextLevel: PowerLevel? = PowerLevel.TRACKER,
    val levelProgressFraction: Float = 0f,
    val pointsToNextLevel: Int = 20,
    val freezesAvailable: Int = 0,
    val maxFreezes: Int = PowerScoreCalculator.MAX_FREEZES,
    val usedFreezeDays: Set<Long> = emptySet(),
    val autoAppliedFreezeYesterday: Boolean = false,
    val todayLoggedCount: Int = 0,
    val todayMarkedNothingSpent: Boolean = false,
    val badges: List<PowerBadge> = emptyList(),
)

/**
 * Pure-Kotlin logging consistency, streak freeze, level, badge, and Catch-up Week engine.
 * Measures consistency strictly — never rewards or penalizes spending amount.
 */
object PowerScoreCalculator {
    const val DAYS_PER_FREEZE = 7
    const val MAX_FREEZES = 3

    fun isNaturallyCovered(row: DailyCheckInEntity?): Boolean =
        row != null && (row.loggedCount > 0 || row.nothingSpent)

    fun evaluateFreezeUpdate(
        checkIns: List<DailyCheckInEntity>,
        availableFreezes: Int,
        usedFreezeDays: Set<Long>,
        lastAwardedDay: Long?,
        todayEpochDay: Long,
    ): StreakFreezeUpdate {
        val byDay = checkIns.associateBy { it.dateEpochDay }
        var freezes = availableFreezes.coerceIn(0, MAX_FREEZES)
        val updatedUsed = usedFreezeDays.toMutableSet()
        var updatedLastAwarded = lastAwardedDay
        var autoAppliedDay: Long? = null

        val yesterday = todayEpochDay - 1L
        val twoDaysAgo = todayEpochDay - 2L
        val yesterdayNatural = isNaturallyCovered(byDay[yesterday])
        val twoDaysAgoCovered = isNaturallyCovered(byDay[twoDaysAgo]) || twoDaysAgo in updatedUsed

        // Auto-apply a freeze only when exactly one day (yesterday) was missed and the day before was covered.
        if (!yesterdayNatural && yesterday !in updatedUsed && twoDaysAgoCovered && freezes > 0) {
            freezes -= 1
            updatedUsed.add(yesterday)
            autoAppliedDay = yesterday
        }

        // Earn 1 freeze per 7 consecutive naturally covered days (capped at MAX_FREEZES).
        val latestNatural = when {
            isNaturallyCovered(byDay[todayEpochDay]) -> todayEpochDay
            isNaturallyCovered(byDay[yesterday]) -> yesterday
            else -> null
        }

        if (latestNatural != null) {
            var streakStart: Long = latestNatural
            while (true) {
                val prev = streakStart - 1L
                if (isNaturallyCovered(byDay[prev]) || prev in updatedUsed) {
                    streakStart = prev
                } else {
                    break
                }
            }
            val countAfter = maxOf(streakStart - 1L, updatedLastAwarded ?: (streakStart - 1L))
            var eligibleNaturalDays = 0
            var d = countAfter + 1L
            while (d <= latestNatural) {
                if (isNaturallyCovered(byDay[d])) {
                    eligibleNaturalDays += 1
                }
                d += 1L
            }
            if (eligibleNaturalDays >= DAYS_PER_FREEZE && freezes < MAX_FREEZES) {
                val earned = eligibleNaturalDays / DAYS_PER_FREEZE
                freezes = (freezes + earned).coerceAtMost(MAX_FREEZES)
                updatedLastAwarded = latestNatural
            }
        }

        val trimmedUsed = updatedUsed
            .filter { it >= todayEpochDay - 90L }
            .toSet()

        val changed = freezes != availableFreezes.coerceIn(0, MAX_FREEZES) ||
            trimmedUsed != usedFreezeDays.filter { it >= todayEpochDay - 90L }.toSet() ||
            updatedLastAwarded != lastAwardedDay

        return StreakFreezeUpdate(
            availableFreezes = freezes,
            usedFreezeDays = trimmedUsed,
            lastAwardedDay = updatedLastAwarded,
            autoAppliedFreezeDay = autoAppliedDay,
            changed = changed,
        )
    }

    fun evaluate(
        checkIns: List<DailyCheckInEntity>,
        totalTransactions: Int,
        totalBudgets: Int,
        totalGoals: Int,
        receiptTransactionsCount: Int,
        freezesAvailable: Int,
        usedFreezeDays: Set<Long>,
        todayEpochDay: Long,
    ): PowerScoreSummary {
        val byDay = checkIns.associateBy { it.dateEpochDay }
        val naturalDays = checkIns
            .filter { isNaturallyCovered(it) }
            .map { it.dateEpochDay }
            .toSet()
        val coveredDays = naturalDays + usedFreezeDays

        val todayCovered = todayEpochDay in coveredDays
        var currentStreak = 0
        var cursor = if (todayCovered) todayEpochDay else todayEpochDay - 1L
        while (cursor in coveredDays) {
            currentStreak += 1
            cursor -= 1L
        }

        val sortedCovered = coveredDays.sorted()
        var longestStreak = 0
        var run = 0
        var prevDay: Long? = null
        for (day in sortedCovered) {
            run = if (prevDay != null && day == prevDay + 1L) run + 1 else 1
            if (run > longestStreak) longestStreak = run
            prevDay = day
        }

        var activeInLast30 = 0
        for (d in (todayEpochDay - 29L)..todayEpochDay) {
            if (d in coveredDays) activeInLast30 += 1
        }
        val score = ((activeInLast30.toFloat() / 30f) * 100f).toInt().coerceIn(0, 100)

        val level = PowerLevel.forScore(score)
        val nextLevel = PowerLevel.nextAfter(level)
        val progress = if (nextLevel == null) {
            1f
        } else {
            val span = (nextLevel.minScore - level.minScore).coerceAtLeast(1)
            ((score - level.minScore).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }
        val pointsToNext = nextLevel?.let { (it.minScore - score).coerceAtLeast(0) } ?: 0

        val todayRow = byDay[todayEpochDay]
        val yesterday = todayEpochDay - 1L
        val autoAppliedYesterday = yesterday in usedFreezeDays && yesterday !in naturalDays

        val badges = listOf(
            PowerBadge(
                id = PowerBadgeId.FIRST_ENTRY,
                title = "First Entry",
                description = "Log your first transaction",
                isUnlocked = totalTransactions >= 1,
                progressText = "${totalTransactions.coerceAtMost(1)}/1",
            ),
            PowerBadge(
                id = PowerBadgeId.STREAK_7,
                title = "7-Day Streak",
                description = "Check in for 7 consecutive days",
                isUnlocked = longestStreak >= 7,
                progressText = "${longestStreak.coerceAtMost(7)}/7 days",
            ),
            PowerBadge(
                id = PowerBadgeId.STREAK_30,
                title = "30-Day Streak",
                description = "Build a 30-day logging habit",
                isUnlocked = longestStreak >= 30,
                progressText = "${longestStreak.coerceAtMost(30)}/30 days",
            ),
            PowerBadge(
                id = PowerBadgeId.ENTRIES_50,
                title = "50 Entries",
                description = "Record 50 transactions locally",
                isUnlocked = totalTransactions >= 50,
                progressText = "${totalTransactions.coerceAtMost(50)}/50",
            ),
            PowerBadge(
                id = PowerBadgeId.ENTRIES_100,
                title = "100 Entries",
                description = "Record 100 transactions locally",
                isUnlocked = totalTransactions >= 100,
                progressText = "${totalTransactions.coerceAtMost(100)}/100",
            ),
            PowerBadge(
                id = PowerBadgeId.FIRST_BUDGET,
                title = "First Budget",
                description = "Create a spending budget",
                isUnlocked = totalBudgets >= 1,
                progressText = "${totalBudgets.coerceAtMost(1)}/1",
            ),
            PowerBadge(
                id = PowerBadgeId.FIRST_GOAL,
                title = "First Goal",
                description = "Start a savings goal",
                isUnlocked = totalGoals >= 1,
                progressText = "${totalGoals.coerceAtMost(1)}/1",
            ),
            PowerBadge(
                id = PowerBadgeId.FIRST_RECEIPT,
                title = "First Receipt",
                description = "Attach or scan a receipt photo",
                isUnlocked = receiptTransactionsCount >= 1,
                progressText = "${receiptTransactionsCount.coerceAtMost(1)}/1",
            ),
        )

        return PowerScoreSummary(
            score = score,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            activeDaysInLast30 = activeInLast30,
            level = level,
            nextLevel = nextLevel,
            levelProgressFraction = progress,
            pointsToNextLevel = pointsToNext,
            freezesAvailable = freezesAvailable.coerceIn(0, MAX_FREEZES),
            maxFreezes = MAX_FREEZES,
            usedFreezeDays = usedFreezeDays,
            autoAppliedFreezeYesterday = autoAppliedYesterday,
            todayLoggedCount = todayRow?.loggedCount ?: 0,
            todayMarkedNothingSpent = todayRow?.nothingSpent == true,
            badges = badges,
        )
    }

    fun buildCatchUpWeek(
        checkIns: List<DailyCheckInEntity>,
        transactions: List<TransactionWithDetails>,
        usedFreezeDays: Set<Long>,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<CatchUpDayStatus> {
        val byDay = checkIns.associateBy { it.dateEpochDay }
        return (6L downTo 0L).map { daysAgo ->
            val date = today.minusDays(daysAgo)
            val epochDay = date.toEpochDay()
            val range = PeriodWindowCalculator.dayRange(date, zoneId)
            val dayTx = transactions.filter {
                it.transaction.timestampMillis in range.startInclusive until range.endExclusive
            }
            val spendMinor = ReportCalculator.computeCashFlow(dayTx).netExpenseMinor
            val checkIn = byDay[epochDay]
            val entryCount = maxOf(dayTx.size, checkIn?.loggedCount ?: 0)
            CatchUpDayStatus(
                date = date,
                epochDay = epochDay,
                isToday = daysAgo == 0L,
                entryCount = entryCount,
                totalSpendMinor = spendMinor,
                nothingSpent = checkIn?.nothingSpent == true && entryCount == 0,
                isFrozen = epochDay in usedFreezeDays,
            )
        }
    }
}
