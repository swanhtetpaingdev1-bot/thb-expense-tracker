package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.AccountDao
import com.expensetracker.app.data.local.dao.CategoryDao
import com.expensetracker.app.data.local.dao.DailyCheckInDao
import com.expensetracker.app.data.local.dao.TagDao
import com.expensetracker.app.data.local.dao.TransactionDao
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.CsvColumnMapping
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class BackupAndCsvPortabilityTest {

    @Test
    fun backupJson_roundTripsAndRestoresInStrictFkOrder() = runBlocking {
        val trace = mutableListOf<String>()
        var inTx = false
        val fakeAccounts = RecordingAccountDao(trace)
        val fakeCategories = RecordingCategoryDao(trace)
        val fakeTags = RecordingTagDao(trace)
        val fakeTransactions = RecordingTransactionDao(trace)
        val fakeCheckIns = RecordingDailyCheckInDao(trace)

        fakeAccounts.items.addAll(SeedDefaults.defaultAccounts())
        fakeCategories.items.addAll(SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
        fakeTags.items.add(TagEntity(id = 7L, name = "trip", colorHex = "#0284C7"))
        fakeTransactions.txItems.add(
            TransactionEntity(
                id = 42L,
                type = TransactionType.EXPENSE,
                amountMinor = 12_550L,
                accountId = SeedDefaults.CASH_ACCOUNT_ID,
                categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                subCategoryId = 101L,
                payeeName = "Pad Thai Stall",
                note = "ข้าวผัด, spicy \"extra\"",
                isSplit = true,
            ),
        )
        fakeTransactions.splitItems.add(
            TransactionSplitEntity(id = 11L, transactionId = 42L, categoryId = SeedDefaults.FOOD_CATEGORY_ID, subCategoryId = 101L, amountMinor = 12_550L),
        )
        fakeTransactions.crossRefItems.add(TransactionTagCrossRef(transactionId = 42L, tagId = 7L))
        fakeCheckIns.items.add(DailyCheckInEntity(dateEpochDay = 20_810L, nothingSpent = false, loggedCount = 1))

        val repo = BackupRepository(
            accountDao = fakeAccounts,
            categoryDao = fakeCategories,
            tagDao = fakeTags,
            transactionDao = fakeTransactions,
            dailyCheckInDao = fakeCheckIns,
            runInTransaction = { block ->
                inTx = true
                trace.add("BEGIN_TX")
                try {
                    block()
                } finally {
                    trace.add("END_TX")
                    inTx = false
                }
            },
        )

        val json = repo.exportBackupJson()
        trace.clear()

        val result = repo.restoreBackupJson(json)
        assertTrue(result.isSuccess)
        val stats = result.getOrThrow()
        assertEquals(3, stats.accountsRestored)
        assertEquals(25, stats.categoriesRestored)
        assertEquals(1, stats.transactionsRestored)
        assertFalse(inTx)

        // Exact child-first delete and parent-first insert order inside transaction.
        assertEquals(
            listOf(
                "BEGIN_TX",
                "DEL_CROSS_REFS",
                "DEL_SPLITS",
                "DEL_TX",
                "DEL_TAGS",
                "DEL_CAT_CHILDREN",
                "DEL_CAT_PARENTS",
                "DEL_ACCOUNTS",
                "DEL_CHECKINS",
                "INS_ACCOUNTS",
                "INS_CAT_PARENTS",
                "INS_CAT_CHILDREN",
                "INS_TAGS",
                "INS_TX",
                "INS_SPLITS",
                "INS_CROSS_REFS",
                "INS_CHECKINS",
                "END_TX",
            ),
            trace,
        )
        assertEquals(42L, fakeTransactions.txItems.single().id)
        assertEquals("ข้าวผัด, spicy \"extra\"", fakeTransactions.txItems.single().note)
    }

    @Test
    fun csvExportAndMappedImport_useExactDecimalStringsAndThaiUtf8() = runBlocking {
        val zone = ZoneId.of("Asia/Bangkok")
        val ts = ZonedDateTime.of(2026, 12, 23, 12, 15, 0, 0, zone).toInstant().toEpochMilli()
        val accounts = SeedDefaults.defaultAccounts()
        val categories = SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories()
        val details = listOf(
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 1L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 12_550L,
                    accountId = SeedDefaults.CASH_ACCOUNT_ID,
                    categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                    subCategoryId = 102L,
                    payeeName = "Café Amazon",
                    note = "กาแฟ, \"iced\"",
                    timestampMillis = ts,
                    hasTime = true,
                    currencyCode = "THB",
                ),
                tags = listOf(TagEntity(1L, "morning", "#0F766E")),
            ),
        )

        val csv = BackupRepository.buildCsv(
            transactions = details,
            accountsById = accounts.associateBy { it.id },
            categoriesById = categories.associateBy { it.id },
            zoneId = zone,
        )
        assertTrue(csv.contains(",125.50,THB,Cash,Food & Dining,Cafe & Coffee,,Café Amazon,morning,\"กาแฟ, \"\"iced\"\"\""))

        val preview = BackupRepository.parseCsvPreview(csv)
        assertEquals(1, preview.rows.size)
        assertEquals("125.50", preview.rows.first()[4])
        assertEquals("กาแฟ, \"iced\"", preview.rows.first()[12])

        val trace = mutableListOf<String>()
        val fakeAccounts = RecordingAccountDao(trace).apply { items.addAll(accounts) }
        val fakeCategories = RecordingCategoryDao(trace).apply { items.addAll(categories) }
        val fakeTags = RecordingTagDao(trace)
        val fakeTx = RecordingTransactionDao(trace)
        val fakeCheckIns = RecordingDailyCheckInDao(trace)

        val repo = BackupRepository(fakeAccounts, fakeCategories, fakeTags, fakeTx, fakeCheckIns)
        val imported = repo.importMappedCsv(
            preview = preview,
            mapping = CsvColumnMapping(
                dateIndex = 1,
                amountIndex = 4,
                typeIndex = 3,
                categoryIndex = 7,
                accountIndex = 6,
                payeeIndex = 10,
                noteIndex = 12,
            ),
            zoneId = zone,
        )
        assertTrue(imported.isSuccess)
        assertEquals(1, imported.getOrThrow())
        assertEquals(12_550L, fakeTx.txItems.single().amountMinor)
        assertEquals(SeedDefaults.FOOD_CATEGORY_ID, fakeTx.txItems.single().categoryId)
        assertEquals("Café Amazon", fakeTx.txItems.single().payeeName)
        assertEquals("กาแฟ, \"iced\"", fakeTx.txItems.single().note)
    }
}

