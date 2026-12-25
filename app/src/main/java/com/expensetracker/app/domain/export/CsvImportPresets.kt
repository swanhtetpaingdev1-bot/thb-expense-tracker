package com.expensetracker.app.domain.export

import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvPreview
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

enum class CsvImportPreset(val label: String) {
    AUTO_CUSTOM("Custom / Auto"),
    YNAB("YNAB (.zip / .csv)"),
    MONEY_MANAGER("Money Manager"),
    MONEY_LOVER("Money Lover"),
    SPENDEE("Spendee"),
}

data class CsvPresetMatchResult(
    val preset: CsvImportPreset,
    val mapping: CsvColumnMapping,
    val matchedColumns: Int,
    val missingHints: List<String>,
)

data class ParsedCsvRowPreview(
    val rowIndex: Int,
    val dateLabel: String,
    val type: TransactionType,
    val amountMinor: Long,
    val currencyCode: String,
    val categoryLabel: String,
    val subCategoryLabel: String?,
    val accountLabel: String,
    val noteLabel: String?,
    val isPotentialDuplicate: Boolean,
)

data class CsvImportPreviewSummary(
    val validRowCount: Int,
    val skippedRowCount: Int,
    val potentialDuplicateCount: Int,
    val sampleRows: List<ParsedCsvRowPreview>,
    val deduplicatedTransferCount: Int = 0,
)

/**
 * Pure-Kotlin preset CSV mapper & BigDecimal amount/date parser supporting
 * YNAB, Money Manager, Money Lover, Spendee, and generic custom CSVs.
 */
object CsvImportPresets {
    private val displayDateFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val currencyTokenPrefixOrSuffix = Regex(
        """^(?:THB|USD|EUR|GBP|JPY|SGD|MMK|VND|LAK|KRW|CNY|AUD|HKD|MYR|S\$|A\$|HK\$|RM|Ks|[฿$€£¥₩₫₭])\s*|\s*(?:THB|USD|EUR|GBP|JPY|SGD|MMK|VND|LAK|KRW|CNY|AUD|HKD|MYR|S\$|A\$|HK\$|RM|Ks|[฿$€£¥₩₫₭])$""",
        RegexOption.IGNORE_CASE,
    )

    fun detectPreset(headers: List<String>): CsvImportPreset {
        val norm = headers.map { normalizeHeader(it) }.toSet()
        // YNAB Register CSV has Outflow & Inflow (and typically Category Group/Category)
        if (("outflow" in norm && "inflow" in norm) || "category group/category" in norm) {
            return CsvImportPreset.YNAB
        }
        // Money Manager typically has "income/expense" and "subcategory" (or "accounts")
        if ("income/expense" in norm || ("subcategory" in norm && "description" in norm)) {
            return CsvImportPreset.MONEY_MANAGER
        }
        // Spendee typically has "category name", "wallet", and "labels"
        if ("category name" in norm || ("wallet" in norm && "labels" in norm)) {
            return CsvImportPreset.SPENDEE
        }
        // Money Lover typically has "date", "amount", "category", "account" (or "wallet"), "note", "currency"
        if ("currency" in norm && "note" in norm && "category" in norm && ("account" in norm || "wallet" in norm) && "type" !in norm) {
            return CsvImportPreset.MONEY_LOVER
        }
        return CsvImportPreset.AUTO_CUSTOM
    }

