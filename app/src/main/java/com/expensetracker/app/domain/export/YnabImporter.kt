package com.expensetracker.app.domain.export

import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvPreview
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs

data class YnabCsvCandidate(
    val entryName: String,
    val displayName: String,
    val content: String,
    val uncompressedBytes: Long,
)

data class YnabResolvedRow(
    val rawRowIndex: Int,
    val timestampMillis: Long,
    val localDate: LocalDate,
    val hasTime: Boolean,
    val type: TransactionType,
    val amountMinor: Long,
    val accountName: String,
    val transferToAccountName: String?,
    val categoryName: String?,
    val subCategoryName: String?,
    val payeeName: String?,
    val note: String?,
    val currencyCode: String?,
    val tagText: String?,
)

data class YnabBuildResult(
    val rows: List<YnabResolvedRow>,
    val skippedRowCount: Int,
    val deduplicatedMirrorTransferCount: Int,
)

/**
 * Pure-Kotlin YNAB `.zip` archive extractor and Register `.csv` row normalizer.
 * Uses only built-in `java.util.zip.ZipInputStream` and enforces entry-count,
 * streaming uncompressed byte-cap, and zip-slip safety guards.
 */
object YnabImporter {
    const val MAX_ZIP_ENTRIES: Int = 64
    const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 25L * 1024L * 1024L

    private const val STREAM_BUFFER_BYTES = 8 * 1024
    private const val UTF8_BOM = "\uFEFF"

