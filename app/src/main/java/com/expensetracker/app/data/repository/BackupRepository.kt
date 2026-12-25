package com.expensetracker.app.data.repository

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.AccountDao
import com.expensetracker.app.data.local.dao.AutoLogRuleDao
import com.expensetracker.app.data.local.dao.BudgetDao
import com.expensetracker.app.data.local.dao.CategoryDao
import com.expensetracker.app.data.local.dao.DailyCheckInDao
import com.expensetracker.app.data.local.dao.FxRateDao
import com.expensetracker.app.data.local.dao.GroupDao
import com.expensetracker.app.data.local.dao.InvestmentHoldingDao
import com.expensetracker.app.data.local.dao.LoanDao
import com.expensetracker.app.data.local.dao.PendingCaptureDao
import com.expensetracker.app.data.local.dao.ReceiptLineItemDao
import com.expensetracker.app.data.local.dao.RecurringRuleDao
import com.expensetracker.app.data.local.dao.SavingsGoalDao
import com.expensetracker.app.data.local.dao.TagDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.dao.TripDao
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.export.CsvImportPreset
import com.expensetracker.app.domain.export.CsvImportPresets
import com.expensetracker.app.domain.export.EncryptedBackupCodec
import com.expensetracker.app.domain.export.YnabCsvCandidate
import com.expensetracker.app.domain.export.YnabImporter
import com.expensetracker.app.domain.finance.MoneyFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class BackupFileKind {
    PLAIN_JSON,
    ENCRYPTED_V1,
}

data class BackupFileInspection(
    val kind: BackupFileKind,
    val rawText: String,
)

