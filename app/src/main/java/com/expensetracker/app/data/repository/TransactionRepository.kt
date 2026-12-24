package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.ReceiptLineItemDao
import com.expensetracker.app.data.local.dao.TagDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.ReceiptLineItemEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.UserPreferencesRepository
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.ReportCalculator
import com.expensetracker.app.ui.theme.CategoryVisuals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

data class SplitDraft(
    val categoryId: Long,
    val subCategoryId: Long? = null,
    val amountMinor: Long,
    val isRefund: Boolean = false,
    val note: String? = null,
)

data class ReceiptLineDraft(
    val itemName: String,
    val quantity: Double = 1.0,
    val unitPriceMinor: Long,
    val totalMinor: Long,
)

data class SmartSuggestion(
    val key: String,
    val label: String,
    val type: TransactionType,
    val amountMinor: Long,
    val accountId: Long,
    val categoryId: Long?,
    val subCategoryId: Long?,
    val payeeName: String?,
    val note: String?,
    val frequency: Int,
)

data class WidgetSpendSummary(
    val todayNetExpenseMinor: Long,
    val monthNetExpenseMinor: Long,
)

class TransactionRepository(
    private val transactionDao: TransactionDao,
    private val tagDao: TagDao,
    private val streakRepository: StreakRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val receiptLineItemDao: ReceiptLineItemDao? = null,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onWidgetRefresh: suspend () -> Unit = {},
    private val onPostSaveAlertCheck: suspend () -> Unit = {},
    private val onCleanupReceiptFile: suspend (String) -> Unit = {},
) {
    fun observeAllTransactionsWithDetails(): Flow<List<TransactionWithDetails>> =
        transactionDao.observeAllTransactionsWithDetails()

    fun observeTransactionsBetween(
        startInclusive: Long,
        endExclusive: Long,
    ): Flow<List<TransactionWithDetails>> =
        transactionDao.observeTransactionsWithDetailsBetween(startInclusive, endExclusive)

    fun observeAllTags(): Flow<List<TagEntity>> = tagDao.observeAllTags()

    fun observeRecentPayees(): Flow<List<String>> = transactionDao.observeRecentPayees()

    fun observeSmartSuggestions(type: TransactionType): Flow<List<SmartSuggestion>> =
        transactionDao.observeAllTransactionsWithDetails().map { items ->
            items
                .asSequence()
                .map { it.transaction }
                .filter { it.type == type && !it.isSplit }
                .groupBy { tx ->
                    listOf(
                        tx.categoryId?.toString().orEmpty(),
                        tx.subCategoryId?.toString().orEmpty(),
                        tx.payeeName?.trim()?.lowercase().orEmpty(),
                        tx.note?.trim()?.lowercase().orEmpty(),
                        tx.amountMinor.toString(),
                    ).joinToString("|")
                }
                .map { (key, group) ->
                    val latest = group.maxByOrNull { it.timestampMillis } ?: group.first()
                    val label = latest.payeeName?.takeIf { it.isNotBlank() }
                        ?: latest.note?.takeIf { it.isNotBlank() }
                        ?: "Quick entry"
                    SmartSuggestion(
                        key = key,
                        label = label,
                        type = latest.type,
                        amountMinor = latest.amountMinor,
                        accountId = latest.accountId,
                        categoryId = latest.categoryId,
                        subCategoryId = latest.subCategoryId,
                        payeeName = latest.payeeName,
                        note = latest.note,
                        frequency = group.size,
                    )
                }
                .sortedByDescending { it.frequency }
                .take(8)
                .toList()
        }

    suspend fun getWidgetSpendSummarySync(
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WidgetSpendSummary {
        val today = PeriodWindowCalculator.compute(PeriodType.DAY, 0, clock = clock, zoneId = zoneId).range
        val month = PeriodWindowCalculator.compute(PeriodType.MONTH, 0, clock = clock, zoneId = zoneId).range
        val todayTx = transactionDao.getTransactionsWithDetailsBetweenSync(today.startInclusive, today.endExclusive)
        val monthTx = transactionDao.getTransactionsWithDetailsBetweenSync(month.startInclusive, month.endExclusive)
        return WidgetSpendSummary(
            todayNetExpenseMinor = ReportCalculator.computeCashFlow(todayTx).netExpenseMinor,
            monthNetExpenseMinor = ReportCalculator.computeCashFlow(monthTx).netExpenseMinor,
        )
    }

    suspend fun createTag(name: String, colorHex: String = "#0F766E"): Result<TagEntity> = runCatching {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Tag name cannot be empty" }
        val existing = tagDao.findByName(trimmed)
        if (existing != null) return@runCatching existing
        val entity = TagEntity(name = trimmed, colorHex = CategoryVisuals.normalizeColorHex(colorHex))
        val id = tagDao.insert(entity)
        if (id > 0L) entity.copy(id = id) else (tagDao.findByName(trimmed) ?: entity)
    }

    suspend fun saveTransaction(
        existingId: Long = 0L,
        previousTimestampMillis: Long? = null,
        type: TransactionType,
        amountMinor: Long,
        accountId: Long,
        toAccountId: Long? = null,
        categoryId: Long?,
        subCategoryId: Long?,
        refundForCategoryId: Long?,
        payeeName: String?,
        note: String?,
        timestampMillis: Long,
        hasTime: Boolean,
        currencyCode: String = "THB",
        isSplit: Boolean = false,
        splits: List<SplitDraft> = emptyList(),
        tagIds: List<Long> = emptyList(),
        transferFeeMinor: Long = 0L,
        fromAccountName: String? = null,
        toAccountName: String? = null,
        originalCurrencyCode: String? = null,
        originalAmountMinor: Long? = null,
        exchangeRate: Double? = null,
        tripId: Long? = null,
        receiptImagePath: String? = null,
        receiptLineItems: List<ReceiptLineDraft> = emptyList(),
    ): Result<Long> {
        val result = runCatching {
            require(amountMinor > 0L) { "Amount must be greater than zero" }
            val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
            require((cleanNote?.length ?: 0) <= MAX_NOTE_LENGTH) {
                "Note cannot exceed $MAX_NOTE_LENGTH characters"
            }
            val cleanPayee = payeeName?.trim()?.takeIf { it.isNotEmpty() }

            if (type == TransactionType.TRANSFER) {
                require(toAccountId != null && toAccountId != accountId) {
                    "Choose a different destination account for a transfer"
                }
                require(transferFeeMinor >= 0L) { "Transfer fee cannot be negative" }
            }
            if (isSplit) {
                require(type == TransactionType.EXPENSE) { "Splits are only supported on Expenses" }
                require(splits.isNotEmpty()) { "Add at least one split row" }
                require(splits.all { it.amountMinor > 0L }) { "Split amounts must be greater than zero" }
                val effectiveSum = splits.sumOf { if (it.isRefund) -it.amountMinor else it.amountMinor }
                require(effectiveSum == amountMinor) {
                    "Split amounts must equal the transaction total"
                }
            }
            if (type == TransactionType.REFUND) {
                require((refundForCategoryId ?: categoryId) != null) {
                    "Choose the Expense category this refund deducts from"
                }
            }

            val cleanReceiptPath = receiptImagePath?.trim()?.takeIf { it.isNotEmpty() }
            val previousReceiptPath = if (existingId > 0L) {
                transactionDao.getByIdSync(existingId)?.receiptImagePath
            } else {
                null
            }

            val cleanOrigCur = originalCurrencyCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && !it.equals(currencyCode, ignoreCase = true) }
            val txEntity = TransactionEntity(
                id = existingId,
                type = type,
                amountMinor = amountMinor,
                accountId = accountId,
                toAccountId = if (type == TransactionType.TRANSFER) toAccountId else null,
                categoryId = if (isSplit || type == TransactionType.REFUND || type == TransactionType.TRANSFER) null else categoryId,
                subCategoryId = if (isSplit || type == TransactionType.TRANSFER) null else subCategoryId,
                refundForCategoryId = if (type == TransactionType.REFUND) {
                    refundForCategoryId ?: categoryId ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                } else {
                    null
                },
                payeeName = cleanPayee,
                note = cleanNote,
                timestampMillis = timestampMillis,
                hasTime = hasTime,
                currencyCode = currencyCode,
                originalCurrencyCode = cleanOrigCur,
                originalAmountMinor = if (cleanOrigCur != null) originalAmountMinor else null,
                exchangeRate = if (cleanOrigCur != null) exchangeRate else null,
                tripId = tripId,
                receiptImagePath = cleanReceiptPath,
                isSplit = isSplit && type == TransactionType.EXPENSE,
            )

            var savedId = existingId
            runInTransaction {
                if (existingId > 0L) {
                    transactionDao.updateTransaction(txEntity)
                    transactionDao.deleteSplitsForTransaction(existingId)
                    transactionDao.deleteTagCrossRefsForTransaction(existingId)
                    receiptLineItemDao?.deleteForTransaction(existingId)
                } else {
                    savedId = transactionDao.insertTransaction(txEntity)
                }
                if (isSplit && type == TransactionType.EXPENSE && splits.isNotEmpty()) {
                    transactionDao.insertSplits(
                        splits.map { draft ->
                            TransactionSplitEntity(
                                transactionId = savedId,
                                categoryId = draft.categoryId,
                                subCategoryId = draft.subCategoryId,
                                amountMinor = draft.amountMinor,
                                isRefund = draft.isRefund,
                                note = draft.note?.trim()?.takeIf { it.isNotEmpty() },
                            )
                        },
                    )
                }
                if (tagIds.isNotEmpty()) {
                    transactionDao.insertTagCrossRefs(
                        tagIds.distinct().map { tagId ->
                            TransactionTagCrossRef(transactionId = savedId, tagId = tagId)
                        },
                    )
                }
                val validLineItems = receiptLineItems.filter { it.itemName.isNotBlank() && it.totalMinor >= 0L }
                if (validLineItems.isNotEmpty()) {
                    receiptLineItemDao?.insertAllReplace(
                        validLineItems.map { item ->
                            ReceiptLineItemEntity(
                                transactionId = savedId,
                                itemName = item.itemName.trim(),
                                quantity = item.quantity.coerceAtLeast(0.01),
                                unitPriceMinor = item.unitPriceMinor.coerceAtLeast(0L),
                                totalMinor = item.totalMinor.coerceAtLeast(0L),
                            )
                        },
                    )
                }
                // Optional companion transfer fee EXPENSE on new transfers, clearly tagged and excluded from streak double-count.
                if (existingId == 0L && type == TransactionType.TRANSFER && transferFeeMinor > 0L) {
                    val feeLabel = buildTransferFeeNote(fromAccountName, toAccountName, cleanNote)
                    transactionDao.insertTransaction(
                        TransactionEntity(
                            type = TransactionType.EXPENSE,
                            amountMinor = transferFeeMinor,
                            accountId = accountId,
                            categoryId = SeedDefaults.BILLS_CATEGORY_ID,
                            payeeName = "Transfer Fee",
                            note = feeLabel,
                            timestampMillis = timestampMillis,
                            hasTime = hasTime,
                            currencyCode = currencyCode,
                        ),
                    )
                }
            }

            if (previousReceiptPath != null && previousReceiptPath != cleanReceiptPath) {
                onCleanupReceiptFile(previousReceiptPath)
            }

            val zoneId = ZoneId.systemDefault()
            val newDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
            streakRepository.syncCountForDate(newDate, zoneId)
            if (previousTimestampMillis != null) {
                val oldDate = Instant.ofEpochMilli(previousTimestampMillis).atZone(zoneId).toLocalDate()
                if (oldDate != newDate) {
                    streakRepository.syncCountForDate(oldDate, zoneId)
                }
            }
            preferencesRepository.setLastUsedAccountId(accountId)
            savedId
        }
        if (result.isSuccess) {
            onWidgetRefresh()
            if (type == TransactionType.EXPENSE || type == TransactionType.REFUND || transferFeeMinor > 0L) {
                onPostSaveAlertCheck()
            }
        }
        return result
    }

    suspend fun deleteTransaction(detail: TransactionWithDetails, deleteReceiptFile: Boolean = true) {
        val tx = detail.transaction
        runInTransaction {
            transactionDao.deleteTransaction(tx)
        }
        if (deleteReceiptFile && !tx.receiptImagePath.isNullOrBlank()) {
            onCleanupReceiptFile(tx.receiptImagePath)
        }
        val zoneId = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(tx.timestampMillis).atZone(zoneId).toLocalDate()
        streakRepository.syncCountForDate(date, zoneId)
        onWidgetRefresh()
    }

    suspend fun restoreTransaction(detail: TransactionWithDetails) {
        val tx = detail.transaction
        runInTransaction {
            val id = transactionDao.insertTransaction(tx)
            if (detail.splits.isNotEmpty()) {
                transactionDao.insertSplits(detail.splits.map { it.copy(id = 0L, transactionId = id) })
            }
            if (detail.tags.isNotEmpty()) {
                transactionDao.insertTagCrossRefs(detail.tags.map { TransactionTagCrossRef(id, it.id) })
            }
            if (detail.receiptLineItems.isNotEmpty()) {
                receiptLineItemDao?.insertAllReplace(detail.receiptLineItems.map { it.copy(id = 0L, transactionId = id) })
            }
        }
        val zoneId = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(tx.timestampMillis).atZone(zoneId).toLocalDate()
        streakRepository.syncCountForDate(date, zoneId)
        onWidgetRefresh()
    }

    companion object {
        const val MAX_NOTE_LENGTH = 500
        const val TRANSFER_FEE_PREFIX = "Transfer fee:"

        fun buildTransferFeeNote(
            fromAccountName: String?,
            toAccountName: String?,
            extraNote: String?,
        ): String {
            val from = fromAccountName?.trim().takeIf { !it.isNullOrBlank() } ?: "Account"
            val to = toAccountName?.trim().takeIf { !it.isNullOrBlank() } ?: "Account"
            val base = "$TRANSFER_FEE_PREFIX $from -> $to"
            val full = if (!extraNote.isNullOrBlank()) "$base · $extraNote" else base
            return full.take(MAX_NOTE_LENGTH)
        }
    }
}