private class RecordingAccountDao(private val trace: MutableList<String>) : AccountDao {
    val items = mutableListOf<AccountEntity>()
    override fun observeAllAccounts(): Flow<List<AccountEntity>> = MutableStateFlow(items.toList())
    override fun observeActiveAccounts(): Flow<List<AccountEntity>> = MutableStateFlow(items.filter { !it.isArchived })
    override suspend fun getAllAccountsSync(): List<AccountEntity> = items.toList()
    override suspend fun getById(id: Long): AccountEntity? = items.firstOrNull { it.id == id }
    override suspend fun count(): Int = items.size
    override suspend fun insert(account: AccountEntity): Long {
        val nextId = if (account.id == 0L) (items.maxOfOrNull { it.id } ?: 0L) + 1L else account.id
        items.add(account.copy(id = nextId))
        return nextId
    }
    override suspend fun insertAllIgnore(accounts: List<AccountEntity>) {
        for (a in accounts) if (items.none { it.id == a.id }) items.add(a)
    }
    override suspend fun insertAllReplace(accounts: List<AccountEntity>) {
        trace.add("INS_ACCOUNTS")
        items.addAll(accounts)
    }
    override suspend fun update(account: AccountEntity) {
        val idx = items.indexOfFirst { it.id == account.id }
        if (idx >= 0) items[idx] = account
    }
    override suspend fun deleteAll() {
        trace.add("DEL_ACCOUNTS")
        items.clear()
    }
}