class BackupRepository(
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
    private val tagDao: TagDao,
    private val transactionDao: TransactionDao,
    private val dailyCheckInDao: DailyCheckInDao,
    private val budgetDao: BudgetDao? = null,
    private val recurringRuleDao: RecurringRuleDao? = null,
    private val savingsGoalDao: SavingsGoalDao? = null,
    private val loanDao: LoanDao? = null,
    private val tripDao: TripDao? = null,
    private val fxRateDao: FxRateDao? = null,
    private val receiptLineItemDao: ReceiptLineItemDao? = null,
    private val autoLogRuleDao: AutoLogRuleDao? = null,
    private val pendingCaptureDao: PendingCaptureDao? = null,
    private val groupDao: GroupDao? = null,
    private val investmentHoldingDao: InvestmentHoldingDao? = null,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val ensureSeeded: suspend () -> Unit = {},
    private val onWidgetRefresh: suspend () -> Unit = {},
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val payload = AppBackupPayload(
            schemaVersion = 5,
            exportedAtMillis = System.currentTimeMillis(),
            accounts = accountDao.getAllAccountsSync(),
            categories = categoryDao.getAllCategoriesSync(),
            tags = tagDao.getAllTagsSync(),
            transactions = transactionDao.getAllTransactionsSync(),
            splits = transactionDao.getAllSplitsSync(),
            transactionTags = transactionDao.getAllTagCrossRefsSync(),
            dailyCheckIns = dailyCheckInDao.getAllSync(),
            budgets = budgetDao?.getAllSync().orEmpty(),
            recurringRules = recurringRuleDao?.getAllSync().orEmpty(),
            savingsGoals = savingsGoalDao?.getAllGoalsSync().orEmpty(),
            goalContributions = savingsGoalDao?.getAllContributionsSync().orEmpty(),
            loans = loanDao?.getAllLoansSync().orEmpty(),
            loanPayments = loanDao?.getAllPaymentsSync().orEmpty(),
            trips = tripDao?.getAllSync().orEmpty(),
            fxRates = fxRateDao?.getAllSync().orEmpty(),
            receiptLineItems = receiptLineItemDao?.getAllSync().orEmpty(),
            autoLogRules = autoLogRuleDao?.getAllSync().orEmpty(),
            pendingCaptures = pendingCaptureDao?.getAllSync().orEmpty(),
            expenseGroups = groupDao?.getAllGroupsSync().orEmpty(),
            groupMembers = groupDao?.getAllMembersSync().orEmpty(),
            groupExpenseSplits = groupDao?.getAllSplitsSync().orEmpty(),
            investmentHoldings = investmentHoldingDao?.getAllSync().orEmpty(),
        )
        json.encodeToString(payload)
    }

    /**
     * Parses and validates a plain backup JSON payload before any DB table is cleared.
     */
    private fun parseAndValidatePayload(rawJson: String): AppBackupPayload {
        val stripped = rawJson.removePrefix(UTF8_BOM).trim()
        require(stripped.startsWith("{")) { "Backup file is not a valid JSON object." }
        val element = json.parseToJsonElement(stripped)
        require(element is JsonObject) { "Backup file is not a valid JSON object." }
        require(
            "schemaVersion" in element ||
                "accounts" in element ||
                "transactions" in element ||
                "categories" in element,
        ) {
            "File does not appear to be a THB Finance backup."
        }
        val payload = json.decodeFromString<AppBackupPayload>(stripped)
        require(payload.schemaVersion in 1..5) {
            "Unsupported backup schema version: ${payload.schemaVersion}"
        }
        return payload
    }

    /**
     * FK-safe full JSON restore inside a single transaction (supports v3, v4, and v5 backups):
     * Validates JSON + schemaVersion BEFORE clearing any Room tables; clears child-first
     * and inserts parent-first while preserving original IDs.
     */
    suspend fun restoreBackupJson(rawJson: String): Result<BackupRestoreStats> {
        val result = runCatching {
            val payload = parseAndValidatePayload(rawJson)
            val parentCategories = payload.categories.filter { it.parentCategoryId == null }
            val childCategories = payload.categories.filter { it.parentCategoryId != null }

            runInTransaction {
                // Clear child-first across all 22 tables.
                groupDao?.deleteAllSplits()
                groupDao?.deleteAllMembers()
                groupDao?.deleteAllGroups()
                receiptLineItemDao?.deleteAll()
                pendingCaptureDao?.deleteAll()
                autoLogRuleDao?.deleteAll()
                investmentHoldingDao?.deleteAll()
                dailyCheckInDao.deleteAll()
                transactionDao.deleteAllTagCrossRefs()
                transactionDao.deleteAllSplits()
                loanDao?.deleteAllPayments()
                transactionDao.deleteAllTransactions()
                loanDao?.deleteAllLoans()
                savingsGoalDao?.deleteAllContributions()
                savingsGoalDao?.deleteAllGoals()
                recurringRuleDao?.deleteAll()
                budgetDao?.deleteAll()
                fxRateDao?.deleteAll()
                tripDao?.deleteAll()
                tagDao.deleteAll()
                categoryDao.deleteAllChildren()
                categoryDao.deleteAllParents()
                accountDao.deleteAll()

                // Insert parent-first preserving original IDs.
                accountDao.insertAllReplace(payload.accounts)
                categoryDao.insertAllReplace(parentCategories)
                categoryDao.insertAllReplace(childCategories)
                tagDao.insertAllReplace(payload.tags)
                tripDao?.insertAllReplace(payload.trips)
                fxRateDao?.insertAllReplace(payload.fxRates)
                budgetDao?.insertAllReplace(payload.budgets)
                recurringRuleDao?.insertAllReplace(payload.recurringRules)
                savingsGoalDao?.insertAllGoalsReplace(payload.savingsGoals)
                savingsGoalDao?.insertAllContributionsReplace(payload.goalContributions)
                loanDao?.insertAllLoansReplace(payload.loans)
                transactionDao.insertTransactionsReplace(payload.transactions)
                loanDao?.insertAllPaymentsReplace(payload.loanPayments)
                transactionDao.insertSplits(payload.splits)
                transactionDao.insertTagCrossRefs(payload.transactionTags)
                receiptLineItemDao?.insertAllReplace(payload.receiptLineItems)
                dailyCheckInDao.insertAllReplace(payload.dailyCheckIns)
                autoLogRuleDao?.insertAllReplace(payload.autoLogRules)
                pendingCaptureDao?.insertAllReplace(payload.pendingCaptures)
                investmentHoldingDao?.insertAllReplace(payload.investmentHoldings)
                groupDao?.insertAllGroupsReplace(payload.expenseGroups)
                groupDao?.insertAllMembersReplace(payload.groupMembers)
                groupDao?.insertAllSplitsReplace(payload.groupExpenseSplits)
            }

            if (payload.accounts.isEmpty() || payload.categories.isEmpty()) {
                ensureSeeded()
            }

            BackupRestoreStats(
                accountsRestored = payload.accounts.size,
                categoriesRestored = payload.categories.size,
                transactionsRestored = payload.transactions.size,
                budgetsRestored = payload.budgets.size,
                recurringRulesRestored = payload.recurringRules.size,
                savingsGoalsRestored = payload.savingsGoals.size,
                loansRestored = payload.loans.size,
                receiptLineItemsRestored = payload.receiptLineItems.size,
                autoLogRulesRestored = payload.autoLogRules.size,
                groupsRestored = payload.expenseGroups.size,
                investmentHoldingsRestored = payload.investmentHoldings.size,
            )
        }
        if (result.isSuccess) {
            onWidgetRefresh()
        }
        return result
    }

    /**
     * Decrypts an encrypted `.enc.json` backup envelope on [Dispatchers.Default] and validates
     * its JSON payload before entering [restoreBackupJson]. Wrong password or corrupted envelopes
     * fail cleanly without touching any existing Room data.
     */
    suspend fun restoreEncryptedBackupJson(
        envelopeJson: String,
        password: String,
    ): Result<BackupRestoreStats> {
        val decrypted = runCatching {
            withContext(Dispatchers.Default) {
                EncryptedBackupCodec.decrypt(envelopeJson, password)
            }
        }
        return decrypted.fold(
            onSuccess = { plainJson -> restoreBackupJson(plainJson) },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun writeJsonToUri(context: Context, uri: Uri): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val content = exportBackupJson()
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open output stream")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(content) }
        }
    }

    suspend fun writeEncryptedJsonToUri(
        context: Context,
        uri: Uri,
        password: String,
    ): Result<Unit> = runCatching {
        val plainJson = exportBackupJson()
        val encryptedEnvelope = withContext(Dispatchers.Default) {
            EncryptedBackupCodec.encrypt(plainJson = plainJson, password = password)
        }
        withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open output stream")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(encryptedEnvelope) }
        }
    }

    suspend fun inspectBackupUri(context: Context, uri: Uri): Result<BackupFileInspection> = runCatching {
        val rawText = withContext(Dispatchers.IO) {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to read selected backup file")
            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        val kind = if (EncryptedBackupCodec.isEncryptedEnvelope(rawText)) {
            BackupFileKind.ENCRYPTED_V1
        } else {
            // Validate plain JSON upfront so garbage files fail cleanly before confirmation
            parseAndValidatePayload(rawText)
            BackupFileKind.PLAIN_JSON
        }
        BackupFileInspection(kind = kind, rawText = rawText)
    }

    suspend fun readAndRestoreJsonFromUri(context: Context, uri: Uri): Result<BackupRestoreStats> {
        val raw = runCatching {
            withContext(Dispatchers.IO) {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: error("Unable to read selected backup file")
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        }
        return raw.fold(
            onSuccess = { restoreBackupJson(it) },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun exportCsvToUri(
        context: Context,
        uri: Uri,
        transactions: List<TransactionWithDetails>? = null,
    ): Result<Int> = runCatching {
        withContext(Dispatchers.IO) {
            val rows = transactions ?: transactionDao.getAllTransactionsWithDetailsSync()
            val accountsById = accountDao.getAllAccountsSync().associateBy { it.id }
            val categoriesById = categoryDao.getAllCategoriesSync().associateBy { it.id }
            val csv = UTF8_BOM + buildCsv(rows, accountsById, categoriesById)
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open output stream")
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(csv) }
            rows.size
        }
    }

    suspend fun createShareCsvIntent(
        context: Context,
        transactions: List<TransactionWithDetails>? = null,
    ): Result<Intent> = runCatching {
        withContext(Dispatchers.IO) {
            val rows = transactions ?: transactionDao.getAllTransactionsWithDetailsSync()
            val accountsById = accountDao.getAllAccountsSync().associateBy { it.id }
            val categoriesById = categoryDao.getAllCategoriesSync().associateBy { it.id }
            val csv = UTF8_BOM + buildCsv(rows, accountsById, categoriesById)
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, defaultCsvFileName())
            file.writeText(csv, Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "THB Finance CSV Export")
                clipData = ClipData.newRawUri("THB Finance CSV", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(send, "Share CSV").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    suspend fun loadImportSourceFromUri(
        context: Context,
        uri: Uri,
    ): Result<CsvImportSource> = runCatching {
        withContext(Dispatchers.IO) {
            val fileName = resolveDisplayName(context, uri)
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open selected import file")
            val rawBytes = stream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0L
                val maxReadBytes = YnabImporter.MAX_TOTAL_UNCOMPRESSED_BYTES + 1L
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read.toLong()
                    if (total >= maxReadBytes) {
                        error("Selected file exceeds ${YnabImporter.MAX_TOTAL_UNCOMPRESSED_BYTES / (1024L * 1024L)} MB safety limit.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }

            if (YnabImporter.isZip(rawBytes, fileName)) {
                val candidates = YnabImporter.extractCsvCandidates(ByteArrayInputStream(rawBytes))
                if (candidates.isEmpty()) {
                    error("No .csv files were found inside this ZIP archive.")
                }
                val defaultIdx = YnabImporter.selectDefaultCandidateIndex(candidates).coerceAtLeast(0)
                val selected = candidates[defaultIdx]
                CsvImportSource(
                    sourceName = fileName ?: selected.displayName,
                    isZipArchive = true,
                    candidates = candidates,
                    selectedCandidateIndex = defaultIdx,
                    preview = parseCsvPreview(selected.content),
                )
            } else {
                val text = rawBytes.toString(Charsets.UTF_8).removePrefix(UTF8_BOM)
                val label = fileName ?: "import.csv"
                val candidate = YnabCsvCandidate(
                    entryName = label,
                    displayName = label,
                    content = text,
                    uncompressedBytes = rawBytes.size.toLong(),
                )
                CsvImportSource(
                    sourceName = label,
                    isZipArchive = false,
                    candidates = listOf(candidate),
                    selectedCandidateIndex = 0,
                    preview = parseCsvPreview(text),
                )
            }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment
    }

    suspend fun importMappedCsv(
        preview: CsvPreview,
        mapping: CsvColumnMapping,
        skipDuplicates: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Result<Int> {
        val result = runCatching {
            ensureSeeded()
            var imported = 0
            runInTransaction {
                val accounts = accountDao.getAllAccountsSync().toMutableList()
                val categories = categoryDao.getAllCategoriesSync().toMutableList()
                val tags = tagDao.getAllTagsSync().toMutableList()
                val existingDupKeys = if (skipDuplicates) {
                    CsvImportPresets.buildExistingDuplicateKeys(
                        transactionDao.getAllTransactionsWithDetailsSync(),
                        zoneId,
                    )
                } else {
                    emptySet()
                }
                val defaultAccount = accounts.firstOrNull { !it.isArchived }
                    ?: error("No account available for CSV import")

                suspend fun resolveOrCreateAccount(name: String, currency: String?): AccountEntity {
                    val clean = name.trim()
                    if (clean.isEmpty()) return defaultAccount
                    return accounts.firstOrNull { it.name.equals(clean, ignoreCase = true) }
                        ?: run {
                            val newAcc = AccountEntity(
                                name = clean,
                                type = AccountType.BANK,
                                openingBalanceMinor = 0L,
                                currencyCode = currency ?: "THB",
                                colorHex = "#0284C7",
                                iconName = "bank",
                                sortOrder = accounts.size,
                            )
                            val id = accountDao.insert(newAcc)
                            newAcc.copy(id = id).also { accounts.add(it) }
                        }
                }

                suspend fun resolveOrCreateCategory(
                    catName: String,
                    desiredCatType: CategoryType,
                ): CategoryEntity {
                    val clean = catName.trim()
                    return if (clean.isNotEmpty()) {
                        categories.firstOrNull {
                            it.parentCategoryId == null &&
                                it.type == desiredCatType &&
                                it.name.equals(clean, ignoreCase = true)
                        } ?: run {
                            val newCat = CategoryEntity(
                                name = clean,
                                type = desiredCatType,
                                parentCategoryId = null,
                                iconName = if (desiredCatType == CategoryType.INCOME) "salary" else "other",
                                colorHex = "#0F766E",
                                sortOrder = categories.count { it.type == desiredCatType && it.parentCategoryId == null },
                            )
                            val id = categoryDao.insert(newCat)
                            newCat.copy(id = id).also { categories.add(it) }
                        }
                    } else {
                        val fallbackId = if (desiredCatType == CategoryType.INCOME) {
                            SeedDefaults.OTHER_INCOME_CATEGORY_ID
                        } else {
                            SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                        }
                        categories.firstOrNull { it.id == fallbackId } ?: categories.first { it.type == desiredCatType }
                    }
                }

                suspend fun resolveOrCreateSubCategory(
                    parent: CategoryEntity,
                    subCatName: String,
                    desiredCatType: CategoryType,
                ): CategoryEntity? {
                    val clean = subCatName.trim()
                    if (clean.isEmpty()) return null
                    return categories.firstOrNull {
                        it.parentCategoryId == parent.id &&
                            it.name.equals(clean, ignoreCase = true)
                    } ?: run {
                        val newSub = CategoryEntity(
                            name = clean,
                            type = desiredCatType,
                            parentCategoryId = parent.id,
                            iconName = parent.iconName,
                            colorHex = parent.colorHex,
                            sortOrder = categories.count { it.parentCategoryId == parent.id },
                        )
                        val id = categoryDao.insert(newSub)
                        newSub.copy(id = id).also { categories.add(it) }
                    }
                }

                suspend fun attachTags(insertedTxId: Long, rawTags: String) {
                    if (rawTags.isBlank()) return
                    val tagNames = rawTags.split(',', ';')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .distinctBy { it.lowercase() }
                    val refs = mutableListOf<TransactionTagCrossRef>()
                    for (tagName in tagNames) {
                        val tag = tags.firstOrNull { it.name.equals(tagName, ignoreCase = true) }
                            ?: run {
                                val newTag = TagEntity(name = tagName, colorHex = "#0F766E")
                                val id = tagDao.insert(newTag)
                                val resolved = if (id > 0L) newTag.copy(id = id) else (tagDao.findByName(tagName) ?: newTag)
                                resolved.also { tags.add(it) }
                            }
                        if (tag.id > 0L) {
                            refs.add(TransactionTagCrossRef(transactionId = insertedTxId, tagId = tag.id))
                        }
                    }
                    if (refs.isNotEmpty()) {
                        transactionDao.insertTagCrossRefs(refs)
                    }
                }

                if (mapping.preset == CsvImportPreset.YNAB || YnabImporter.usesOutflowInflowColumns(mapping)) {
                    val ynab = YnabImporter.buildYnabRows(preview, mapping, zoneId)
                    for (r in ynab.rows) {
                        if (skipDuplicates && (r.localDate to r.amountMinor) in existingDupKeys) {
                            continue
                        }
                        val account = resolveOrCreateAccount(r.accountName, r.currencyCode)
                        val toAccount = if (r.type == TransactionType.TRANSFER && !r.transferToAccountName.isNullOrBlank()) {
                            resolveOrCreateAccount(r.transferToAccountName, r.currencyCode)
                        } else {
                            null
                        }
                        val desiredCatType = if (r.type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                        val category = if (r.type == TransactionType.TRANSFER) {
                            null
                        } else {
                            resolveOrCreateCategory(r.categoryName.orEmpty(), desiredCatType)
                        }
                        val subCategory = if (category != null && !r.subCategoryName.isNullOrBlank() && r.type != TransactionType.TRANSFER) {
                            resolveOrCreateSubCategory(category, r.subCategoryName, desiredCatType)
                        } else {
                            null
                        }

                        val insertedTxId = transactionDao.insertTransaction(
                            TransactionEntity(
                                type = r.type,
                                amountMinor = r.amountMinor,
                                accountId = account.id,
                                toAccountId = toAccount?.id?.takeIf { it != account.id },
                                categoryId = if (r.type == TransactionType.REFUND || r.type == TransactionType.TRANSFER) null else category?.id,
                                subCategoryId = if (r.type == TransactionType.REFUND || r.type == TransactionType.TRANSFER) null else subCategory?.id,
                                refundForCategoryId = if (r.type == TransactionType.REFUND) category?.id else null,
                                payeeName = r.payeeName,
                                note = r.note?.take(TransactionRepository.MAX_NOTE_LENGTH),
                                timestampMillis = r.timestampMillis,
                                hasTime = r.hasTime,
                                currencyCode = r.currencyCode ?: account.currencyCode,
                            ),
                        )
                        attachTags(insertedTxId, r.tagText.orEmpty())
                        imported += 1
                    }
                } else {
                    for (row in preview.rows) {
                        val rawAmount = row.getOrNull(mapping.amountIndex).orEmpty()
                        val parsedMinor = CsvImportPresets.parseCsvAmountMinor(rawAmount)
                            ?: continue
                        val rawType = mapping.typeIndex?.let { row.getOrNull(it) }?.trim()
                        val txType = CsvImportPresets.resolveTransactionType(
                            rawType = rawType,
                            signedAmountMinor = parsedMinor,
                            preset = mapping.preset,
                        )
                        val absMinor = kotlin.math.abs(parsedMinor)
                        if (absMinor == 0L) continue

                        val rawDate = row.getOrNull(mapping.dateIndex).orEmpty()
                        val timestampMillis = CsvImportPresets.parseFlexibleDate(rawDate, zoneId)
                            ?: System.currentTimeMillis()
                        if (skipDuplicates) {
                            val rowDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
                            if ((rowDate to absMinor) in existingDupKeys) continue
                        }

                        val rowCurrency = mapping.currencyIndex?.let { row.getOrNull(it) }?.trim()?.uppercase()
                            ?.takeIf { it.isNotEmpty() }

                        val accountName = mapping.accountIndex?.let { row.getOrNull(it) }?.trim().orEmpty()
                        val account = resolveOrCreateAccount(accountName, rowCurrency)

                        val catName = mapping.categoryIndex?.let { row.getOrNull(it) }?.trim().orEmpty()
                        val desiredCatType = if (txType == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
                        val category = resolveOrCreateCategory(catName, desiredCatType)

                        val subCatName = mapping.subCategoryIndex?.let { row.getOrNull(it) }?.trim().orEmpty()
                        val subCategory = if (txType != TransactionType.TRANSFER) {
                            resolveOrCreateSubCategory(category, subCatName, desiredCatType)
                        } else {
                            null
                        }

                        val payee = mapping.payeeIndex?.let { row.getOrNull(it) }?.trim()?.takeIf { it.isNotEmpty() }
                        val note = mapping.noteIndex?.let { row.getOrNull(it) }?.trim()?.take(TransactionRepository.MAX_NOTE_LENGTH)
                            ?.takeIf { it.isNotEmpty() }

                        val insertedTxId = transactionDao.insertTransaction(
                            TransactionEntity(
                                type = txType,
                                amountMinor = absMinor,
                                accountId = account.id,
                                categoryId = if (txType == TransactionType.REFUND || txType == TransactionType.TRANSFER) null else category.id,
                                subCategoryId = if (txType == TransactionType.REFUND || txType == TransactionType.TRANSFER) null else subCategory?.id,
                                refundForCategoryId = if (txType == TransactionType.REFUND) category.id else null,
                                payeeName = payee,
                                note = note,
                                timestampMillis = timestampMillis,
                                hasTime = rawDate.contains(":"),
                                currencyCode = rowCurrency ?: account.currencyCode,
                            ),
                        )

                        val rawTags = mapping.tagIndex?.let { row.getOrNull(it) }.orEmpty()
                        attachTags(insertedTxId, rawTags)
                        imported += 1
                    }
                }
            }
            imported
        }
        if (result.isSuccess) onWidgetRefresh()
        return result
    }

    companion object {
        private const val UTF8_BOM = "\uFEFF"
        private const val CSV_HEADER =
            "id,date,time,type,amount,currency,account,category,subcategory,refund_for_category,payee,tags,note"
        private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

        fun defaultJsonFileName(date: LocalDate = LocalDate.now()): String =
            "thb_finance_backup_${date.format(dateFormatter)}.json"

        fun defaultEncryptedJsonFileName(date: LocalDate = LocalDate.now()): String =
            "thb_finance_backup_${date.format(dateFormatter)}.enc.json"

        fun defaultCsvFileName(date: LocalDate = LocalDate.now()): String =
            "thb_transactions_${date.format(dateFormatter)}.csv"

        fun buildCsv(
            transactions: List<TransactionWithDetails>,
            accountsById: Map<Long, AccountEntity>,
            categoriesById: Map<Long, CategoryEntity>,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): String {
            val sb = StringBuilder()
            sb.append(CSV_HEADER).append('\n')
            for (detail in transactions) {
                val tx = detail.transaction
                val zoned = Instant.ofEpochMilli(tx.timestampMillis).atZone(zoneId)
                val date = zoned.toLocalDate().format(dateFormatter)
                val time = if (tx.hasTime) zoned.toLocalTime().format(timeFormatter) else ""
                val amount = MoneyFormatter.minorToPlainDecimal(tx.amountMinor)
                val accountName = accountsById[tx.accountId]?.name.orEmpty()
                val categoryName = tx.categoryId?.let { categoriesById[it]?.name }.orEmpty()
                val subCategoryName = tx.subCategoryId?.let { categoriesById[it]?.name }.orEmpty()
                val refundCatName = tx.refundForCategoryId?.let { categoriesById[it]?.name }.orEmpty()
                val tagsText = detail.tags.joinToString(";") { it.name }

                sb.append(tx.id).append(',')
                    .append(escapeCsv(date)).append(',')
                    .append(escapeCsv(time)).append(',')
                    .append(escapeCsv(tx.type.name)).append(',')
                    .append(amount).append(',')
                    .append(escapeCsv(tx.currencyCode)).append(',')
                    .append(escapeCsv(accountName)).append(',')
                    .append(escapeCsv(categoryName)).append(',')
                    .append(escapeCsv(subCategoryName)).append(',')
                    .append(escapeCsv(refundCatName)).append(',')
                    .append(escapeCsv(tx.payeeName.orEmpty())).append(',')
                    .append(escapeCsv(tagsText)).append(',')
                    .append(escapeCsv(tx.note.orEmpty()))
                    .append('\n')
            }
            return sb.toString()
        }

        fun escapeCsv(value: String): String {
            val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            return if (needsQuotes) {
                "\"${value.replace("\"", "\"\"")}\""
            } else {
                value
            }
        }

        fun parseCsvPreview(rawCsv: String): CsvPreview {
            val stripped = rawCsv.removePrefix(UTF8_BOM)
            val records = parseRfc4180(stripped)
            if (records.isEmpty()) return CsvPreview(emptyList(), emptyList())
            return CsvPreview(
                headers = records.first(),
                rows = records.drop(1).filter { row -> row.any { it.isNotBlank() } },
            )
        }

        private fun parseRfc4180(input: String): List<List<String>> {
            val rows = mutableListOf<List<String>>()
            val row = mutableListOf<String>()
            val field = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < input.length) {
                val c = input[i]
                when {
                    inQuotes -> {
                        if (c == '"') {
                            if (i + 1 < input.length && input[i + 1] == '"') {
                                field.append('"')
                                i++
                            } else {
                                inQuotes = false
                            }
                        } else {
                            field.append(c)
                        }
                    }
                    c == '"' -> inQuotes = true
                    c == ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }
                    c == '\r' -> {
                        if (i + 1 < input.length && input[i + 1] == '\n') i++
                        row.add(field.toString())
                        field.setLength(0)
                        rows.add(row.toList())
                        row.clear()
                    }
                    c == '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        rows.add(row.toList())
                        row.clear()
                    }
                    else -> field.append(c)
                }
                i++
            }
            if (field.isNotEmpty() || row.isNotEmpty()) {
                row.add(field.toString())
                rows.add(row.toList())
            }
            return rows
        }

        private fun parseFlexibleDate(raw: String, zoneId: ZoneId): Long? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val dateTimeFormats = listOf(
                DateTimeFormatter.ISO_LOCAL_DATE_TIME,
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US),
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US),
            )
            for (fmt in dateTimeFormats) {
                runCatching {
                    return LocalDateTime.parse(trimmed, fmt).atZone(zoneId).toInstant().toEpochMilli()
                }
            }
            val dateFormats = listOf(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US),
                DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US),
                DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US),
            )
            for (fmt in dateFormats) {
                runCatching {
                    return LocalDate.parse(trimmed, fmt).atStartOfDay(zoneId).toInstant().toEpochMilli()
                }
            }
            return null
        }
    }
}
