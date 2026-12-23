package com.expensetracker.app

import com.expensetracker.app.util.CurrencyFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CurrencyFormatterTest {
    @Test
    fun formatThb_wholeBaht_omitsDecimals() {
        assertEquals("฿0", CurrencyFormatter.formatThb(0L))
        assertEquals("฿65", CurrencyFormatter.formatThb(6_500L))
        assertEquals("฿1,250", CurrencyFormatter.formatThb(125_000L))
    }

    @Test
    fun formatThb_withSatang_showsTwoDecimals() {
        assertEquals("฿45.50", CurrencyFormatter.formatThb(4_550L))
        assertEquals("฿1,250.05", CurrencyFormatter.formatThb(125_005L))
    }

    @Test
    fun formatCsvAmount_alwaysUsesTwoDecimalsWithoutSymbol() {
        assertEquals("120.00", CurrencyFormatter.formatCsvAmount(12_000L))
        assertEquals("45.50", CurrencyFormatter.formatCsvAmount(4_550L))
    }

    @Test
    fun parseThbToSatang_validInputs() {
        assertEquals(12_000L, CurrencyFormatter.parseThbToSatang("120"))
        assertEquals(4_550L, CurrencyFormatter.parseThbToSatang("45.5"))
        assertEquals(125_025L, CurrencyFormatter.parseThbToSatang("฿1,250.25"))
        assertEquals(50L, CurrencyFormatter.parseThbToSatang("0.50"))
    }

    @Test
    fun parseThbToSatang_invalidOrNonPositive_returnsNull() {
        assertNull(CurrencyFormatter.parseThbToSatang(""))
        assertNull(CurrencyFormatter.parseThbToSatang("."))
        assertNull(CurrencyFormatter.parseThbToSatang("0"))
        assertNull(CurrencyFormatter.parseThbToSatang("0.00"))
        assertNull(CurrencyFormatter.parseThbToSatang("-10"))
        assertNull(CurrencyFormatter.parseThbToSatang("abc"))
    }

    @Test
    fun satangToEditableString_formatsCleanly() {
        assertEquals("", CurrencyFormatter.satangToEditableString(0L))
        assertEquals("120", CurrencyFormatter.satangToEditableString(12_000L))
        assertEquals("45.50", CurrencyFormatter.satangToEditableString(4_550L))
    }

    @Test
    fun sanitizeAmountInput_keepsSingleDotAndTwoDecimals() {
        assertEquals("123.45", CurrencyFormatter.sanitizeAmountInput("1a23.456.7"))
        assertEquals("0.5", CurrencyFormatter.sanitizeAmountInput(".5"))
    }
}