private class RecordingCategoryDao(private val trace: MutableList<String>) : CategoryDao {
    val items = mutableListOf<CategoryEntity>()
    override fun observeAllCategories(): Flow<List<CategoryEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllCategoriesSync(): List<CategoryEntity> = items.toList()
    override suspend fun getWidgetCategoriesSync(): List<CategoryEntity> = items.filter { it.isPinnedToWidget }.take(4)
    override suspend fun getActiveParentsByType(type: CategoryType): List<CategoryEntity> =
        items.filter { it.type == type && it.parentCategoryId == null && !it.isArchived }
    override suspend fun getById(id: Long): CategoryEntity? = items.firstOrNull { it.id == id }
    override suspend fun count(): Int = items.size
    override suspend fun insert(category: CategoryEntity): Long {
        val nextId = if (category.id == 0L) (items.maxOfOrNull { it.id } ?: 0L) + 1L else category.id
        items.add(category.copy(id = nextId))
        return nextId
    }
    override suspend fun insertAllIgnore(categories: List<CategoryEntity>) {
        for (c in categories) if (items.none { it.id == c.id }) items.add(c)
    }
    override suspend fun insertAllReplace(categories: List<CategoryEntity>) {
        if (categories.any { it.parentCategoryId != null }) {
            trace.add("INS_CAT_CHILDREN")
        } else {
            trace.add("INS_CAT_PARENTS")
        }
        items.addAll(categories)
    }
    override suspend fun update(category: CategoryEntity) {
        val idx = items.indexOfFirst { it.id == category.id }
        if (idx >= 0) items[idx] = category
    }
    override suspend fun updateAll(categories: List<CategoryEntity>) = categories.forEach { update(it) }
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAllChildren() {
        trace.add("DEL_CAT_CHILDREN")
        items.removeAll { it.parentCategoryId != null }
    }
    override suspend fun deleteAllParents() {
        trace.add("DEL_CAT_PARENTS")
        items.removeAll { it.parentCategoryId == null }
    }
}

private class RecordingTagDao(private val trace: MutableList<String>) : TagDao {
    val items = mutableListOf<TagEntity>()
    override fun observeAllTags(): Flow<List<TagEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllTagsSync(): List<TagEntity> = items.toList()
    override suspend fun findByName(name: String): TagEntity? = items.firstOrNull { it.name.equals(name, ignoreCase = true) }
    override suspend fun insert(tag: TagEntity): Long {
        val nextId = if (tag.id == 0L) (items.maxOfOrNull { it.id } ?: 0L) + 1L else tag.id
        items.add(tag.copy(id = nextId))
        return nextId
    }
    override suspend fun insertAllReplace(tags: List<TagEntity>) {
        trace.add("INS_TAGS")
        items.addAll(tags)
    }
    override suspend fun update(tag: TagEntity) {
        val idx = items.indexOfFirst { it.id == tag.id }
        if (idx >= 0) items[idx] = tag
    }
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() {
        trace.add("DEL_TAGS")
        items.clear()
    }
}

private class RecordingTransactionDao(private val trace: MutableList<String>) : TransactionDao {
    val txItems = mutableListOf<TransactionEntity>()
    val splitItems = mutableListOf<TransactionSplitEntity>()
    val crossRefItems = mutableListOf<TransactionTagCrossRef>()