    private val transferPayeeRegex = Regex("""^transfer\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)

    private data class MirrorTransferLegKey(
        val date: LocalDate,
        val amountMinor: Long,
        val fromAccountLower: String,
        val toAccountLower: String,
        val legIsOutflow: Boolean,
    )

    fun isZip(headerBytes: ByteArray, fileName: String? = null): Boolean {
        if (headerBytes.size >= 4) {
            val b0 = headerBytes[0].toInt() and 0xFF
            val b1 = headerBytes[1].toInt() and 0xFF
            val b2 = headerBytes[2].toInt() and 0xFF
            val b3 = headerBytes[3].toInt() and 0xFF
            if (b0 == 0x50 && b1 == 0x4B && b2 == 0x03 && b3 == 0x04) return true
            if (b0 == 0x50 && b1 == 0x4B && b2 == 0x05 && b3 == 0x06) return true
        }
        return fileName?.trim()?.lowercase(Locale.US)?.endsWith(".zip") == true
    }

    /**
     * Extracts safe `.csv` entries from a YNAB `.zip` export stream.
     *
     * Guards:
     * - Caps total entries at [MAX_ZIP_ENTRIES].
     * - Counts decompressed bytes while streaming against [MAX_TOTAL_UNCOMPRESSED_BYTES]
     *   (never trusting `ZipEntry.size`).
     * - Rejects zip-slip paths (`..`, leading `/` or `\`, drive prefixes, or paths
     *   normalizing outside archive root) with [SecurityException].
     * - Ignores directories and macOS metadata (`__MACOSX/`, `._*`).
     */
    fun extractCsvCandidates(input: InputStream): List<YnabCsvCandidate> {
        val candidates = mutableListOf<YnabCsvCandidate>()
        var entryCount = 0
        var totalUncompressedBytes = 0L
        val buffer = ByteArray(STREAM_BUFFER_BYTES)

        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount += 1
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw IllegalArgumentException(
                        "ZIP archive exceeds maximum entry limit ($MAX_ZIP_ENTRIES).",
                    )
                }

                val rawName = entry.name.orEmpty()
                val isDir = entry.isDirectory || rawName.endsWith("/") || rawName.endsWith("\\")
                val normalizedSegments = validateAndNormalizeZipPath(rawName, isDir)
                val baseName = normalizedSegments.lastOrNull().orEmpty()
                val isMacMetadata = normalizedSegments.any { it.equals("__MACOSX", ignoreCase = true) } ||
                    baseName.startsWith("._")
                val isCsv = !isDir && !isMacMetadata && baseName.lowercase(Locale.US).endsWith(".csv")

                if (!isDir) {
                    val out = if (isCsv) ByteArrayOutputStream() else null
                    var entryBytes = 0L
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        entryBytes += read.toLong()
                        totalUncompressedBytes += read.toLong()
                        if (totalUncompressedBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            throw IllegalArgumentException(
                                "ZIP archive exceeds ${MAX_TOTAL_UNCOMPRESSED_BYTES / (1024L * 1024L)} MB uncompressed safety limit.",
                            )
                        }
                        out?.write(buffer, 0, read)
                    }
                    if (out != null) {
                        val text = out.toByteArray().toString(Charsets.UTF_8).removePrefix(UTF8_BOM)
                        candidates.add(
                            YnabCsvCandidate(
                                entryName = normalizedSegments.joinToString("/"),
                                displayName = baseName.ifBlank { rawName },
                                content = text,
                                uncompressedBytes = entryBytes,
                            ),
                        )
                    }
                }

                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        return candidates.sortedWith(
            compareByDescending<YnabCsvCandidate> { candidatePriority(it) }
                .thenByDescending { it.uncompressedBytes }
                .thenBy { it.displayName.lowercase(Locale.US) },
        )
    }

    fun selectDefaultCandidate(candidates: List<YnabCsvCandidate>): YnabCsvCandidate? {
        if (candidates.isEmpty()) return null
        val index = selectDefaultCandidateIndex(candidates)
        return candidates.getOrNull(index)
    }

    fun selectDefaultCandidateIndex(candidates: List<YnabCsvCandidate>): Int {
        if (candidates.isEmpty()) return -1
        var bestIdx = 0
        var bestPriority = candidatePriority(candidates[0])
        var bestBytes = candidates[0].uncompressedBytes
        for (i in 1 until candidates.size) {
            val c = candidates[i]
            val prio = candidatePriority(c)
            if (prio > bestPriority || (prio == bestPriority && c.uncompressedBytes > bestBytes)) {
                bestIdx = i
                bestPriority = prio
                bestBytes = c.uncompressedBytes
            }
        }
        return bestIdx
    }

    fun splitCategoryGroupAndCategory(
        combined: String?,
        separateGroup: String?,
        separateCategory: String?,
    ): Pair<String?, String?> {
        val cleanGroup = separateGroup?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCat = separateCategory?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanGroup != null || cleanCat != null) {
            return if (cleanGroup == null) {
                cleanCat to null
            } else if (cleanCat != null && cleanCat.equals(cleanGroup, ignoreCase = true)) {
                cleanGroup to null
            } else {
                cleanGroup to cleanCat
            }
        }

        val raw = combined?.trim()?.takeIf { it.isNotEmpty() } ?: return null to null
        val colonSplit = when {
            raw.contains(": ") -> raw.split(": ", limit = 2)
            raw.contains(":") -> raw.split(":", limit = 2)
            raw.contains("/") -> raw.split("/", limit = 2)
            else -> listOf(raw)
        }
        val parent = colonSplit.getOrNull(0)?.trim()?.takeIf { it.isNotEmpty() }
        val sub = colonSplit.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        return if (parent == null) {
            sub to null
        } else if (sub != null && sub.equals(parent, ignoreCase = true)) {
            parent to null
        } else {
            parent to sub
        }
    }

    fun isReadyToAssignCategory(
        combined: String? = null,
        group: String? = null,
        category: String? = null,
    ): Boolean {
        val samples = listOfNotNull(combined, group, category)
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
        return samples.any { s ->
            s == "inflow: ready to assign" ||
                s == "ready to assign" ||
                s == "to be budgeted" ||
                s == "inflow: to be budgeted" ||
                s.contains("ready to assign") ||
                s.contains("to be budgeted")
        }
    }

    fun isStartingBalancePayee(payee: String?): Boolean =
        payee?.trim()?.equals("Starting Balance", ignoreCase = true) == true

    fun parseTransferTargetAccount(payee: String?): String? {
        val trimmed = payee?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val match = transferPayeeRegex.matchEntire(trimmed) ?: return null
        return match.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun usesOutflowInflowColumns(mapping: CsvColumnMapping): Boolean =
        mapping.outflowIndex != null || mapping.inflowIndex != null

    /**
     * Resolves YNAB Register rows into normalized transactions, applying:
     * - Exact `BigDecimal` Outflow/Inflow parsing
     * - `Category Group/Category` splitting and `"Ready to Assign"` -> `INCOME`
     * - Optional `"Starting Balance"` skipping
     * - `"Transfer : <Account>"` conversion + pair-matching multiset counter deduplication
     */
    fun buildYnabRows(
        preview: CsvPreview,
        mapping: CsvColumnMapping,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): YnabBuildResult {
        val resolved = mutableListOf<YnabResolvedRow>()
        var skipped = 0
        var deduplicatedMirrors = 0
        val pendingMirrorCounts = mutableMapOf<MirrorTransferLegKey, Int>()

        preview.rows.forEachIndexed { idx, row ->
            val outflowMinor = mapping.outflowIndex
                ?.let { row.getOrNull(it) }
                ?.let { CsvImportPresets.parseCsvAmountMinor(it) }
                ?.let { abs(it) }
                ?: 0L
            val inflowMinor = mapping.inflowIndex
                ?.let { row.getOrNull(it) }
                ?.let { CsvImportPresets.parseCsvAmountMinor(it) }
                ?.let { abs(it) }
                ?: 0L

            val netMinor: Long = if (usesOutflowInflowColumns(mapping)) {
                inflowMinor - outflowMinor
            } else {
                CsvImportPresets.parseCsvAmountMinor(row.getOrNull(mapping.amountIndex).orEmpty()) ?: 0L
            }

            if (netMinor == 0L) {
                skipped += 1
                return@forEachIndexed
            }
            val absMinor = abs(netMinor)

            val payee = mapping.payeeIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
            if (mapping.skipStartingBalances && isStartingBalancePayee(payee)) {
                skipped += 1
                return@forEachIndexed
            }

            val rawDate = row.getOrNull(mapping.dateIndex).orEmpty()
            val timestampMillis = CsvImportPresets.parseFlexibleDate(rawDate, zoneId)
                ?: System.currentTimeMillis()
            val localDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
            val hasTime = rawDate.contains(":")

            val accountName = mapping.accountIndex?.let { row.getOrNull(it) }?.trim().orEmpty()
            val note = mapping.noteIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
            val currency = mapping.currencyIndex?.let { row.getOrNull(it) }?.trim()?.uppercase(Locale.US)
                ?.takeIf { it.isNotEmpty() }
            val tagText = mapping.tagIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }

            val transferTarget = parseTransferTargetAccount(payee)
            if (transferTarget != null) {
                if (!mapping.importYnabTransfers) {
                    skipped += 1
                    return@forEachIndexed
                }

                val isOutflowLeg = netMinor < 0L
                val fromAccount = if (isOutflowLeg) accountName else transferTarget
                val toAccount = if (isOutflowLeg) transferTarget else accountName

                val oppositeKey = MirrorTransferLegKey(
                    date = localDate,
                    amountMinor = absMinor,
                    fromAccountLower = fromAccount.lowercase(Locale.US),
                    toAccountLower = toAccount.lowercase(Locale.US),
                    legIsOutflow = !isOutflowLeg,
                )
                val oppositePending = pendingMirrorCounts[oppositeKey] ?: 0
                if (oppositePending > 0) {
                    if (oppositePending == 1) {
                        pendingMirrorCounts.remove(oppositeKey)
                    } else {
                        pendingMirrorCounts[oppositeKey] = oppositePending - 1
                    }
                    deduplicatedMirrors += 1
                    skipped += 1
                    return@forEachIndexed
                }

                val currentKey = oppositeKey.copy(legIsOutflow = isOutflowLeg)
                pendingMirrorCounts[currentKey] = (pendingMirrorCounts[currentKey] ?: 0) + 1

                resolved.add(
                    YnabResolvedRow(
                        rawRowIndex = idx,
                        timestampMillis = timestampMillis,
                        localDate = localDate,
                        hasTime = hasTime,
                        type = TransactionType.TRANSFER,
                        amountMinor = absMinor,
                        accountName = fromAccount,
                        transferToAccountName = toAccount,
                        categoryName = null,
                        subCategoryName = null,
                        payeeName = payee,
                        note = note,
                        currencyCode = currency,
                        tagText = tagText,
                    ),
                )
                return@forEachIndexed
            }

            val rawCategory = mapping.categoryIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
            val rawSubCategory = mapping.subCategoryIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
            val readyToAssign = isReadyToAssignCategory(
                combined = if (mapping.subCategoryIndex == null) rawCategory else null,
                group = if (mapping.subCategoryIndex != null) rawCategory else null,
                category = rawSubCategory,
            )

            val (parentCat, subCat) = if (readyToAssign) {
                null to null
            } else if (mapping.subCategoryIndex != null) {
                splitCategoryGroupAndCategory(
                    combined = null,
                    separateGroup = rawCategory,
                    separateCategory = rawSubCategory,
                )
            } else {
                splitCategoryGroupAndCategory(
                    combined = rawCategory,
                    separateGroup = null,
                    separateCategory = null,
                )
            }

            val rawType = mapping.typeIndex?.let { row.getOrNull(it) }
            val txType = when {
                readyToAssign -> TransactionType.INCOME
                !rawType.isNullOrBlank() -> CsvImportPresets.resolveTransactionType(
                    rawType = rawType,
                    signedAmountMinor = netMinor,
                    preset = mapping.preset,
                )
                netMinor > 0L -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }

            resolved.add(
                YnabResolvedRow(
                    rawRowIndex = idx,
                    timestampMillis = timestampMillis,
                    localDate = localDate,
                    hasTime = hasTime,
                    type = txType,
                    amountMinor = absMinor,
                    accountName = accountName,
                    transferToAccountName = null,
                    categoryName = parentCat,
                    subCategoryName = subCat,
                    payeeName = payee,
                    note = note,
                    currencyCode = currency,
                    tagText = tagText,
                ),
            )
        }

        return YnabBuildResult(
            rows = resolved,
            skippedRowCount = skipped,
            deduplicatedMirrorTransferCount = deduplicatedMirrors,
        )
    }

    private fun candidatePriority(candidate: YnabCsvCandidate): Int {
        val nameLower = candidate.displayName.lowercase(Locale.US)
        val pathLower = candidate.entryName.lowercase(Locale.US)
        val hasRegister = nameLower.contains("register") || pathLower.contains("register")
        val hasPlanOrBudget = nameLower.contains("plan") || nameLower.contains("budget")
        return when {
            hasRegister && !hasPlanOrBudget -> 3
            hasRegister -> 2
            !hasPlanOrBudget -> 1
            else -> 0
        }
    }

    private fun validateAndNormalizeZipPath(rawName: String, isDir: Boolean): List<String> {
        if (rawName.isBlank()) {
            throw SecurityException("Empty ZIP entry path rejected.")
        }
        if (rawName.startsWith("/") || rawName.startsWith("\\")) {
            throw SecurityException("Absolute ZIP entry path rejected: $rawName")
        }
        if (rawName.length >= 2 && rawName[0].isLetter() && rawName[1] == ':') {
            throw SecurityException("Drive-prefixed ZIP entry path rejected: $rawName")
        }
        val parts = rawName.split('/', '\\')
        val normalized = mutableListOf<String>()
        for (part in parts) {
            if (part.isEmpty() || part == ".") continue
            if (part == "..") {
                throw SecurityException("Path traversal ZIP entry rejected: $rawName")
            }
            normalized.add(part)
        }
        if (normalized.isEmpty() && !isDir) {
            throw SecurityException("Invalid ZIP entry path rejected: $rawName")
        }
        return normalized
    }
}
