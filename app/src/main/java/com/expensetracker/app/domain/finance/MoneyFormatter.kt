package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.preferences.DecimalMode
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

data class MoneyFormatConfig(
    val currencySymbol: String = "฿",
    val decimalMode: DecimalMode = DecimalMode.AUTO,
    val hideBalances: Boolean = false,
)

object MoneyFormatter {
    const val DEFAULT_CURRENCY_CODE = "THB"
    const val DEFAULT_CURRENCY_SYMBOL = "฿"
    private const val MASK_TEXT = "••••"

    fun format(
        amountMinor: Long,
        config: MoneyFormatConfig = MoneyFormatConfig(),
        forceVisible: Boolean = false,
    ): String {
        if (config.hideBalances && !forceVisible) {
            return "${config.currencySymbol}$MASK_TEXT"
        }
        val isNegative = amountMinor < 0L
        val absMinor = abs(amountMinor)
        val hasFraction = absMinor % 100L != 0L
        val decimal = BigDecimal.valueOf(absMinor).movePointLeft(2)

        val (minFrac, maxFrac, displayDecimal) = when (config.decimalMode) {
            DecimalMode.AUTO -> if (hasFraction) Triple(2, 2, decimal) else Triple(0, 0, decimal)
            DecimalMode.ZERO -> Triple(0, 0, decimal.setScale(0, RoundingMode.HALF_UP))
            DecimalMode.TWO -> Triple(2, 2, decimal.setScale(2, RoundingMode.HALF_UP))
        }

        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = true
            minimumFractionDigits = minFrac
            maximumFractionDigits = maxFrac
        }
        val sign = if (isNegative) "-" else ""
        return "$sign${config.currencySymbol}${formatter.format(displayDecimal)}"
    }

    /**
     * Exact BigDecimal decimal string for CSV exports (e.g., 12550L -> "125.50").
     */
    fun minorToPlainDecimal(amountMinor: Long): String =
        BigDecimal.valueOf(amountMinor)
            .movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
            .toPlainString()

    fun minorToEditableInput(amountMinor: Long): String {
        if (amountMinor == 0L) return ""
        val absMinor = abs(amountMinor)
        return if (absMinor % 100L == 0L) {
            val prefix = if (amountMinor < 0L) "-" else ""
            "$prefix${absMinor / 100L}"
        } else {
            minorToPlainDecimal(amountMinor)
        }
    }

    fun sanitizeDecimalInput(
        raw: String,
        allowNegative: Boolean = false,
    ): String {
        val builder = StringBuilder()
        var hasDecimal = false
        var decimals = 0
        for (ch in raw) {
            when {
                ch == '-' && allowNegative && builder.isEmpty() -> builder.append('-')
                ch.isDigit() -> {
                    if (hasDecimal) {
                        if (decimals < 2) {
                            builder.append(ch)
                            decimals++
                        }
                    } else {
                        builder.append(ch)
                    }
                }
                ch == '.' && !hasDecimal -> {
                    if (builder.isEmpty() || (builder.length == 1 && builder[0] == '-')) {
                        builder.append('0')
                    }
                    builder.append('.')
                    hasDecimal = true
                }
            }
        }
        return builder.toString()
    }

    /**
     * Exact BigDecimal parser converting user text or CSV values to Long minor units (never Double * 100).
     */
    fun parseToMinorUnits(
        raw: String,
        allowZero: Boolean = false,
        allowNegative: Boolean = false,
    ): Long? {
        val cleaned = raw
            .trim()
            .replace("฿", "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace("THB", "", ignoreCase = true)
            .replace(",", "")
            .replace(" ", "")
        if (cleaned.isEmpty() || cleaned == "." || cleaned == "-" || cleaned == "-.") return null
        val decimal = cleaned.toBigDecimalOrNull() ?: return null
        if (!allowNegative && decimal < BigDecimal.ZERO) return null
        if (!allowZero && decimal.compareTo(BigDecimal.ZERO) == 0) return null
        return try {
            decimal
                .setScale(2, RoundingMode.HALF_UP)
                .movePointRight(2)
                .longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }
}