    override fun observeAllTransactionsWithDetails(): Flow<List<TransactionWithDetails>> = MutableStateFlow(emptyList())
    override fun observeTransactionsWithDetailsBetween(startInclusive: Long, endExclusive: Long): Flow<List<TransactionWithDetails>> =
        MutableStateFlow(emptyList())
    override suspend fun getTransactionsWithDetailsBetweenSync(startInclusive: Long, endExclusive: Long): List<TransactionWithDetails> =
        emptyList()
    override suspend fun getAllTransactionsWithDetailsSync(): List<TransactionWithDetails> = emptyList()
    override suspend fun getAllTransactionsSync(): List<TransactionEntity> = txItems.toList()
    override suspend fun getAllSplitsSync(): List<TransactionSplitEntity> = splitItems.toList()
    override suspend fun getAllTagCrossRefsSync(): List<TransactionTagCrossRef> = crossRefItems.toList()
    override suspend fun countBetweenSync(startInclusive: Long, endExclusive: Long): Int =
        txItems.count { it.timestampMillis in startInclusive until endExclusive }
    override fun observeRecentPayees(): Flow<List<String>> = MutableStateFlow(emptyList())
    override suspend fun insertTransaction(transaction: TransactionEntity): Long {
        val nextId = if (transaction.id == 0L) (txItems.maxOfOrNull { it.id } ?: 0L) + 1L else transaction.id
        txItems.add(transaction.copy(id = nextId))
        return nextId
    }
    override suspend fun insertTransactionsReplace(transactions: List<TransactionEntity>) {
        trace.add("INS_TX")
        txItems.addAll(transactions)
    }
    override suspend fun updateTransaction(transaction: TransactionEntity) {
        val idx = txItems.indexOfFirst { it.id == transaction.id }
        if (idx >= 0) txItems[idx] = transaction
    }
    override suspend fun deleteTransaction(transaction: TransactionEntity) {
        txItems.removeAll { it.id == transaction.id }
    }
    override suspend fun insertSplits(splits: List<TransactionSplitEntity>) {
        trace.add("INS_SPLITS")
        splitItems.addAll(splits)
    }
    override suspend fun deleteSplitsForTransaction(transactionId: Long) {
        splitItems.removeAll { it.transactionId == transactionId }
    }
    override suspend fun insertTagCrossRefs(crossRefs: List<TransactionTagCrossRef>) {
        trace.add("INS_CROSS_REFS")
        crossRefItems.addAll(crossRefs)
    }
    override suspend fun deleteTagCrossRefsForTransaction(transactionId: Long) {
        crossRefItems.removeAll { it.transactionId == transactionId }
    }
    override suspend fun reassignParentCategoryOnTransactions(oldCategoryId: Long, newCategoryId: Long) = Unit
    override suspend fun clearSubCategoryOnTransactions(oldSubCategoryId: Long) = Unit
    override suspend fun reassignRefundCategoryOnTransactions(oldCategoryId: Long, newCategoryId: Long) = Unit
    override suspend fun reassignParentCategoryOnSplits(oldCategoryId: Long, newCategoryId: Long) = Unit
    override suspend fun clearSubCategoryOnSplits(oldSubCategoryId: Long) = Unit
    override suspend fun deleteAllTagCrossRefs() {
        trace.add("DEL_CROSS_REFS")
        crossRefItems.clear()
    }
    override suspend fun deleteAllSplits() {
        trace.add("DEL_SPLITS")
        splitItems.clear()
    }
    override suspend fun deleteAllTransactions() {
        trace.add("DEL_TX")
        txItems.clear()
    }
}

private class RecordingDailyCheckInDao(private val trace: MutableList<String>) : DailyCheckInDao {
    val items = mutableListOf<DailyCheckInEntity>()
    override fun observeAll(): Flow<List<DailyCheckInEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<DailyCheckInEntity> = items.toList()
    override suspend fun getByDateSync(epochDay: Long): DailyCheckInEntity? = items.firstOrNull { it.dateEpochDay == epochDay }
    override suspend fun upsert(checkIn: DailyCheckInEntity) {
        items.removeAll { it.dateEpochDay == checkIn.dateEpochDay }
        items.add(checkIn)
    }
    override suspend fun insertAllReplace(checkIns: List<DailyCheckInEntity>) {
        trace.add("INS_CHECKINS")
        items.addAll(checkIns)
    }
    override suspend fun deleteAll() {
        trace.add("DEL_CHECKINS")
        items.clear()
    }
}
