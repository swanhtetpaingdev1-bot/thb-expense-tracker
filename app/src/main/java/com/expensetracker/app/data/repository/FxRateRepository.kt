package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.FxRateDao
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.domain.fx.FxConverter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class FxRateRepository(
    private val fxRateDao: FxRateDao,
    private val fetchUrlText: suspend (String) -> String = { url -> defaultHttpGet(url) },
) {
    fun observeRates(): Flow<List<FxRateCacheEntity>> = fxRateDao.observeAll()

    suspend fun getAllRatesSync(): List<FxRateCacheEntity> = fxRateDao.getAllSync()

    /**
     * Fetches daily FX rates from Frankfurter (`base=<baseCurrency>`) and caches them locally.
     * NEVER overwrites rows where `isManualOverride == true`.
     */
    suspend fun refreshRates(baseCurrency: String = "THB"): Result<Int> = runCatching {
        val cleanBase = baseCurrency.trim().uppercase().ifBlank { "THB" }
        val url = "https://api.frankfurter.dev/v1/latest?base=$cleanBase"
        val raw = withContext(Dispatchers.IO) { fetchUrlText(url) }
        val parsed = FxConverter.parseFrankfurterLatest(raw)
        val nowMillis = System.currentTimeMillis()
        val asOf = parsed.date.ifBlank { LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE) }

        val existingByKey = fxRateDao.getAllSync().associateBy { it.pairKey }
        val toSave = mutableListOf<FxRateCacheEntity>()
        for ((quote, rate) in parsed.rates) {
            if (rate <= 0.0 || rate.isNaN() || rate.isInfinite()) continue
            val key = FxConverter.pairKey(cleanBase, quote)
            val existing = existingByKey[key]
            if (existing?.isManualOverride == true) {
                continue // Preserve user manual override across live refreshes
            }
            toSave.add(
                FxRateCacheEntity(
                    pairKey = key,
                    baseCurrency = cleanBase,
                    quoteCurrency = quote.trim().uppercase(),
                    rate = rate,
                    asOfDate = asOf,
                    updatedAtMillis = nowMillis,
                    isManualOverride = false,
                ),
            )
        }
        if (toSave.isNotEmpty()) {
            fxRateDao.insertAllReplace(toSave)
        }
        toSave.size
    }

    suspend fun refreshIfStale(
        baseCurrency: String = "THB",
        maxAgeMillis: Long = 24L * 60L * 60L * 1000L,
    ) {
        val cleanBase = baseCurrency.trim().uppercase().ifBlank { "THB" }
        val existing = fxRateDao.getAllSync().filter { it.baseCurrency.equals(cleanBase, ignoreCase = true) && !it.isManualOverride }
        val latestUpdate = existing.maxOfOrNull { it.updatedAtMillis } ?: 0L
        if (System.currentTimeMillis() - latestUpdate >= maxAgeMillis) {
            refreshRates(cleanBase)
        }
    }

    /**
     * Saves a manual override where user enters "1 [quoteCurrency] = [primaryPerOneForeign] [baseCurrency]".
     * Stores canonical `rate = 1 / primaryPerOneForeign` (`1 base = rate quote`) with `isManualOverride = true`.
     */
    suspend fun saveManualRate(
        baseCurrency: String,
        quoteCurrency: String,
        primaryPerOneForeign: BigDecimal,
    ): Result<FxRateCacheEntity> = runCatching {
        val cleanBase = baseCurrency.trim().uppercase().ifBlank { "THB" }
        val cleanQuote = quoteCurrency.trim().uppercase()
        require(cleanQuote.length in 2..5) { "Enter a valid currency code (e.g., USD, MMK)" }
        require(cleanQuote != cleanBase) { "Quote currency must differ from $cleanBase" }
        val storedRate = FxConverter.primaryPerForeignToStoredRate(primaryPerOneForeign)
        val entity = FxRateCacheEntity(
            pairKey = FxConverter.pairKey(cleanBase, cleanQuote),
            baseCurrency = cleanBase,
            quoteCurrency = cleanQuote,
            rate = storedRate,
            asOfDate = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
            updatedAtMillis = System.currentTimeMillis(),
            isManualOverride = true,
        )
        fxRateDao.upsert(entity)
        entity
    }

    suspend fun deleteManualOverride(pairKey: String): Result<Unit> = runCatching {
        fxRateDao.deleteByPairKey(pairKey)
    }

    companion object {
        private const val TIMEOUT_MS = 10_000

        private fun defaultHttpGet(urlString: String): String {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("FX service returned HTTP $code")
                }
                return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }
}
