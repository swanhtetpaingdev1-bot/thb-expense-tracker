package com.expensetracker.app.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

object CurrencyFormatter {
    const val CURRENCY_SYMBOL = "฿"
    const val CURRENCY_CODE = "THB"

    fun formatThb(amountSatang: Long): String {
        val isNegative = amountSatang < 0L
        val absSatang = abs(amountSatang)
        val hasDecimals = absSatang % 100L != 0L
        val amount = BigDecimal.valueOf(absSatang).movePointLeft(2)
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = true
            minimumFractionDigits = if (hasDecimals) 2 else 0
            maximumFractionDigits = if (hasDecimals) 2 else 0
        }
        val sign = if (isNegative) "-" else ""
        return "$sign$CURRENCY_SYMBOL${formatter.format(amount)}"
    }

    fun formatCsvAmount(amountSatang: Long): String =
        BigDecimal.valueOf(amountSatang)
            .movePointLeft(2)
            .setScale(2, RoundingMode.HALF_UP)
            .toPlainString()

    fun satangToEditableString(amountSatang: Long): String {
        if (amountSatang <= 0L) return ""
        return if (amountSatang % 100L == 0L) {
            (amountSatang / 100L).toString()
        } else {
            BigDecimal.valueOf(amountSatang)
                .movePointLeft(2)
                .setScale(2, RoundingMode.HALF_UP)
                .toPlainString()
        }
    }

    fun sanitizeAmountInput(raw: String): String {
        val builder = StringBuilder()
        var hasDecimalPoint = false
        var decimalDigits = 0
        for (ch in raw) {
            when {
                ch.isDigit() -> {
                    if (hasDecimalPoint) {
                        if (decimalDigits < 2) {
                            builder.append(ch)
                            decimalDigits++
                        }
                    } else {
                        builder.append(ch)
                    }
                }
                ch == '.' && !hasDecimalPoint -> {
                    if (builder.isEmpty()) {
                        builder.append('0')
                    }
                    builder.append('.')
                    hasDecimalPoint = true
                }
            }
        }
        return builder.toString()
    }

    fun parseThbToSatang(raw: String): Long? {
        val cleaned = raw
            .trim()
            .replace(CURRENCY_SYMBOL, "")
            .replace(",", "")
            .replace(" ", "")
        if (cleaned.isEmpty() || cleaned == ".") return null
        val decimal = cleaned.toBigDecimalOrNull() ?: return null
        if (decimal <= BigDecimal.ZERO) return null
        return try {
            val satang = decimal
                .setScale(2, RoundingMode.HALF_UP)
                .movePointRight(2)
                .longValueExact()
            satang.takeIf { it > 0L }
        } catch (_: ArithmeticException) {
            null
        }
    }
}