    fun buildMapping(headers: List<String>, preset: CsvImportPreset): CsvPresetMatchResult {
        if (headers.isEmpty()) {
            return CsvPresetMatchResult(
                preset = preset,
                mapping = CsvColumnMapping(dateIndex = 0, amountIndex = 0, preset = preset),
                matchedColumns = 0,
                missingHints = listOf("Header row is empty"),
            )
        }

        val norm = headers.map { normalizeHeader(it) }
        val missing = mutableListOf<String>()

        fun exactOrContains(vararg candidates: String): Int? {
            for (c in candidates) {
                val target = normalizeHeader(c)
                val exact = norm.indexOfFirst { it == target }
                if (exact >= 0) return exact
            }
            for (c in candidates) {
                val target = normalizeHeader(c)
                val partial = norm.indexOfFirst { it.contains(target) }
                if (partial >= 0) return partial
            }
            return null
        }

        val mapping = when (preset) {
            CsvImportPreset.YNAB -> {
                val dateIdx = exactOrContains("date")
                val accountIdx = exactOrContains("account")
                val payeeIdx = exactOrContains("payee")
                val combinedCatIdx = norm.indexOfFirst { it == "category group/category" }.takeIf { it >= 0 }
                val catGroupIdx = norm.indexOfFirst { it == "category group" }.takeIf { it >= 0 }
                val catOnlyIdx = norm.indexOfFirst { it == "category" }.takeIf { it >= 0 }
                val (resolvedCatIdx, resolvedSubCatIdx) = when {
                    catGroupIdx != null && catOnlyIdx != null -> catGroupIdx to catOnlyIdx
                    combinedCatIdx != null -> combinedCatIdx to null
                    else -> (catGroupIdx ?: catOnlyIdx) to null
                }
                val noteIdx = exactOrContains("memo", "note")
                val outflowIdx = exactOrContains("outflow")
                val inflowIdx = exactOrContains("inflow")
                val flagIdx = exactOrContains("flag")
                val currencyIdx = exactOrContains("currency")
                val fallbackAmountIdx = outflowIdx ?: inflowIdx ?: exactOrContains("amount", "total", "value")

                if (dateIdx == null) missing.add("Date")
                if (outflowIdx == null && inflowIdx == null) missing.add("Outflow / Inflow")

                CsvColumnMapping(
                    dateIndex = dateIdx ?: 0,
                    amountIndex = fallbackAmountIdx ?: minOf(1, headers.lastIndex),
                    categoryIndex = resolvedCatIdx,
                    subCategoryIndex = resolvedSubCatIdx,
                    accountIndex = accountIdx,
                    payeeIndex = payeeIdx,
                    noteIndex = noteIdx,
                    currencyIndex = currencyIdx,
                    tagIndex = flagIdx,
                    preset = preset,
                    outflowIndex = outflowIdx,
                    inflowIndex = inflowIdx,
                    skipStartingBalances = true,
                    importYnabTransfers = true,
                )
            }

            CsvImportPreset.MONEY_MANAGER -> {
                val dateIdx = exactOrContains("date", "period", "timestamp")
                val accountIdx = exactOrContains("account", "accounts", "wallet")
                val catIdx = exactOrContains("category")
                val subCatIdx = exactOrContains("subcategory", "sub category", "sub-category")
                val noteCol = exactOrContains("note")
                val descCol = exactOrContains("description", "memo")
                val amountIdx = exactOrContains("thb", "amount", "total", "value", "usd", "eur", "jpy", "gbp", "mmk")
                    ?: norm.indexOfFirst { it.length == 3 && it.all { ch -> ch.isLetter() } && it !in setOf("day", "tax", "ref") }.takeIf { it >= 0 }
                val typeIdx = exactOrContains("income/expense", "type", "direction")
                val currencyIdx = exactOrContains("currency")

                if (dateIdx == null) missing.add("Date")
                if (amountIdx == null) missing.add("Amount / THB")
                if (typeIdx == null) missing.add("Income/Expense")

                CsvColumnMapping(
                    dateIndex = dateIdx ?: 0,
                    amountIndex = amountIdx ?: minOf(1, headers.lastIndex),
                    typeIndex = typeIdx,
                    categoryIndex = catIdx,
                    subCategoryIndex = subCatIdx,
                    accountIndex = accountIdx,
                    payeeIndex = if (noteCol != null && descCol != null) noteCol else null,
                    noteIndex = descCol ?: noteCol,
                    currencyIndex = currencyIdx,
                    preset = preset,
                )
            }

            CsvImportPreset.MONEY_LOVER -> {
                val dateIdx = exactOrContains("date", "timestamp")
                val amountIdx = exactOrContains("amount", "total", "value")
                val catIdx = exactOrContains("category", "cat")
                val accountIdx = exactOrContains("account", "wallet", "bank")
                val noteIdx = exactOrContains("note", "description", "memo")
                val currencyIdx = exactOrContains("currency")
                val typeIdx = exactOrContains("type")

                if (dateIdx == null) missing.add("Date")
                if (amountIdx == null) missing.add("Amount")
                if (catIdx == null) missing.add("Category")

                CsvColumnMapping(
                    dateIndex = dateIdx ?: 0,
                    amountIndex = amountIdx ?: minOf(1, headers.lastIndex),
                    typeIndex = typeIdx,
                    categoryIndex = catIdx,
                    accountIndex = accountIdx,
                    noteIndex = noteIdx,
                    currencyIndex = currencyIdx,
                    preset = preset,
                )
            }

            CsvImportPreset.SPENDEE -> {
                val dateIdx = exactOrContains("date", "timestamp")
                val accountIdx = exactOrContains("wallet", "account")
                val typeIdx = exactOrContains("type", "direction")
                val catIdx = exactOrContains("category name", "category")
                val amountIdx = exactOrContains("amount", "total", "value")
                val currencyIdx = exactOrContains("currency")
                val noteIdx = exactOrContains("note", "description", "memo")
                val tagIdx = exactOrContains("labels", "tags", "tag")

                if (dateIdx == null) missing.add("Date")
                if (amountIdx == null) missing.add("Amount")
                if (catIdx == null) missing.add("Category name")

                CsvColumnMapping(
                    dateIndex = dateIdx ?: 0,
                    amountIndex = amountIdx ?: minOf(1, headers.lastIndex),
                    typeIndex = typeIdx,
                    categoryIndex = catIdx,
                    accountIndex = accountIdx,
                    noteIndex = noteIdx,
                    currencyIndex = currencyIdx,
                    tagIndex = tagIdx,
                    preset = preset,
                )
            }

            CsvImportPreset.AUTO_CUSTOM -> {
                val dateIdx = exactOrContains("date", "timestamp", "time", "day")
                val amountIdx = exactOrContains("amount", "total", "value", "price", "cost", "thb")
                val typeIdx = exactOrContains("type", "income/expense", "direction", "kind")
                val catIdx = exactOrContains("category name", "category", "cat", "group")
                val subCatIdx = exactOrContains("subcategory", "sub category", "sub-category")
                val accountIdx = exactOrContains("account", "accounts", "wallet", "bank", "source")
                val payeeIdx = exactOrContains("payee", "merchant", "store", "shop", "vendor")
                val noteIdx = exactOrContains("note", "memo", "description", "detail", "comment")
                val currencyIdx = exactOrContains("currency")
                val tagIdx = exactOrContains("labels", "tags", "tag")

                if (dateIdx == null) missing.add("Date")
                if (amountIdx == null) missing.add("Amount")

                CsvColumnMapping(
                    dateIndex = dateIdx ?: 0,
                    amountIndex = amountIdx ?: minOf(1, headers.lastIndex),
                    typeIndex = typeIdx,
                    categoryIndex = catIdx,
                    subCategoryIndex = subCatIdx,
                    accountIndex = accountIdx,
                    payeeIndex = payeeIdx,
                    noteIndex = noteIdx,
                    currencyIndex = currencyIdx,
                    tagIndex = tagIdx,
                    preset = preset,
                )
            }
        }

        val matchedCount = listOfNotNull(
            mapping.dateIndex.takeIf { it in headers.indices },
            mapping.amountIndex.takeIf { it in headers.indices },
            mapping.outflowIndex,
            mapping.inflowIndex,
            mapping.typeIndex,
            mapping.categoryIndex,
            mapping.subCategoryIndex,
            mapping.accountIndex,
            mapping.payeeIndex,
            mapping.noteIndex,
            mapping.currencyIndex,
            mapping.tagIndex,
        ).distinct().size

        return CsvPresetMatchResult(
            preset = preset,
            mapping = mapping,
            matchedColumns = matchedCount,
            missingHints = missing,
        )
    }

