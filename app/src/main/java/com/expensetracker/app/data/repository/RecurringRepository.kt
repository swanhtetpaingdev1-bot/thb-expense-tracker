package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.RecurringRuleDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.domain.finance.RecurringScheduleCalculator
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId

class RecurringRepository(
    private val recurringRuleDao: RecurringRuleDao,
    private val transactionDao: TransactionDao,
    private val streakRepository: StreakRepository,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onWidgetRefresh: suspend () -> Unit = {},
) {
    fun observeRules(): Flow<List<RecurringRuleEntity>> = recurringRuleDao.observeAll()

    suspend fun saveRule(
        existingId: Long = 0L,
        type: TransactionType,
        amountMinor: Long,
        accountId: Long,
        toAccountId: Long? = null,
        categoryId: Long?,
        subCategoryId: Long?,
        payeeName: String?,
        note: String?,
        frequency: RecurringFrequency,
        intervalCount: Int,
        nextDueEpochDay: Long,
        endEpochDay: Long? = null,
        isSubscription: Boolean = false,
        reminderDaysBefore: Int = 0,
        isPaused: Boolean = false,
        autoLog: Boolean = true,
        currencyCode: String = "THB",
        backfillPastOccurrences: Boolean = false,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Result<RecurringRuleEntity> {
        val result = runCatching {
            require(type in listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)) {
                "Recurring rules support Expense, Income, or Transfer"
            }
            require(amountMinor > 0L) { "Amount must be greater than zero" }
            if (type == TransactionType.TRANSFER) {
                require(toAccountId != null && toAccountId != accountId) {
                    "Choose a different destination account for a recurring transfer"
                }
            }
            val safeInterval = intervalCount.coerceAtLeast(1)
            val existing = if (existingId > 0L) recurringRuleDao.getById(existingId) else null
            val cleanPayee = payeeName?.trim()?.takeIf { it.isNotEmpty() }
            val cleanNote = note?.trim()?.take(TransactionRepository.MAX_NOTE_LENGTH)?.takeIf { it.isNotEmpty() }

            val entity = RecurringRuleEntity(
                id = existingId,
                type = type,
                amountMinor = amountMinor,
                accountId = accountId,
                toAccountId = if (type == TransactionType.TRANSFER) toAccountId else null,
                categoryId = if (type == TransactionType.TRANSFER) null else categoryId,
                subCategoryId = if (type == TransactionType.TRANSFER) null else subCategoryId,
                payeeName = cleanPayee,
                note = cleanNote,
                frequency = frequency,
                intervalCount = safeInterval,
                nextDueEpochDay = nextDueEpochDay,
                endEpochDay = endEpochDay,
                isSubscription = isSubscription && type == TransactionType.EXPENSE,
                reminderDaysBefore = reminderDaysBefore.coerceIn(0, 14),
                isPaused = isPaused,
                autoLog = autoLog,
                currencyCode = currencyCode,
                lastGeneratedEpochDay = existing?.lastGeneratedEpochDay,
            )

            var savedRule = entity
            val touchedDates = mutableSetOf<LocalDate>()

            runInTransaction {
                val id = if (existingId > 0L) {
                    recurringRuleDao.update(entity)
                    existingId
                } else {
                    recurringRuleDao.insert(entity)
                }
                savedRule = entity.copy(id = id)

                if (backfillPastOccurrences && !isPaused) {
                    val dueDates = RecurringScheduleCalculator.generateDueDates(
                        startDate = LocalDate.ofEpochDay(savedRule.nextDueEpochDay),
                        upToInclusive = today,
                        frequency = savedRule.frequency,
                        intervalCount = savedRule.intervalCount,
                        endDate = savedRule.endEpochDay?.let { LocalDate.ofEpochDay(it) },
                    )
                    if (dueDates.isNotEmpty()) {
                        for (d in dueDates) {
                            insertGeneratedTransaction(savedRule, d, zoneId)
                            touchedDates.add(d)
                        }
                        val lastLogged = dueDates.last()
                        val nextAfter = RecurringScheduleCalculator.nextOccurrence(
                            lastLogged,
                            savedRule.frequency,
                            savedRule.intervalCount,
                        )
                        val shouldPause = savedRule.endEpochDay != null && nextAfter.toEpochDay() > savedRule.endEpochDay!!
                        savedRule = savedRule.copy(
                            nextDueEpochDay = nextAfter.toEpochDay(),
                            lastGeneratedEpochDay = lastLogged.toEpochDay(),
                            isPaused = savedRule.isPaused || shouldPause,
                        )
                        recurringRuleDao.update(savedRule)
                    }
                }
            }

            touchedDates.forEach { streakRepository.syncCountForDate(it, zoneId) }
            savedRule
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    suspend fun setPaused(ruleId: Long, paused: Boolean): Result<Unit> = runCatching {
        val current = recurringRuleDao.getById(ruleId) ?: error("Recurring rule not found")
        recurringRuleDao.update(current.copy(isPaused = paused))
    }

    suspend fun deleteRule(ruleId: Long): Result<Unit> = runCatching {
        recurringRuleDao.deleteById(ruleId)
    }

    /**
     * Back-fills past due occurrences from [startEpochDay] up to [today] atomically inside a transaction.
     */
    suspend fun backfillRule(
        ruleId: Long,
        startEpochDay: Long,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Result<Int> {
        val touchedDates = mutableSetOf<LocalDate>()
        val result = runCatching {
            var count = 0
            runInTransaction {
                val fresh = recurringRuleDao.getById(ruleId) ?: error("Recurring rule not found")
                val minStart = fresh.lastGeneratedEpochDay?.let { last ->
                    val nextAllowed = RecurringScheduleCalculator.nextOccurrence(
                        LocalDate.ofEpochDay(last),
                        fresh.frequency,
                        fresh.intervalCount,
                    ).toEpochDay()
                    maxOf(startEpochDay, nextAllowed)
                } ?: startEpochDay

                val dueDates = RecurringScheduleCalculator.generateDueDates(
                    startDate = LocalDate.ofEpochDay(minStart),
                    upToInclusive = today,
                    frequency = fresh.frequency,
                    intervalCount = fresh.intervalCount,
                    endDate = fresh.endEpochDay?.let { LocalDate.ofEpochDay(it) },
                )
                for (d in dueDates) {
                    insertGeneratedTransaction(fresh, d, zoneId)
                    touchedDates.add(d)
                    count++
                }
                if (dueDates.isNotEmpty()) {
                    val lastLogged = dueDates.last()
                    val nextAfter = RecurringScheduleCalculator.nextOccurrence(lastLogged, fresh.frequency, fresh.intervalCount)
                    val endReached = fresh.endEpochDay != null && nextAfter.toEpochDay() > fresh.endEpochDay!!
                    recurringRuleDao.update(
                        fresh.copy(
                            nextDueEpochDay = maxOf(fresh.nextDueEpochDay, nextAfter.toEpochDay()),
                            lastGeneratedEpochDay = lastLogged.toEpochDay(),
                            isPaused = fresh.isPaused || endReached,
                        ),
                    )
                }
            }
            touchedDates.forEach { streakRepository.syncCountForDate(it, zoneId) }
            count
        }
        if (result.isSuccess && (result.getOrNull() ?: 0) > 0) onWidgetRefresh()
        return result
    }

    /**
     * Idempotent due-date processor safe for concurrent calls from startup sync and WorkManager.
     * Re-reads each rule inside a Room write transaction and advances nextDueEpochDay + lastGeneratedEpochDay atomically.
     */
    suspend fun processDueAutoLogRules(
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Int {
        val todayEpoch = today.toEpochDay()
        val touchedDates = mutableSetOf<LocalDate>()
        var loggedCount = 0

        runInTransaction {
            val activeRules = recurringRuleDao.getActiveSync()
            for (candidate in activeRules) {
                val fresh = recurringRuleDao.getById(candidate.id) ?: continue
                if (fresh.isPaused || !fresh.autoLog) continue
                if (fresh.nextDueEpochDay > todayEpoch) continue
                if (fresh.lastGeneratedEpochDay != null && fresh.lastGeneratedEpochDay >= fresh.nextDueEpochDay) {
                    // Already generated for nextDueEpochDay; advance pointer defensively and skip duplicate insert.
                    val advanced = RecurringScheduleCalculator.nextOccurrence(
                        LocalDate.ofEpochDay(fresh.lastGeneratedEpochDay),
                        fresh.frequency,
                        fresh.intervalCount,
                    )
                    recurringRuleDao.update(fresh.copy(nextDueEpochDay = advanced.toEpochDay()))
                    continue
                }

                val dueDates = RecurringScheduleCalculator.generateDueDates(
                    startDate = LocalDate.ofEpochDay(fresh.nextDueEpochDay),
                    upToInclusive = today,
                    frequency = fresh.frequency,
                    intervalCount = fresh.intervalCount,
                    endDate = fresh.endEpochDay?.let { LocalDate.ofEpochDay(it) },
                )
                if (dueDates.isEmpty()) continue

                for (dueDate in dueDates) {
                    if (fresh.lastGeneratedEpochDay != null && dueDate.toEpochDay() <= fresh.lastGeneratedEpochDay) {
                        continue
                    }
                    insertGeneratedTransaction(fresh, dueDate, zoneId)
                    touchedDates.add(dueDate)
                    loggedCount++
                }

                val lastLogged = dueDates.last()
                val nextDue = RecurringScheduleCalculator.nextOccurrence(lastLogged, fresh.frequency, fresh.intervalCount)
                val endReached = fresh.endEpochDay != null && nextDue.toEpochDay() > fresh.endEpochDay
                recurringRuleDao.update(
                    fresh.copy(
                        nextDueEpochDay = nextDue.toEpochDay(),
                        lastGeneratedEpochDay = lastLogged.toEpochDay(),
                        isPaused = endReached,
                    ),
                )
            }
        }

        if (loggedCount > 0) {
            touchedDates.forEach { streakRepository.syncCountForDate(it, zoneId) }
            onWidgetRefresh()
        }
        return loggedCount
    }

    suspend fun getUpcomingReminderRules(today: LocalDate = LocalDate.now()): List<RecurringRuleEntity> {
        val todayEpoch = today.toEpochDay()
        return recurringRuleDao.getActiveSync().filter { rule ->
            if (rule.isPaused) return@filter false
            val daysUntil = rule.nextDueEpochDay - todayEpoch
            daysUntil in 0L..rule.reminderDaysBefore.toLong()
        }
    }

    private suspend fun insertGeneratedTransaction(
        rule: RecurringRuleEntity,
        dueDate: LocalDate,
        zoneId: ZoneId,
    ) {
        val ts = dueDate.atTime(9, 0).atZone(zoneId).toInstant().toEpochMilli()
        transactionDao.insertTransaction(
            TransactionEntity(
                type = rule.type,
                amountMinor = rule.amountMinor,
                accountId = rule.accountId,
                toAccountId = rule.toAccountId,
                categoryId = rule.categoryId,
                subCategoryId = rule.subCategoryId,
                payeeName = rule.payeeName,
                note = rule.note,
                timestampMillis = ts,
                hasTime = false,
                currencyCode = rule.currencyCode,
                recurringRuleId = rule.id,
            ),
        )
    }
}
