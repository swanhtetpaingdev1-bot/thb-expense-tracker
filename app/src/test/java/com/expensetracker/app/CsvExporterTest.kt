package com.expensetracker.app

import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.ExpenseEntity
import com.expensetracker.app.util.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CsvExporterTest {
    private val bangkokZone = ZoneId.of("Asia/Bangkok")

    @Test
    fun buildCsv_includesCustomCategoryNamesThaiTextAndRfc4180Escaping() {
        val timestamp = ZonedDateTime.of(2026, 12, 23, 12, 34, 56, 0, bangkokZone)
            .toInstant()
            .toEpochMilli()
        val categoryNames = mapOf(
            CategoryDefaults.FOOD_ID to "Food",
            5L to "Coffee & Bakery",
            6L to "ค่าเดินทาง",
        )
        val expenses = listOf(
            ExpenseEntity(
                id = 1L,
                amountSatang = 6_500L,
                categoryId = 5L,
                note = "ข้าวมันไก่, \"พิเศษ\"",
                timestampMillis = timestamp,
            ),
            ExpenseEntity(
                id = 2L,
                amountSatang = 4_550L,
                categoryId = 6L,
                note = "BTS Asok\nHome",
                timestampMillis = timestamp,
            ),
            ExpenseEntity(
                id = 3L,
                amountSatang = 2_000L,
                categoryId = 999L,
                note = "Fallback",
                timestampMillis = timestamp,
            ),
        )

        val expected = buildString {
            append("id,date,time,category,amount_thb,currency,note\n")
            append("1,2026-12-23,12:34:56,Coffee & Bakery,65.00,THB,\"ข้าวมันไก่, \"\"พิเศษ\"\"\"\n")
            append("2,2026-12-23,12:34:56,ค่าเดินทาง,45.50,THB,\"BTS Asok\nHome\"\n")
            append("3,2026-12-23,12:34:56,Other,20.00,THB,Fallback\n")
        }

        assertEquals(expected, CsvExporter.buildCsv(expenses, categoryNames, bangkokZone))
    }

    @Test
    fun escapeCsvField_leavesPlainTextUnquoted() {
        assertEquals("Pad Kra Pao", CsvExporter.escapeCsvField("Pad Kra Pao"))
        assertEquals("", CsvExporter.escapeCsvField(""))
    }
}
