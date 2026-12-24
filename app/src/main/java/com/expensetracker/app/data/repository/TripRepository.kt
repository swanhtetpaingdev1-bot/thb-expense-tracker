package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.dao.TripDao
import com.expensetracker.app.data.local.entity.TripEntity
import kotlinx.coroutines.flow.Flow

class TripRepository(
    private val tripDao: TripDao,
    private val transactionDao: TransactionDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
) {
    fun observeTrips(): Flow<List<TripEntity>> = tripDao.observeAll()

    suspend fun saveTrip(
        existingId: Long = 0L,
        name: String,
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
        budgetMinor: Long?,
        isActive: Boolean,
        note: String?,
    ): Result<TripEntity> = runCatching {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Trip name cannot be empty" }
        val cleanCode = currencyCode.trim().uppercase().ifBlank { "THB" }
        val normStart = minOf(startEpochDay, endEpochDay)
        val normEnd = maxOf(startEpochDay, endEpochDay)
        val entity = TripEntity(
            id = existingId,
            name = trimmed,
            currencyCode = cleanCode,
            startEpochDay = normStart,
            endEpochDay = normEnd,
            budgetMinor = budgetMinor?.takeIf { it > 0L },
            isActive = isActive,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
        )
        val id = if (existingId > 0L) {
            tripDao.update(entity)
            existingId
        } else {
            tripDao.insert(entity)
        }
        entity.copy(id = id)
    }

    suspend fun setActive(trip: TripEntity, active: Boolean): Result<Unit> = runCatching {
        tripDao.update(trip.copy(isActive = active))
    }

    suspend fun deleteTrip(tripId: Long): Result<Unit> = runCatching {
        runInTransaction {
            transactionDao.clearTripOnTransactions(tripId)
            tripDao.deleteById(tripId)
        }
    }
}
