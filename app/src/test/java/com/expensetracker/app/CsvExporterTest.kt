package com.expensetracker.app

import com.expensetracker.app.data.ExpenseCategory
import com.expensetracker.app.data.ExpenseEntity
import com.expensetracker.app.util.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CsvExporterTest {
    private val bangkokZone = ZoneId.of("Asia/Bangkok")

    @Test
    fun buildCsv_includesHeaderThaiTextAndRfc4180Escaping() {
        val timestamp = ZonedDateTime.of(2026, 12, 23, 12, 34, 56, 0, bangkokZone)
            .toInstant()
            .toEpochMilli()
        val expenses = listOf(
            ExpenseEntity(
                id = 1L,
                amountSatang = 6_500L,
                category = ExpenseCategory.FOOD,
                note = "ข้าวมันไก่, \"พิเศษ\"",
                timestampMillis = timestamp,
            ),
            ExpenseEntity(
                id = 2L,
                amountSatang = 4_550L,
                category = ExpenseCategory.TRANSPORT,
                note = "BTS Asok\nHome",
                timestampMillis = timestamp,
            ),
        )

        val expected = buildString {
            append("id,date,time,category,amount_thb,currency,note\n")
            append("1,2026-12-23,12:34:56,Food,65.00,THB,\"ข้าวมันไก่, \"\"พิเศษ\"\"\"\n")
            append("2,2026-12-23,12:34:56,Transport,45.50,THB,\"BTS Asok\nHome\"\n")
        }

        assertEquals(expected, CsvExporter.buildCsv(expenses, bangkokZone))
    }

    @Test
    fun escapeCsvField_leavesPlainTextUnquoted() {
        assertEquals("Pad Kra Pao", CsvExporter.escapeCsvField("Pad Kra Pao"))
        assertEquals("", CsvExporter.escapeCsvField(""))
    }
}
