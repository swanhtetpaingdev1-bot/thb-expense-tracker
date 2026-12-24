package com.expensetracker.app.domain.fx

import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.RoundingMode

data class FrankfurterLatestResponse(
    val amount: Double = 1.0,
    val base: String = "THB",
    val date: String = "",
    val rates: Map<String, Double> = emptyMap(),
)

/**
 * Pure BigDecimal FX helper.
 *
 * Canonical stored rate convention (matching Frankfurter `base=THB`):
 * `1 baseCurrency (e.g. THB) = storedRate quoteCurrency (e.g. USD)`
 *
 * Example: if 1 USD = 35.00 THB, then `storedRate = 1 / 35.00 = 0.0285714286` (pairKey = "THB_USD").
 */
object FxConverter {
    private val json = Json { ignoreUnknownKeys = true }

    val commonForeignCurrencies: List<String> = listOf(
        "USD", "EUR", "JPY", "GBP", "SGD", "MMK", "VND", "LAK", "KRW", "CNY", "AUD", "HKD", "MYR",
    )

    fun pairKey(baseCurrency: String, quoteCurrency: String): String =
        "${baseCurrency.trim().uppercase()}_${quoteCurrency.trim().uppercase()}"

    fun currencySymbolFor(code: String): String = when (code.trim().uppercase()) {
        "THB" -> "฿"
        "USD" -> "$"
        "EUR" -> "€"
        "JPY", "CNY" -> "¥"
        "GBP" -> "£"
        "SGD" -> "S$"
        "AUD" -> "A$"
        "HKD" -> "HK$"
        "KRW" -> "₩"
        "VND" -> "₫"
        "LAK" -> "₭"
        "MMK" -> "Ks "
        "MYR" -> "RM "
        else -> "${code.trim().uppercase()} "
    }

    fun parseFrankfurterLatest(rawJson: String): FrankfurterLatestResponse {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val amount = root["amount"]?.jsonPrimitive?.doubleOrNull ?: 1.0
        val base = root["base"]?.jsonPrimitive?.content ?: "THB"
        val date = root["date"]?.jsonPrimitive?.content ?: ""
        val ratesObj = root["rates"]?.jsonObject
        val rates = buildMap {
            ratesObj?.forEach { (code, elem) ->
                val v = elem.jsonPrimitive.doubleOrNull
                if (v != null && v > 0.0) {
                    put(code.trim().uppercase(), v)
                }
            }
        }
        return FrankfurterLatestResponse(amount = amount, base = base, date = date, rates = rates)
    }

    /**
     * Converts user-friendly input "1 Foreign = X Primary (THB)" into stored `base=THB` rate (`1 / X`).
     */
    fun primaryPerForeignToStoredRate(primaryPerOneForeign: BigDecimal): Double {
        require(primaryPerOneForeign > BigDecimal.ZERO) { "Exchange rate must be greater than zero" }
        return BigDecimal.ONE
            .divide(primaryPerOneForeign, 10, RoundingMode.HALF_UP)
            .toDouble()
    }

    /**
     * Converts stored `base=THB` rate back to human-friendly "1 Foreign = X Primary (THB)".
     */
    fun storedRateToPrimaryPerForeign(storedRate: Double): BigDecimal? {
        if (storedRate <= 0.0 || storedRate.isNaN() || storedRate.isInfinite()) return null
        return BigDecimal.ONE.divide(BigDecimal.valueOf(storedRate), 6, RoundingMode.HALF_UP)
    }

    /**
     * Converts foreign minor units into primary (THB) minor units using stored `base=THB` rate (`amount / storedRate`).
     */
    fun convertForeignToPrimaryMinor(
        foreignAmountMinor: Long,
        storedBaseToQuoteRate: Double,
    ): Long {
        if (foreignAmountMinor == 0L) return 0L
        require(storedBaseToQuoteRate > 0.0) { "Exchange rate must be positive" }
        return BigDecimal.valueOf(foreignAmountMinor)
            .divide(BigDecimal.valueOf(storedBaseToQuoteRate), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /**
     * Converts foreign minor units directly using "1 Foreign = X Primary (THB)" (`amount * primaryPerOneForeign`).
     */
    fun convertForeignToPrimaryUsingDirectMultiplier(
        foreignAmountMinor: Long,
        primaryPerOneForeign: BigDecimal,
    ): Long {
        if (foreignAmountMinor == 0L) return 0L
        require(primaryPerOneForeign > BigDecimal.ZERO) { "Exchange rate must be positive" }
        return BigDecimal.valueOf(foreignAmountMinor)
            .multiply(primaryPerOneForeign)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    /**
     * Converts primary (THB) minor units into secondary/quote currency minor units (`amount * storedRate`).
     */
    fun convertPrimaryToQuoteMinor(
        primaryAmountMinor: Long,
        storedBaseToQuoteRate: Double,
    ): Long {
        if (primaryAmountMinor == 0L) return 0L
        require(storedBaseToQuoteRate > 0.0) { "Exchange rate must be positive" }
        return BigDecimal.valueOf(primaryAmountMinor)
            .multiply(BigDecimal.valueOf(storedBaseToQuoteRate))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun formatSecondaryEquivalent(
        primaryAmountMinor: Long,
        secondaryCurrencyCode: String,
        storedBaseToQuoteRate: Double,
        decimalMode: DecimalMode = DecimalMode.TWO,
        hideBalances: Boolean = false,
    ): String {
        val quoteSymbol = currencySymbolFor(secondaryCurrencyCode)
        val convertedMinor = convertPrimaryToQuoteMinor(primaryAmountMinor, storedBaseToQuoteRate)
        val formatted = MoneyFormatter.format(
            amountMinor = convertedMinor,
            config = MoneyFormatConfig(
                currencySymbol = quoteSymbol,
                decimalMode = decimalMode,
                hideBalances = hideBalances,
            ),
        )
        return "≈ $formatted"
    }
}
