package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.DailyCheckInDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.preferences.UserPreferencesRepository
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.PowerScoreCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId

data class StreakSummary(
    val currentStreakDays: Int = 0,
    val powerScore: Int = 0,
    val todayLoggedCount: Int = 0,
    val todayMarkedNothingSpent: Boolean = false,
)

class StreakRepository(
    private val dailyCheckInDao: DailyCheckInDao,
    private val transactionDao: TransactionDao,
) {
    fun observeAllCheckIns(): Flow<List<DailyCheckInEntity>> = dailyCheckInDao.observeAll()

    fun observeStreakSummary(
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Flow<StreakSummary> = dailyCheckInDao.observeAll().map { checkIns ->
        computeStreakSummary(checkIns, LocalDate.now(zoneId).toEpochDay())
    }

    suspend fun syncCountForDate(
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val range = PeriodWindowCalculator.dayRange(date, zoneId)
        val count = transactionDao.countBetweenSync(range.startInclusive, range.endExclusive)
        val existing = dailyCheckInDao.getByDateSync(date.toEpochDay())
        val updated = DailyCheckInEntity(
            dateEpochDay = date.toEpochDay(),
            nothingSpent = if (count > 0) false else (existing?.nothingSpent == true),
            loggedCount = count,
        )
        dailyCheckInDao.upsert(updated)
    }

    suspend fun markNothingSpentToday(
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        val today = LocalDate.now(zoneId)
        val range = PeriodWindowCalculator.dayRange(today, zoneId)
        val count = transactionDao.countBetweenSync(range.startInclusive, range.endExclusive)
        if (count == 0) {
            dailyCheckInDao.upsert(
                DailyCheckInEntity(
                    dateEpochDay = today.toEpochDay(),
                    nothingSpent = true,
                    loggedCount = 0,
                ),
            )
        }
    }

    /**
     * Toggles "Nothing spent" for any date (used in Catch-up Week).
     * Returns true if the flag was toggled, false if entries already exist on that date.
     */
    suspend fun toggleNothingSpentForDate(
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val range = PeriodWindowCalculator.dayRange(date, zoneId)
        val count = transactionDao.countBetweenSync(range.startInclusive, range.endExclusive)
        val epochDay = date.toEpochDay()
        if (count > 0) {
            dailyCheckInDao.upsert(
                DailyCheckInEntity(dateEpochDay = epochDay, nothingSpent = false, loggedCount = count),
            )
            return false
        }
        val existing = dailyCheckInDao.getByDateSync(epochDay)
        val newFlag = existing?.nothingSpent != true
        dailyCheckInDao.upsert(
            DailyCheckInEntity(dateEpochDay = epochDay, nothingSpent = newFlag, loggedCount = 0),
        )
        return true
    }

    /**
     * Evaluates earned streak freezes (1 per 7 consecutive naturally logged days, cap 3) and
     * auto-applies 1 freeze when exactly yesterday was missed. Persists updates to DataStore.
     */
    suspend fun reconcileStreakFreezes(
        preferencesRepository: UserPreferencesRepository,
        today: LocalDate = LocalDate.now(),
    ): Long? {
        val prefs = preferencesRepository.current()
        val checkIns = dailyCheckInDao.getAllSync()
        val update = PowerScoreCalculator.evaluateFreezeUpdate(
            checkIns = checkIns,
            availableFreezes = prefs.streakFreezeCount,
            usedFreezeDays = prefs.streakFreezeUsedDays,
            lastAwardedDay = prefs.streakFreezeLastAwardedDay,
            todayEpochDay = today.toEpochDay(),
        )
        if (update.changed) {
            preferencesRepository.updateStreakFreezeState(
                availableCount = update.availableFreezes,
                usedDays = update.usedFreezeDays,
                lastAwardedDay = update.lastAwardedDay,
            )
        }
        return update.autoAppliedFreezeDay
    }

    companion object {
        fun computeStreakSummary(
            checkIns: List<DailyCheckInEntity>,
            todayEpochDay: Long,
        ): StreakSummary {
            val byDay = checkIns.associateBy { it.dateEpochDay }
            val todayRow = byDay[todayEpochDay]
            val todayDone = todayRow != null && (todayRow.loggedCount > 0 || todayRow.nothingSpent)

            var streak = 0
            var cursor = if (todayDone) todayEpochDay else todayEpochDay - 1L
            while (true) {
                val entry = byDay[cursor]
                if (entry != null && (entry.loggedCount > 0 || entry.nothingSpent)) {
                    streak += 1
                    cursor -= 1L
                } else {
                    break
                }
            }

            var activeInLast30 = 0
            for (d in (todayEpochDay - 29L)..todayEpochDay) {
                val entry = byDay[d]
                if (entry != null && (entry.loggedCount > 0 || entry.nothingSpent)) {
                    activeInLast30 += 1
                }
            }
            val score = ((activeInLast30.toFloat() / 30f) * 100f).toInt().coerceIn(0, 100)

            return StreakSummary(
                currentStreakDays = streak,
                powerScore = score,
                todayLoggedCount = todayRow?.loggedCount ?: 0,
                todayMarkedNothingSpent = todayRow?.nothingSpent == true,
            )
        }
    }
}
