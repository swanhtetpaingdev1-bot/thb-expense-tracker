package com.expensetracker.app

import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.domain.export.CsvImportPreset
import com.expensetracker.app.domain.export.CsvImportPresets
import com.expensetracker.app.domain.export.YnabImporter
import com.expensetracker.app.domain.theme.ThemeMode
import com.expensetracker.app.domain.theme.ThemeScheduleResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Phase4BYnabAndThemeTest {

    private val bangkokZone: ZoneId = ZoneId.of("Asia/Bangkok")

    private fun buildZipBytes(entries: List<Pair<String, ByteArray>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                if (!name.endsWith("/") && data.isNotEmpty()) {
                    zos.write(data)
                }
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    // ---- 1. YnabImporter ZIP Safety & Candidate Selection ----

    @Test
    fun ynabZip_detectsMagicBytesAndExtension() {
        val zipBytes = buildZipBytes(listOf("Register.csv" to "Date,Outflow,Inflow\n".toByteArray()))
        assertTrue(YnabImporter.isZip(zipBytes, "export.dat"))
        assertTrue(YnabImporter.isZip("not a zip".toByteArray(), "ynab_export.ZIP"))
        assertFalse(YnabImporter.isZip("Date,Outflow,Inflow\n".toByteArray(), "register.csv"))
    }

    @Test
    fun ynabZip_rejectsZipSlipTraversalAndAbsolutePaths() {
        val maliciousPaths = listOf(
            "../evil.csv",
            "folder/../../escape.csv",
            "/etc/passwd.csv",
            "\\windows\\system.csv",
            "C:\\Users\\evil.csv",
        )
        for (badPath in maliciousPaths) {
            val zip = buildZipBytes(listOf(badPath to "Date,Outflow,Inflow\n".toByteArray()))
            try {
                YnabImporter.extractCsvCandidates(ByteArrayInputStream(zip))
                fail("Expected SecurityException for malicious ZIP path: $badPath")
            } catch (_: SecurityException) {
                // expected
            }
        }
    }

    @Test
    fun ynabZip_enforcesMaxEntryCountCap() {
        val entries = (1..(YnabImporter.MAX_ZIP_ENTRIES + 1)).map { i ->
            "file_$i.csv" to "Date,Outflow,Inflow\n".toByteArray()
        }
        val zip = buildZipBytes(entries)
        try {
            YnabImporter.extractCsvCandidates(ByteArrayInputStream(zip))
            fail("Expected IllegalArgumentException when ZIP exceeds ${YnabImporter.MAX_ZIP_ENTRIES} entries")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("entry limit", ignoreCase = true))
        }
    }

    @Test
    fun ynabZip_enforcesStreamingUncompressedByteCap() {
        // Compress 26 MB of 'A' bytes — compresses tiny in memory, exceeds 25 MB decompressed limit
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("My Budget - Register.csv"))
            val chunk = ByteArray(1024 * 1024) { 'A'.code.toByte() }
            repeat(26) {
                zos.write(chunk)
            }
            zos.closeEntry()
        }
        try {
            YnabImporter.extractCsvCandidates(ByteArrayInputStream(baos.toByteArray()))
            fail("Expected IllegalArgumentException when decompressed ZIP exceeds 25 MB")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("25 MB", ignoreCase = true))
        }
    }

    @Test
    fun ynabZip_skipsMacOsMetadataAndPrefersRegisterCsv() {
        val largeBudgetPlan = "Month,Category,Budgeted\n" + "Jan 2026,Food,5000\n".repeat(40)
        val registerCsv = "Account,Flag,Date,Payee,Category Group/Category,Memo,Outflow,Inflow\n" +
            "Checking,,2026-03-01,Cafe,Food: Coffee,Latte,฿120.00,฿0.00\n"
        val zip = buildZipBytes(
            listOf(
                "__MACOSX/" to ByteArray(0),
                "__MACOSX/._My Budget - Register.csv" to "junk".toByteArray(),
                "._hidden.csv" to "junk".toByteArray(),
                "notes.txt" to "readme".toByteArray(),
                "My Budget as of 2026 - Plan.csv" to largeBudgetPlan.toByteArray(),
                "My Budget as of 2026 - Register.csv" to registerCsv.toByteArray(),
            ),
        )

        val candidates = YnabImporter.extractCsvCandidates(ByteArrayInputStream(zip))
        assertEquals(2, candidates.size)
        assertTrue(candidates.none { it.entryName.contains("__MACOSX") || it.displayName.startsWith("._") })

        val chosen = YnabImporter.selectDefaultCandidate(candidates)
        assertNotNull(chosen)
        assertEquals("My Budget as of 2026 - Register.csv", chosen!!.displayName)
    }

    // ---- 2. YNAB Register CSV Parsing, Categories, Starting Balance & Transfer Dedupe ----

    @Test
    fun ynabCsv_parsesOutflowInflowCategoriesAndStartingBalance() {
        val csv = """
            Account,Flag,Date,Payee,Category Group/Category,Memo,Outflow,Inflow
            Checking,,2026-03-01,Starting Balance,Inflow: Ready to Assign,Initial balance,฿0.00,"฿50,000.00"
            Checking,Blue,2026-03-02,Employer Co,Inflow: Ready to Assign,Monthly salary,฿0.00,"฿45,000.50"
            Checking,,2026-03-03,True Online,"Bills: Internet/Phone","Fiber, March","฿1,250.75",฿0.00
            Cash,,2026-03-04,7-Eleven,Food/Groceries,Snacks,${'$'}15.25,0.00
            Cash,,2026-03-05,Freelance Client,To be Budgeted,Bonus,0,"THB 2,500.00"
            Cash,,2026-03-06,Zero Row,Food/Groceries,Empty,฿0.00,฿0.00
        """.trimIndent()

        val preview = BackupRepository.parseCsvPreview(csv)
        val preset = CsvImportPresets.detectPreset(preview.headers)
        assertEquals(CsvImportPreset.YNAB, preset)

        val match = CsvImportPresets.buildMapping(preview.headers, preset)
        assertTrue(match.missingHints.isEmpty())

        val result = YnabImporter.buildYnabRows(preview, match.mapping, bangkokZone)
        // Starting Balance skipped + Zero Row skipped -> 4 valid rows
        assertEquals(4, result.rows.size)
        assertEquals(2, result.skippedRowCount)

        val salary = result.rows[0]
        assertEquals(TransactionType.INCOME, salary.type)
        assertEquals(4_500_050L, salary.amountMinor)
        assertNull(salary.categoryName)
        assertEquals("Blue", salary.tagText)

        val internet = result.rows[1]
        assertEquals(TransactionType.EXPENSE, internet.type)
        assertEquals(125_075L, internet.amountMinor)
        assertEquals("Bills", internet.categoryName)
        assertEquals("Internet/Phone", internet.subCategoryName)
        assertEquals("Fiber, March", internet.note)

        val groceries = result.rows[2]
        assertEquals(TransactionType.EXPENSE, groceries.type)
        assertEquals(1_525L, groceries.amountMinor)
        assertEquals("Food", groceries.categoryName)
        assertEquals("Groceries", groceries.subCategoryName)

        val bonus = result.rows[3]
        assertEquals(TransactionType.INCOME, bonus.type)
        assertEquals(250_000L, bonus.amountMinor)

        // When skipStartingBalances = false, Starting Balance is included
        val withStarting = YnabImporter.buildYnabRows(
            preview,
            match.mapping.copy(skipStartingBalances = false),
            bangkokZone,
        )
        assertEquals(5, withStarting.rows.size)
        assertEquals(5_000_000L, withStarting.rows[0].amountMinor)
    }

    @Test
    fun ynabCsv_pairMatchingCountPreservesTwoIdenticalSameDayTransfers() {
        // Two legitimate identical ฿500 transfers Checking -> Savings on the same day = 4 mirror rows,
        // PLUS one reversed-order mirror pair (Inflow listed before Outflow) = 2 rows,
        // PLUS one round-trip Savings -> Checking ฿500 on the same day = 2 rows,
        // PLUS one single-sided transfer to an off-budget account = 1 row.
        val csv = """
            Account,Date,Payee,Category Group/Category,Memo,Outflow,Inflow
            Checking,2026-03-10,Transfer : Savings,,Transfer #1,฿500.00,฿0.00
            Checking,2026-03-10,Transfer : Savings,,Transfer #2,฿500.00,฿0.00
            Savings,2026-03-10,Transfer : Checking,,Transfer #1 mirror,฿0.00,฿500.00
            Savings,2026-03-10,Transfer : Checking,,Transfer #2 mirror,฿0.00,฿500.00
            Savings,2026-03-10,Transfer : Checking,,Return leg out,฿500.00,฿0.00
            Checking,2026-03-10,Transfer : Savings,,Return leg in,฿0.00,฿500.00
            Savings,2026-03-11,Transfer : Checking,,Inflow first,฿0.00,฿300.00
            Checking,2026-03-11,Transfer : Savings,,Outflow second,฿300.00,฿0.00
            Checking,2026-03-12,Transfer : OffBudget,,One-sided,฿100.00,฿0.00
        """.trimIndent()

        val preview = BackupRepository.parseCsvPreview(csv)
        val match = CsvImportPresets.buildMapping(preview.headers, CsvImportPreset.YNAB)
        val result = YnabImporter.buildYnabRows(preview, match.mapping, bangkokZone)

        // Expected surviving transfers:
        // 2x (Checking -> Savings 500 on Mar 10)
        // 1x (Savings -> Checking 500 on Mar 10)
        // 1x (Checking -> Savings 300 on Mar 11)
        // 1x (Checking -> OffBudget 100 on Mar 12)
        // Total = 5 surviving transfers, 4 deduplicated mirror legs!
        assertEquals(5, result.rows.size)
        assertEquals(4, result.deduplicatedMirrorTransferCount)
        assertTrue(result.rows.all { it.type == TransactionType.TRANSFER })

        val mar10CheckToSav = result.rows.filter {
            it.localDate == LocalDate.of(2026, 3, 10) &&
                it.accountName == "Checking" &&
                it.transferToAccountName == "Savings" &&
                it.amountMinor == 50_000L
        }
        assertEquals(2, mar10CheckToSav.size)

        val mar10SavToCheck = result.rows.filter {
            it.localDate == LocalDate.of(2026, 3, 10) &&
                it.accountName == "Savings" &&
                it.transferToAccountName == "Checking" &&
                it.amountMinor == 50_000L
        }
        assertEquals(1, mar10SavToCheck.size)

        val mar11 = result.rows.single { it.localDate == LocalDate.of(2026, 3, 11) }
        assertEquals("Checking", mar11.accountName)
        assertEquals("Savings", mar11.transferToAccountName)
        assertEquals(30_000L, mar11.amountMinor)
    }

    @Test
    fun ynabPreviewSummary_reportsDuplicatesAndDeduplicatedTransfers() {
        val csv = """
            Account,Date,Payee,Category Group,Category,Memo,Outflow,Inflow
            Checking,2026-03-15,Cafe,Food,Coffee,Espresso,฿120.00,฿0.00
            Checking,2026-03-15,Transfer : Savings,,,Save,฿500.00,฿0.00
            Savings,2026-03-15,Transfer : Checking,,,Save,฿0.00,฿500.00
        """.trimIndent()
        val preview = BackupRepository.parseCsvPreview(csv)
        val match = CsvImportPresets.buildMapping(preview.headers, CsvImportPreset.YNAB)

        val existingTx = TransactionWithDetails(
            transaction = TransactionEntity(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountMinor = 12_000L,
                accountId = 1L,
                timestampMillis = LocalDate.of(2026, 3, 15).atStartOfDay(bangkokZone).toInstant().toEpochMilli(),
            ),
            splits = emptyList(),
            tags = emptyList(),
            receiptLineItems = emptyList(),
        )

        val summary = CsvImportPresets.buildPreviewSummary(
            preview = preview,
            mapping = match.mapping,
            existingTransactions = listOf(existingTx),
            zoneId = bangkokZone,
        )
        assertEquals(2, summary.validRowCount)
        assertEquals(1, summary.deduplicatedTransferCount)
        assertEquals(1, summary.potentialDuplicateCount)
        assertEquals("Food", summary.sampleRows[0].categoryLabel)
        assertEquals("Coffee", summary.sampleRows[0].subCategoryLabel)
    }

    // ---- 3. ThemeScheduleResolver ----

    @Test
    fun themeSchedule_daytimeWindowAndExactBoundaries() {
        val start = ThemeScheduleResolver.minuteOfDay(9, 0)  // 09:00
        val end = ThemeScheduleResolver.minuteOfDay(17, 0)   // 17:00

        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(8, 59), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(9, 0), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(13, 30), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(16, 59), start, end))
        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(17, 0), start, end))
    }

    @Test
    fun themeSchedule_overnightWrapAndExactBoundaries() {
        val start = ThemeScheduleResolver.DEFAULT_NIGHT_START_MINUTE // 20:00
        val end = ThemeScheduleResolver.DEFAULT_NIGHT_END_MINUTE     // 07:00

        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(19, 59), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(20, 0), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(23, 59), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(0, 0), start, end))
        assertTrue(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(6, 59), start, end))
        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(7, 0), start, end))
        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(14, 0), start, end))
    }

    @Test
    fun themeSchedule_zeroLengthWindowIsNeverActive() {
        val t = ThemeScheduleResolver.minuteOfDay(20, 0)
        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(20, 0), t, t))
        assertFalse(ThemeScheduleResolver.isWithinNightWindow(LocalTime.of(12, 0), t, t))
    }

    @Test
    fun themeSchedule_resolvesModesAmoledAndNightOverride() {
        // LIGHT mode during daytime -> Light, AMOLED suppressed even if enabled
        val lightDay = ThemeScheduleResolver.resolve(
            themeMode = ThemeMode.LIGHT,
            systemIsDark = true,
            amoledDarkEnabled = true,
            nightScheduleEnabled = true,
            now = LocalTime.of(14, 0),
        )
        assertFalse(lightDay.isDark)
        assertFalse(lightDay.isAmoled)
        assertFalse(lightDay.triggeredBySchedule)

        // LIGHT mode during overnight window -> Dark + AMOLED + triggeredBySchedule
        val lightNight = ThemeScheduleResolver.resolve(
            themeMode = ThemeMode.LIGHT,
            systemIsDark = false,
            amoledDarkEnabled = true,
            nightScheduleEnabled = true,
            now = LocalTime.of(22, 30),
        )
        assertTrue(lightNight.isDark)
        assertTrue(lightNight.isAmoled)
        assertTrue(lightNight.triggeredBySchedule)

        // DARK mode -> always dark, AMOLED follows toggle, not schedule-triggered
        val darkDay = ThemeScheduleResolver.resolve(
            themeMode = ThemeMode.DARK,
            systemIsDark = false,
            amoledDarkEnabled = false,
            nightScheduleEnabled = false,
            now = LocalTime.of(11, 0),
        )
        assertTrue(darkDay.isDark)
        assertFalse(darkDay.isAmoled)
        assertFalse(darkDay.triggeredBySchedule)

        // SYSTEM mode follows systemIsDark when schedule off
        val sysLight = ThemeScheduleResolver.resolve(
            themeMode = ThemeMode.SYSTEM,
            systemIsDark = false,
            amoledDarkEnabled = true,
            nightScheduleEnabled = false,
            now = LocalTime.of(23, 0),
        )
        assertFalse(sysLight.isDark)
        assertFalse(sysLight.isAmoled)

        val sysDark = ThemeScheduleResolver.resolve(
            themeMode = ThemeMode.SYSTEM,
            systemIsDark = true,
            amoledDarkEnabled = true,
            nightScheduleEnabled = false,
            now = LocalTime.of(11, 0),
        )
        assertTrue(sysDark.isDark)
        assertTrue(sysDark.isAmoled)
    }
}
