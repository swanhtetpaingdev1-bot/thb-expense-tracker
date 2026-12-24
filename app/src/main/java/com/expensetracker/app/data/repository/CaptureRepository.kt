package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.AutoLogRuleDao
import com.expensetracker.app.data.local.dao.PendingCaptureDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.entity.CaptureStatus
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.preferences.UserPreferencesRepository
import com.expensetracker.app.domain.capture.AutoLogDecision
import com.expensetracker.app.domain.capture.CaptureParser
import com.expensetracker.app.domain.capture.DuplicateDetector
import com.expensetracker.app.domain.capture.PaymentMessageParser
import com.expensetracker.app.domain.capture.ReceiptOcrResult
import kotlinx.coroutines.flow.Flow
import java.time.ZoneId

sealed class CaptureIngestResult {
    data object IgnoredUnparseable : CaptureIngestResult()
    data object IgnoredDuplicateNotification : CaptureIngestResult()
    data class SkippedByRule(val pattern: String) : CaptureIngestResult()
    data class AutoLogged(val transactionId: Long, val amountMinor: Long, val merchant: String?) : CaptureIngestResult()
    data class Queued(val captureId: Long, val isPossibleDuplicate: Boolean) : CaptureIngestResult()
}

class CaptureRepository(
    private val pendingCaptureDao: PendingCaptureDao,
    private val autoLogRuleDao: AutoLogRuleDao,
    private val transactionDao: TransactionDao,
    private val transactionRepository: TransactionRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val parser: CaptureParser = PaymentMessageParser,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onCleanupReceiptFile: suspend (String) -> Unit = {},
) {
    fun observePendingCaptures(): Flow<List<PendingCaptureEntity>> =
        pendingCaptureDao.observePending()

    fun observeAutoLogRules(): Flow<List<AutoLogRuleEntity>> =
        autoLogRuleDao.observeAll()

    suspend fun ingestText(
        rawText: String,
        source: CaptureSource,
        sourcePackage: String? = null,
        receiptImagePath: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CaptureIngestResult {
        val prefs = preferencesRepository.current()
        val parsed = parser.parse(
            rawText = rawText,
            sourcePackage = sourcePackage,
            nowMillis = nowMillis,
            defaultCurrencyCode = prefs.currencyCode,
            zoneId = zoneId,
        ) ?: return CaptureIngestResult.IgnoredUnparseable

        if (source == CaptureSource.NOTIFICATION) {
            val recent = pendingCaptureDao.findRecentByFingerprint(
                fingerprintHash = parsed.fingerprintHash,
                sinceMillis = nowMillis - 15L * 60_000L,
            )
            if (recent != null) {
                return CaptureIngestResult.IgnoredDuplicateNotification
            }
        }

        val existingTxs = transactionDao.getAllTransactionsSync()
        val duplicateTxId = DuplicateDetector.findDuplicateTransactionId(
            parsed = parsed,
            existingTransactions = existingTxs,
            windowMinutes = prefs.duplicateWindowMinutes,
            zoneId = zoneId,
        )
        val rules = autoLogRuleDao.getEnabledSync()
        val decision = DuplicateDetector.evaluateAutoLogRule(
            parsed = parsed,
            rawText = rawText,
            sourcePackage = sourcePackage,
            rules = rules,
            duplicateOfTransactionId = duplicateTxId,
        )

        val historicalMatch = parsed.merchantName?.let { merchant ->
            existingTxs
                .asSequence()
                .filter { it.payeeName.equals(merchant, ignoreCase = true) && it.type == parsed.detectedType }
                .maxByOrNull { it.timestampMillis }
        }

        return when (decision) {
            is AutoLogDecision.Skip -> CaptureIngestResult.SkippedByRule(decision.rule.merchantPattern)

            is AutoLogDecision.AutoLogNow -> {
                if (source == CaptureSource.NOTIFICATION) {
                    val accountId = decision.rule.defaultAccountId
                        ?: historicalMatch?.accountId
                        ?: prefs.lastUsedAccountId
                    val categoryId = decision.rule.defaultCategoryId
                        ?: historicalMatch?.categoryId
                        ?: defaultCategoryFor(parsed.detectedType)
                    val subCatId = decision.rule.defaultSubCategoryId ?: historicalMatch?.subCategoryId
                    val saveRes = transactionRepository.saveTransaction(
                        type = parsed.detectedType,
                        amountMinor = parsed.amountMinor,
                        accountId = accountId,
                        categoryId = if (parsed.detectedType == TransactionType.REFUND) null else categoryId,
                        subCategoryId = subCatId,
                        refundForCategoryId = if (parsed.detectedType == TransactionType.REFUND) categoryId else null,
                        payeeName = parsed.merchantName,
                        note = "Auto-logged from notification",
                        timestampMillis = parsed.timestampMillis,
                        hasTime = true,
                        currencyCode = prefs.currencyCode,
                        receiptImagePath = receiptImagePath,
                    )
                    val txId = saveRes.getOrNull()
                    if (txId != null) {
                        pendingCaptureDao.insert(
                            PendingCaptureEntity(
                                source = source,
                                sourcePackage = sourcePackage,
                                rawText = rawText.take(1000),
                                detectedType = parsed.detectedType,
                                amountMinor = parsed.amountMinor,
                                currencyCode = parsed.currencyCode,
                                merchantName = parsed.merchantName,
                                suggestedCategoryId = categoryId,
                                suggestedAccountId = accountId,
                                timestampMillis = parsed.timestampMillis,
                                receiptImagePath = receiptImagePath,
                                duplicateOfTransactionId = null,
                                fingerprintHash = parsed.fingerprintHash,
                                status = CaptureStatus.APPROVED,
                            ),
                        )
                        CaptureIngestResult.AutoLogged(txId, parsed.amountMinor, parsed.merchantName)
                    } else {
                        queuePending(
                            source = source,
                            sourcePackage = sourcePackage,
                            rawText = rawText,
                            parsed = parsed,
                            suggestedCategoryId = categoryId,
                            suggestedAccountId = accountId,
                            receiptImagePath = receiptImagePath,
                            duplicateTxId = duplicateTxId,
                        )
                    }
                } else {
                    queuePending(
                        source = source,
                        sourcePackage = sourcePackage,
                        rawText = rawText,
                        parsed = parsed,
                        suggestedCategoryId = decision.rule.defaultCategoryId ?: historicalMatch?.categoryId ?: defaultCategoryFor(parsed.detectedType),
                        suggestedAccountId = decision.rule.defaultAccountId ?: historicalMatch?.accountId ?: prefs.lastUsedAccountId,
                        receiptImagePath = receiptImagePath,
                        duplicateTxId = duplicateTxId,
                    )
                }
            }

            is AutoLogDecision.QueueForReview -> {
                val matchedRule = decision.matchedRule
                queuePending(
                    source = source,
                    sourcePackage = sourcePackage,
                    rawText = rawText,
                    parsed = parsed,
                    suggestedCategoryId = matchedRule?.defaultCategoryId ?: historicalMatch?.categoryId ?: defaultCategoryFor(parsed.detectedType),
                    suggestedAccountId = matchedRule?.defaultAccountId ?: historicalMatch?.accountId ?: prefs.lastUsedAccountId,
                    receiptImagePath = receiptImagePath,
                    duplicateTxId = duplicateTxId,
                )
            }
        }
    }

    suspend fun queueReceiptCapture(
        receiptImagePath: String,
        ocrResult: ReceiptOcrResult?,
        source: CaptureSource = CaptureSource.RECEIPT,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val prefs = preferencesRepository.current()
        val amountMinor = ocrResult?.totalMinor ?: 0L
        val merchant = ocrResult?.merchantName
        val ts = ocrResult?.timestampMillis ?: nowMillis
        val existingTxs = transactionDao.getAllTransactionsSync()
        val dupId = if (amountMinor > 0L) {
            val synthetic = com.expensetracker.app.domain.capture.ParsedPaymentMessage(
                detectedType = TransactionType.EXPENSE,
                amountMinor = amountMinor,
                currencyCode = prefs.currencyCode,
                merchantName = merchant,
                timestampMillis = ts,
                confidence = com.expensetracker.app.domain.capture.CaptureConfidence.MEDIUM,
                fingerprintHash = PaymentMessageParser.computeFingerprint(ts, amountMinor, TransactionType.EXPENSE, merchant, zoneId),
            )
            DuplicateDetector.findDuplicateTransactionId(synthetic, existingTxs, prefs.duplicateWindowMinutes, zoneId)
        } else {
            null
        }
        val fp = PaymentMessageParser.computeFingerprint(ts, amountMinor, TransactionType.EXPENSE, merchant, zoneId)
        return pendingCaptureDao.insert(
            PendingCaptureEntity(
                source = source,
                sourcePackage = null,
                rawText = ocrResult?.rawText?.take(1500).orEmpty().ifBlank { "Receipt photo" },
                detectedType = TransactionType.EXPENSE,
                amountMinor = amountMinor,
                currencyCode = prefs.currencyCode,
                merchantName = merchant,
                suggestedCategoryId = SeedDefaults.FOOD_CATEGORY_ID,
                suggestedAccountId = prefs.lastUsedAccountId,
                timestampMillis = ts,
                receiptImagePath = receiptImagePath,
                duplicateOfTransactionId = dupId,
                fingerprintHash = fp,
                status = CaptureStatus.PENDING,
            ),
        )
    }

    suspend fun approveCapture(
        capture: PendingCaptureEntity,
        accountIdOverride: Long? = null,
        categoryIdOverride: Long? = null,
    ): Result<Long> {
        val prefs = preferencesRepository.current()
        if (capture.amountMinor <= 0L) {
            return Result.failure(IllegalArgumentException("Amount must be greater than 0 — tap Edit to enter amount"))
        }
        val accountId = accountIdOverride ?: capture.suggestedAccountId ?: prefs.lastUsedAccountId
        val catId = categoryIdOverride ?: capture.suggestedCategoryId ?: defaultCategoryFor(capture.detectedType)
        val saveRes = transactionRepository.saveTransaction(
            type = capture.detectedType,
            amountMinor = capture.amountMinor,
            accountId = accountId,
            categoryId = if (capture.detectedType == TransactionType.REFUND) null else catId,
            subCategoryId = null,
            refundForCategoryId = if (capture.detectedType == TransactionType.REFUND) catId else null,
            payeeName = capture.merchantName,
            note = "Captured (${capture.source.label})",
            timestampMillis = capture.timestampMillis,
            hasTime = true,
            currencyCode = prefs.currencyCode,
            receiptImagePath = capture.receiptImagePath,
        )
        if (saveRes.isSuccess) {
            pendingCaptureDao.updateStatus(capture.id, CaptureStatus.APPROVED)
        }
        return saveRes
    }

    suspend fun markCaptureApprovedAfterEdit(captureId: Long) {
        pendingCaptureDao.updateStatus(captureId, CaptureStatus.APPROVED)
    }

    suspend fun mergeCaptureAsDuplicate(capture: PendingCaptureEntity): Result<Unit> = runCatching {
        val dupId = capture.duplicateOfTransactionId
        if (dupId != null) {
            val existing = transactionDao.getByIdSync(dupId)
            if (existing != null) {
                val updatedReceipt = existing.receiptImagePath ?: capture.receiptImagePath
                val updatedPayee = existing.payeeName ?: capture.merchantName
                runInTransaction {
                    transactionDao.updateTransaction(
                        existing.copy(
                            receiptImagePath = updatedReceipt,
                            payeeName = updatedPayee,
                        ),
                    )
                    pendingCaptureDao.updateStatus(capture.id, CaptureStatus.MERGED)
                }
                return@runCatching
            }
        }
        pendingCaptureDao.updateStatus(capture.id, CaptureStatus.MERGED)
    }

    suspend fun ignoreCapture(capture: PendingCaptureEntity) {
        pendingCaptureDao.updateStatus(capture.id, CaptureStatus.IGNORED)
        if (!capture.receiptImagePath.isNullOrBlank()) {
            onCleanupReceiptFile(capture.receiptImagePath)
        }
    }

    suspend fun neverAutoLogMerchant(capture: PendingCaptureEntity): Result<AutoLogRuleEntity> = runCatching {
        val pattern = capture.merchantName?.trim()?.takeIf { it.isNotEmpty() }
            ?: capture.rawText.lines().firstOrNull()?.trim()?.take(30)
            ?: error("No merchant pattern available to skip")
        val rule = AutoLogRuleEntity(
            packageName = capture.sourcePackage,
            merchantPattern = pattern,
            action = AutoLogAction.SKIP,
            isEnabled = true,
        )
        var savedId = 0L
        runInTransaction {
            savedId = autoLogRuleDao.insert(rule)
            pendingCaptureDao.updateStatus(capture.id, CaptureStatus.IGNORED)
        }
        if (!capture.receiptImagePath.isNullOrBlank()) {
            onCleanupReceiptFile(capture.receiptImagePath)
        }
        rule.copy(id = savedId)
    }

    suspend fun saveAutoLogRule(
        existingId: Long = 0L,
        packageName: String?,
        merchantPattern: String,
        action: AutoLogAction,
        defaultCategoryId: Long?,
        defaultSubCategoryId: Long? = null,
        defaultAccountId: Long?,
        isEnabled: Boolean = true,
    ): Result<AutoLogRuleEntity> = runCatching {
        val cleanPattern = merchantPattern.trim()
        require(cleanPattern.isNotEmpty()) { "Enter a merchant keyword or * to match all alerts from this app" }
        val entity = AutoLogRuleEntity(
            id = existingId,
            packageName = packageName?.trim()?.takeIf { it.isNotEmpty() },
            merchantPattern = cleanPattern,
            action = action,
            defaultCategoryId = defaultCategoryId,
            defaultSubCategoryId = defaultSubCategoryId,
            defaultAccountId = defaultAccountId,
            isEnabled = isEnabled,
        )
        if (existingId > 0L) {
            autoLogRuleDao.update(entity)
            entity
        } else {
            val id = autoLogRuleDao.insert(entity)
            entity.copy(id = id)
        }
    }

    suspend fun toggleRuleEnabled(rule: AutoLogRuleEntity, enabled: Boolean) {
        autoLogRuleDao.update(rule.copy(isEnabled = enabled))
    }

    suspend fun deleteAutoLogRule(id: Long) {
        autoLogRuleDao.deleteById(id)
    }

    private suspend fun queuePending(
        source: CaptureSource,
        sourcePackage: String?,
        rawText: String,
        parsed: com.expensetracker.app.domain.capture.ParsedPaymentMessage,
        suggestedCategoryId: Long?,
        suggestedAccountId: Long?,
        receiptImagePath: String?,
        duplicateTxId: Long?,
    ): CaptureIngestResult.Queued {
        val id = pendingCaptureDao.insert(
            PendingCaptureEntity(
                source = source,
                sourcePackage = sourcePackage,
                rawText = rawText.take(1500),
                detectedType = parsed.detectedType,
                amountMinor = parsed.amountMinor,
                currencyCode = parsed.currencyCode,
                merchantName = parsed.merchantName,
                suggestedCategoryId = suggestedCategoryId,
                suggestedAccountId = suggestedAccountId,
                timestampMillis = parsed.timestampMillis,
                receiptImagePath = receiptImagePath,
                duplicateOfTransactionId = duplicateTxId,
                fingerprintHash = parsed.fingerprintHash,
                status = CaptureStatus.PENDING,
            ),
        )
        return CaptureIngestResult.Queued(id, duplicateTxId != null)
    }

    private fun defaultCategoryFor(type: TransactionType): Long = when (type) {
        TransactionType.INCOME -> SeedDefaults.OTHER_INCOME_CATEGORY_ID
        else -> SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
    }
}
