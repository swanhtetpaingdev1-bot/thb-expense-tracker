package com.expensetracker.app

import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyFormatterTest {

    @Test
    fun parseToMinorUnits_handlesExactDecimalsWithoutFloatingPointDrift() {
        assertEquals(12550L, MoneyFormatter.parseToMinorUnits("125.50"))
        assertEquals(1999L, MoneyFormatter.parseToMinorUnits("19.99"))
        assertEquals(115L, MoneyFormatter.parseToMinorUnits("1.15"))
        assertEquals(125025L, MoneyFormatter.parseToMinorUnits("฿1,250.25"))
        assertEquals(50000L, MoneyFormatter.parseToMinorUnits("THB 500"))
        assertEquals(1005L, MoneyFormatter.parseToMinorUnits("10.054"))
        assertEquals(1006L, MoneyFormatter.parseToMinorUnits("10.055"))
    }

    @Test
    fun parseToMinorUnits_rejectsInvalidZeroAndNegativeWhenDisallowed() {
        assertNull(MoneyFormatter.parseToMinorUnits(""))
        assertNull(MoneyFormatter.parseToMinorUnits("."))
        assertNull(MoneyFormatter.parseToMinorUnits("abc"))
        assertNull(MoneyFormatter.parseToMinorUnits("0"))
        assertNull(MoneyFormatter.parseToMinorUnits("0.00"))
        assertEquals(0L, MoneyFormatter.parseToMinorUnits("0", allowZero = true))
        assertNull(MoneyFormatter.parseToMinorUnits("-12.34"))
        assertEquals(-1234L, MoneyFormatter.parseToMinorUnits("-12.34", allowNegative = true))
    }

    @Test
    fun minorToPlainDecimal_outputsExactTwoDecimalString() {
        assertEquals("0.00", MoneyFormatter.minorToPlainDecimal(0L))
        assertEquals("125.50", MoneyFormatter.minorToPlainDecimal(12550L))
        assertEquals("1000.00", MoneyFormatter.minorToPlainDecimal(100000L))
        assertEquals("-45.05", MoneyFormatter.minorToPlainDecimal(-4505L))
    }

    @Test
    fun format_respectsDecimalModesAndHideBalances() {
        val auto = MoneyFormatConfig("฿", DecimalMode.AUTO, hideBalances = false)
        assertEquals("฿1,250", MoneyFormatter.format(125000L, auto))
        assertEquals("฿1,250.50", MoneyFormatter.format(125050L, auto))
        assertEquals("-฿45.25", MoneyFormatter.format(-4525L, auto))

        val zero = MoneyFormatConfig("฿", DecimalMode.ZERO, hideBalances = false)
        assertEquals("฿1,251", MoneyFormatter.format(125050L, zero))

        val two = MoneyFormatConfig("$", DecimalMode.TWO, hideBalances = false)
        assertEquals("$1,250.00", MoneyFormatter.format(125000L, two))

        val hidden = MoneyFormatConfig("฿", DecimalMode.AUTO, hideBalances = true)
        assertEquals("฿••••", MoneyFormatter.format(125050L, hidden))
        assertEquals("฿1,250.50", MoneyFormatter.format(125050L, hidden, forceVisible = true))
    }
}