    /**
     * Exact BigDecimal CSV amount parser supporting currency symbols, ISO codes,
     * thousands separators, leading +/-, currency-before-minus (`฿-120.50`), and `(120.50)`.
     */
    fun parseCsvAmountMinor(raw: String): Long? {
        var s = raw.trim()
        if (s.isEmpty()) return null

        var isNegative = false
        if (s.startsWith("(") && s.endsWith(")")) {
            isNegative = true
            s = s.substring(1, s.length - 1).trim()
        }

        // Strip leading/trailing currency tokens repeatedly (handles "THB -120.50" and "-฿120.50")
        repeat(2) {
            if (s.startsWith("-")) {
                isNegative = true
                s = s.substring(1).trim()
            } else if (s.startsWith("+")) {
                s = s.substring(1).trim()
            }
            s = s.replace(currencyTokenPrefixOrSuffix, "").trim()
        }

        s = s.replace(",", "").replace(" ", "")
        if (s.isEmpty() || s == ".") return null

        val decimal = s.toBigDecimalOrNull() ?: return null
        val signed = if (isNegative && decimal > BigDecimal.ZERO) decimal.negate() else decimal
        return signed
            .movePointRight(2)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    }

    fun resolveTransactionType(
        rawType: String?,
        signedAmountMinor: Long,
        preset: CsvImportPreset,
    ): TransactionType {
        val clean = rawType?.trim()?.lowercase().orEmpty()
        if (clean.isNotEmpty()) {
            return when {
                clean.contains("refund") -> TransactionType.REFUND
                clean.contains("transfer") -> TransactionType.TRANSFER
                clean.contains("income") || clean == "in" || clean == "credit" || clean == "+" -> TransactionType.INCOME
                clean.contains("expense") || clean == "out" || clean == "debit" || clean == "-" -> TransactionType.EXPENSE
                signedAmountMinor > 0L && (preset == CsvImportPreset.MONEY_LOVER || preset == CsvImportPreset.SPENDEE) -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
        }
        return when {
            signedAmountMinor < 0L -> TransactionType.EXPENSE
            signedAmountMinor > 0L && (preset == CsvImportPreset.MONEY_LOVER || preset == CsvImportPreset.SPENDEE) -> TransactionType.INCOME
            else -> TransactionType.EXPENSE
        }
    }

    fun parseFlexibleDate(raw: String, zoneId: ZoneId = ZoneId.systemDefault()): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        runCatching { return OffsetDateTime.parse(trimmed).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(trimmed).toEpochMilli() }

        val dateTimePatterns = listOf(
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm", Locale.US),
            DateTimeFormatter.ofPattern("d/M/yyyy H:mm:ss", Locale.US),
            DateTimeFormatter.ofPattern("d/M/yyyy H:mm", Locale.US),
        )
        for (fmt in dateTimePatterns) {
            runCatching {
                return LocalDateTime.parse(trimmed, fmt).atZone(zoneId).toInstant().toEpochMilli()
            }
        }

        val datePatterns = listOf(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.US),
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US),
            DateTimeFormatter.ofPattern("d/M/yyyy", Locale.US),
            DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.US),
            DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US),
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US),
            DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US),
        )
        for (fmt in datePatterns) {
            runCatching {
                return LocalDate.parse(trimmed, fmt).atStartOfDay(zoneId).toInstant().toEpochMilli()
            }
        }
        return null
    }

    fun buildExistingDuplicateKeys(
        existingTransactions: List<TransactionWithDetails>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Set<Pair<LocalDate, Long>> = existingTransactions.map { detail ->
        val date = Instant.ofEpochMilli(detail.transaction.timestampMillis).atZone(zoneId).toLocalDate()
        date to detail.transaction.amountMinor
    }.toSet()

    fun buildPreviewSummary(
        preview: CsvPreview,
        mapping: CsvColumnMapping,
        existingTransactions: List<TransactionWithDetails>,
        defaultCurrencyCode: String = "THB",
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CsvImportPreviewSummary {
        val dupKeys = buildExistingDuplicateKeys(existingTransactions, zoneId)
        if (mapping.preset == CsvImportPreset.YNAB || YnabImporter.usesOutflowInflowColumns(mapping)) {
            val ynab = YnabImporter.buildYnabRows(preview, mapping, zoneId)
            var dupCount = 0
            val samples = mutableListOf<ParsedCsvRowPreview>()
            for (r in ynab.rows) {
                val isDup = (r.localDate to r.amountMinor) in dupKeys
                if (isDup) dupCount += 1
                if (samples.size < 5) {
                    val catLabel = when {
                        r.type == TransactionType.TRANSFER -> "Transfer → ${r.transferToAccountName ?: "Account"}"
                        r.categoryName != null -> r.categoryName
                        r.type == TransactionType.INCOME -> "Income"
                        else -> "Other"
                    }
                    samples.add(
                        ParsedCsvRowPreview(
                            rowIndex = r.rawRowIndex + 1,
                            dateLabel = r.localDate.format(displayDateFmt),
                            type = r.type,
                            amountMinor = r.amountMinor,
                            currencyCode = r.currencyCode ?: defaultCurrencyCode,
                            categoryLabel = catLabel,
                            subCategoryLabel = r.subCategoryName,
                            accountLabel = r.accountName.ifBlank { "Default" },
                            noteLabel = r.note ?: r.payeeName,
                            isPotentialDuplicate = isDup,
                        ),
                    )
                }
            }
            return CsvImportPreviewSummary(
                validRowCount = ynab.rows.size,
                skippedRowCount = ynab.skippedRowCount,
                potentialDuplicateCount = dupCount,
                sampleRows = samples,
                deduplicatedTransferCount = ynab.deduplicatedMirrorTransferCount,
            )
        }

        var validCount = 0
        var skippedCount = 0
        var dupCount = 0
        val samples = mutableListOf<ParsedCsvRowPreview>()

        preview.rows.forEachIndexed { idx, row ->
            val rawAmount = row.getOrNull(mapping.amountIndex).orEmpty()
            val signedMinor = parseCsvAmountMinor(rawAmount)
            if (signedMinor == null || signedMinor == 0L) {
                skippedCount += 1
                return@forEachIndexed
            }
            val absMinor = abs(signedMinor)
            val type = resolveTransactionType(
                rawType = mapping.typeIndex?.let { row.getOrNull(it) },
                signedAmountMinor = signedMinor,
                preset = mapping.preset,
            )
            val rawDate = row.getOrNull(mapping.dateIndex).orEmpty()
            val ts = parseFlexibleDate(rawDate, zoneId)
            val localDate = ts?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            val isDup = localDate != null && (localDate to absMinor) in dupKeys

            validCount += 1
            if (isDup) dupCount += 1

            if (samples.size < 5) {
                val cur = mapping.currencyIndex?.let { row.getOrNull(it) }?.trim()?.uppercase()
                    ?.takeIf { it.isNotEmpty() } ?: defaultCurrencyCode
                samples.add(
                    ParsedCsvRowPreview(
                        rowIndex = idx + 1,
                        dateLabel = localDate?.format(displayDateFmt) ?: rawDate.ifBlank { "Today" },
                        type = type,
                        amountMinor = absMinor,
                        currencyCode = cur,
                        categoryLabel = mapping.categoryIndex?.let { row.getOrNull(it) }?.trim()?.ifBlank { "Other" } ?: "Other",
                        subCategoryLabel = mapping.subCategoryIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() },
                        accountLabel = mapping.accountIndex?.let { row.getOrNull(it) }?.trim()?.ifBlank { "Default" } ?: "Default",
                        noteLabel = (mapping.noteIndex?.let { row.getOrNull(it) } ?: mapping.payeeIndex?.let { row.getOrNull(it) })
                            ?.trim()?.takeIf { it.isNotEmpty() },
                        isPotentialDuplicate = isDup,
                    ),
                )
            }
        }

        return CsvImportPreviewSummary(
            validRowCount = validCount,
            skippedRowCount = skippedCount,
            potentialDuplicateCount = dupCount,
            sampleRows = samples,
        )
    }

    private fun normalizeHeader(raw: String): String =
        raw.removePrefix("\uFEFF").trim().lowercase(Locale.US).replace(Regex("""\s+"""), " ")
}
