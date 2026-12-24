package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.InvestmentHoldingDao
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.InvestmentKind
import kotlinx.coroutines.flow.Flow

class InvestmentHoldingRepository(
    private val investmentHoldingDao: InvestmentHoldingDao,
) {
    fun observeHoldings(): Flow<List<InvestmentHoldingEntity>> =
        investmentHoldingDao.observeAll()

    suspend fun saveHolding(
        existingId: Long = 0L,
        name: String,
        kind: InvestmentKind,
        quantity: Double,
        currentValueMinor: Long,
        costBasisMinor: Long,
        currencyCode: String = "THB",
    ): Result<Long> = runCatching {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Holding name cannot be empty" }
        require(currentValueMinor >= 0L) { "Current value cannot be negative" }
        require(costBasisMinor >= 0L) { "Cost basis cannot be negative" }
        val cleanQty = if (quantity.isFinite() && quantity >= 0.0) quantity else 0.0
        val cleanCurrency = currencyCode.trim().uppercase().ifBlank { "THB" }

        val entity = InvestmentHoldingEntity(
            id = existingId,
            name = cleanName,
            kind = kind,
            quantity = cleanQty,
            currentValueMinor = currentValueMinor,
            costBasisMinor = costBasisMinor,
            currencyCode = cleanCurrency,
            updatedAtMillis = System.currentTimeMillis(),
        )
        if (existingId > 0L) {
            investmentHoldingDao.update(entity)
            existingId
        } else {
            investmentHoldingDao.insert(entity)
        }
    }

    suspend fun deleteHolding(id: Long) {
        investmentHoldingDao.deleteById(id)
    }
}
