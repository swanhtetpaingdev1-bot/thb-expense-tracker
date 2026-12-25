package com.expensetracker.app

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
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.entity.CaptureStatus
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.GoalContributionEntity
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupExpenseSplitEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.GroupWithDetails
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.InvestmentKind
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.LoanPaymentEntity
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import com.expensetracker.app.data.local.entity.ReceiptLineItemEntity
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.SavingsGoalWithContributions
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.CsvColumnMapping
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class BackupAndCsvPortabilityTest {

    @Test
    fun backupJsonV4_roundTripsAndRestoresInStrictFkOrder() = runBlocking {
        val trace = mutableListOf<String>()
        var inTx = false
        val fakeAccounts = RecordingAccountDao(trace)
        val fakeCategories = RecordingCategoryDao(trace)
        val fakeTags = RecordingTagDao(trace)
        val fakeTransactions = RecordingTransactionDao(trace)
        val fakeCheckIns = RecordingDailyCheckInDao(trace)
        val fakeBudgets = RecordingBudgetDao(trace)
        val fakeRecurring = RecordingRecurringRuleDao(trace)
        val fakeGoals = RecordingSavingsGoalDao(trace)
        val fakeLoans = RecordingLoanDao(trace)
        val fakeTrips = RecordingTripDao(trace)
        val fakeFx = RecordingFxRateDao(trace)

        fakeAccounts.items.addAll(SeedDefaults.defaultAccounts())
        fakeCategories.items.addAll(SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
        fakeTags.items.add(TagEntity(id = 7L, name = "trip", colorHex = "#0284C7"))
        fakeBudgets.items.add(BudgetEntity(id = 2L, name = "Food", categoryId = 1L, periodType = BudgetPeriodType.MONTHLY, limitMinor = 500_000L))
        fakeRecurring.items.add(RecurringRuleEntity(id = 3L, type = TransactionType.EXPENSE, amountMinor = 10_000L, accountId = 1L, frequency = RecurringFrequency.MONTHLY, nextDueEpochDay = 20_820L))
        fakeGoals.goalItems.add(SavingsGoalEntity(id = 4L, name = "Emergency", targetMinor = 1_000_000L, savedMinor = 250_000L, colorHex = "#16A34A", iconName = "goal"))
        fakeGoals.contribItems.add(GoalContributionEntity(id = 5L, goalId = 4L, amountMinor = 250_000L))
        fakeLoans.loanItems.add(LoanEntity(id = 6L, kind = LoanKind.LEND, counterpartyName = "Somchai", principalMinor = 100_000L, startEpochDay = 20_800L))
        fakeLoans.paymentItems.add(LoanPaymentEntity(id = 8L, loanId = 6L, amountMinor = 50_000L, principalPortionMinor = 50_000L, interestPortionMinor = 0L, transactionId = 42L))
        fakeTrips.items.add(TripEntity(id = 9L, name = "Tokyo", currencyCode = "JPY", startEpochDay = 20_800L, endEpochDay = 20_810L))
        fakeFx.items.add(FxRateCacheEntity("THB_USD", "THB", "USD", 0.029, "2026-12-23", 1000L, false))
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
            budgetDao = fakeBudgets,
            recurringRuleDao = fakeRecurring,
            savingsGoalDao = fakeGoals,
            loanDao = fakeLoans,
            tripDao = fakeTrips,
            fxRateDao = fakeFx,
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
        assertEquals(1, stats.budgetsRestored)
        assertEquals(1, stats.recurringRulesRestored)
        assertEquals(1, stats.savingsGoalsRestored)
        assertEquals(1, stats.loansRestored)
        assertFalse(inTx)

        // Exact child-first delete and parent-first insert order inside transaction across all 15 tables.
        assertEquals(
            listOf(
                "BEGIN_TX",
                "DEL_CHECKINS",
                "DEL_CROSS_REFS",
                "DEL_SPLITS",
                "DEL_LOAN_PAYMENTS",
                "DEL_TX",
                "DEL_LOANS",
                "DEL_GOAL_CONTRIBS",
                "DEL_GOALS",
                "DEL_RECURRING",
                "DEL_BUDGETS",
                "DEL_FX",
                "DEL_TRIPS",
                "DEL_TAGS",
                "DEL_CAT_CHILDREN",
                "DEL_CAT_PARENTS",
                "DEL_ACCOUNTS",
                "INS_ACCOUNTS",
                "INS_CAT_PARENTS",
                "INS_CAT_CHILDREN",
                "INS_TAGS",
                "INS_TRIPS",
                "INS_FX",
                "INS_BUDGETS",
                "INS_RECURRING",
                "INS_GOALS",
                "INS_GOAL_CONTRIBS",
                "INS_LOANS",
                "INS_TX",
                "INS_LOAN_PAYMENTS",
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
    fun backupJsonV3_restoresCleanlyIntoV4WithDefaultIsPotAndEmptyPhase2Tables() = runBlocking {
        val v3Json = """
            {
              "schemaVersion": 3,
              "exportedAtMillis": 1798000000000,
              "accounts": [
                {
                  "id": 1,
                  "name": "Cash",
                  "type": "CASH",
                  "openingBalanceMinor": 50000,
                  "currencyCode": "THB",
                  "colorHex": "#16A34A",
                  "iconName": "wallet",
                  "sortOrder": 0,
                  "isArchived": false
                }
              ],
              "categories": [
                {
                  "id": 1,
                  "name": "Food & Dining",
                  "type": "EXPENSE",
                  "parentCategoryId": null,
                  "iconName": "food",
                  "colorHex": "#EA580C",
                  "sortOrder": 0,
                  "isArchived": false,
                  "isPinnedToWidget": true
                }
              ],
              "tags": [],
              "transactions": [
                {
                  "id": 10,
                  "type": "EXPENSE",
                  "amountMinor": 6500,
                  "accountId": 1,
                  "categoryId": 1,
                  "note": "Legacy v3 entry",
                  "timestampMillis": 1798000000000,
                  "hasTime": true,
                  "currencyCode": "THB",
                  "isSplit": false
                }
              ],
              "splits": [],
              "transactionTags": [],
              "dailyCheckIns": [],
              "legacyUnknownKey": "ignored"
            }
        """.trimIndent()

        val trace = mutableListOf<String>()
        val fakeAccounts = RecordingAccountDao(trace)
        val fakeCategories = RecordingCategoryDao(trace)
        val fakeTags = RecordingTagDao(trace)
        val fakeTx = RecordingTransactionDao(trace)
        val fakeCheckIns = RecordingDailyCheckInDao(trace)
        val fakeBudgets = RecordingBudgetDao(trace)

        val repo = BackupRepository(
            accountDao = fakeAccounts,
            categoryDao = fakeCategories,
            tagDao = fakeTags,
            transactionDao = fakeTx,
            dailyCheckInDao = fakeCheckIns,
            budgetDao = fakeBudgets,
        )

        val result = repo.restoreBackupJson(v3Json)
        assertTrue("Expected v3 backup restore to succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(1, fakeAccounts.items.size)
        assertFalse(fakeAccounts.items.single().isPot)
        assertEquals(1, fakeTx.txItems.size)
        assertEquals(6500L, fakeTx.txItems.single().amountMinor)
        assertTrue(fakeBudgets.items.isEmpty())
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

    @Test
    fun v4BackupJson_restoresCleanlyIntoV5SchemaWithDefaultEmptyV5Tables() = runBlocking {
        val v4Json = """
            {
              "schemaVersion": 4,
              "exportedAtMillis": 1766448000000,
              "accounts": [
                {"id":1,"name":"Cash","type":"CASH","openingBalanceMinor":10000,"currencyCode":"THB","colorHex":"#0F766E","iconName":"wallet","sortOrder":0,"isArchived":false,"isPot":false}
              ],
              "categories": [
                {"id":1,"name":"Food","type":"EXPENSE","parentCategoryId":null,"iconName":"food","colorHex":"#EA580C","sortOrder":0,"isPinnedToWidget":true,"isArchived":false}
              ],
              "tags": [],
              "transactions": [
                {"id":10,"type":"EXPENSE","amountMinor":18500,"accountId":1,"categoryId":1,"payeeName":"7-Eleven","timestampMillis":1766448000000,"hasTime":true,"currencyCode":"THB","receiptImagePath":"rcpt_missing_on_new_phone.jpg","isSplit":false}
              ],
              "splits": [],
              "transactionTags": [],
              "dailyCheckIns": [],
              "budgets": [],
              "recurringRules": [],
              "savingsGoals": [],
              "goalContributions": [],
              "loans": [],
              "loanPayments": [],
              "trips": [],
              "fxRates": []
            }
        """.trimIndent()

        val trace = mutableListOf<String>()
        val fakeAccounts = RecordingAccountDao(trace)
        val fakeCategories = RecordingCategoryDao(trace)
        val fakeTags = RecordingTagDao(trace)
        val fakeTx = RecordingTransactionDao(trace)
        val fakeCheckIns = RecordingDailyCheckInDao(trace)
        val repo = BackupRepository(fakeAccounts, fakeCategories, fakeTags, fakeTx, fakeCheckIns)

        val result = repo.restoreBackupJson(v4Json)
        assertTrue("Expected v4->v5 backup restore to succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(1, fakeTx.txItems.size)
        assertEquals("rcpt_missing_on_new_phone.jpg", fakeTx.txItems.single().receiptImagePath)
        assertEquals(0, result.getOrThrow().receiptLineItemsRestored)
        assertEquals(0, result.getOrThrow().autoLogRulesRestored)
    }

    @Test
    fun encryptedBackupRestoreDoesNotWipeExistingDataOnWrongPasswordOrInvalidSchema() = runBlocking {
        val trace = mutableListOf<String>()
        val fakeAccounts = RecordingAccountDao(trace)
        val fakeCategories = RecordingCategoryDao(trace)
        val fakeTags = RecordingTagDao(trace)
        val fakeTx = RecordingTransactionDao(trace)
        val fakeCheckIns = RecordingDailyCheckInDao(trace)

        fakeAccounts.items.addAll(SeedDefaults.defaultAccounts())
        fakeCategories.items.addAll(SeedDefaults.defaultParentCategories())
        fakeTx.txItems.add(
            TransactionEntity(
                id = 99L,
                type = TransactionType.EXPENSE,
                amountMinor = 25_000L,
                accountId = SeedDefaults.CASH_ACCOUNT_ID,
                categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                payeeName = "Existing Untouched Entry",
            ),
        )

        val repo = BackupRepository(fakeAccounts, fakeCategories, fakeTags, fakeTx, fakeCheckIns)
        val exportedPlain = repo.exportBackupJson()
        val encrypted = com.expensetracker.app.domain.export.EncryptedBackupCodec.encrypt(
            plainJson = exportedPlain,
            password = "VaultPassword#2026",
            iterations = 15_000,
        )

        // 1. Wrong password must fail BEFORE clearing any table
        trace.clear()
        val wrongPassRes = repo.restoreEncryptedBackupJson(encrypted, "WrongPassword")
        assertTrue(wrongPassRes.isFailure)
        assertTrue("Expected zero DB mutations on wrong password, got $trace", trace.isEmpty())
        assertEquals(1, fakeTx.txItems.size)
        assertEquals("Existing Untouched Entry", fakeTx.txItems.single().payeeName)

        // 2. Encrypted payload with unsupported schemaVersion = 99 must fail BEFORE clearing any table
        val badSchemaEnc = com.expensetracker.app.domain.export.EncryptedBackupCodec.encrypt(
            plainJson = """{"schemaVersion":99,"accounts":[],"categories":[],"transactions":[]}""",
            password = "VaultPassword#2026",
            iterations = 15_000,
        )
        trace.clear()
        val badSchemaRes = repo.restoreEncryptedBackupJson(badSchemaEnc, "VaultPassword#2026")
        assertTrue(badSchemaRes.isFailure)
        assertTrue("Expected zero DB mutations on bad schemaVersion, got $trace", trace.isEmpty())
        assertEquals(1, fakeTx.txItems.size)

        // 3. Correct password restores cleanly
        fakeTx.txItems.clear()
        trace.clear()
        val okRes = repo.restoreEncryptedBackupJson(encrypted, "VaultPassword#2026")
        assertTrue("Expected encrypted restore to succeed: ${okRes.exceptionOrNull()}", okRes.isSuccess)
        assertEquals(1, fakeTx.txItems.size)
        assertEquals(99L, fakeTx.txItems.single().id)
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
    override suspend fun getByIdSync(id: Long): TransactionEntity? = txItems.firstOrNull { it.id == id }
    override suspend fun countByReceiptImagePath(path: String): Int = txItems.count { it.receiptImagePath == path }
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
    override suspend fun renamePayee(oldPayee: String, newPayee: String) = Unit
    override suspend fun clearTripOnTransactions(tripId: Long) = Unit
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

private class RecordingBudgetDao(private val trace: MutableList<String>) : BudgetDao {
    val items = mutableListOf<BudgetEntity>()
    override fun observeAll(): Flow<List<BudgetEntity>> = MutableStateFlow(items.toList())
    override fun observeActive(): Flow<List<BudgetEntity>> = MutableStateFlow(items.filter { !it.isArchived })
    override suspend fun getAllSync(): List<BudgetEntity> = items.toList()
    override suspend fun getActiveSync(): List<BudgetEntity> = items.filter { !it.isArchived }
    override suspend fun getById(id: Long): BudgetEntity? = items.firstOrNull { it.id == id }
    override suspend fun insert(budget: BudgetEntity): Long { items.add(budget); return budget.id }
    override suspend fun insertAllReplace(budgets: List<BudgetEntity>) { trace.add("INS_BUDGETS"); items.addAll(budgets) }
    override suspend fun update(budget: BudgetEntity) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { trace.add("DEL_BUDGETS"); items.clear() }
}

private class RecordingRecurringRuleDao(private val trace: MutableList<String>) : RecurringRuleDao {
    val items = mutableListOf<RecurringRuleEntity>()
    override fun observeAll(): Flow<List<RecurringRuleEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<RecurringRuleEntity> = items.toList()
    override suspend fun getActiveSync(): List<RecurringRuleEntity> = items.filter { !it.isPaused }
    override suspend fun getById(id: Long): RecurringRuleEntity? = items.firstOrNull { it.id == id }
    override suspend fun insert(rule: RecurringRuleEntity): Long { items.add(rule); return rule.id }
    override suspend fun insertAllReplace(rules: List<RecurringRuleEntity>) { trace.add("INS_RECURRING"); items.addAll(rules) }
    override suspend fun update(rule: RecurringRuleEntity) = Unit
    override suspend fun renamePayee(oldPayee: String, newPayee: String) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { trace.add("DEL_RECURRING"); items.clear() }
}

private class RecordingSavingsGoalDao(private val trace: MutableList<String>) : SavingsGoalDao {
    val goalItems = mutableListOf<SavingsGoalEntity>()
    val contribItems = mutableListOf<GoalContributionEntity>()
    override fun observeAllWithContributions(): Flow<List<SavingsGoalWithContributions>> = MutableStateFlow(emptyList())
    override suspend fun getAllGoalsSync(): List<SavingsGoalEntity> = goalItems.toList()
    override suspend fun getById(id: Long): SavingsGoalEntity? = goalItems.firstOrNull { it.id == id }
    override suspend fun getAllContributionsSync(): List<GoalContributionEntity> = contribItems.toList()
    override suspend fun insertGoal(goal: SavingsGoalEntity): Long { goalItems.add(goal); return goal.id }
    override suspend fun insertAllGoalsReplace(goals: List<SavingsGoalEntity>) { trace.add("INS_GOALS"); goalItems.addAll(goals) }
    override suspend fun updateGoal(goal: SavingsGoalEntity) = Unit
    override suspend fun updateAllGoals(goals: List<SavingsGoalEntity>) = Unit
    override suspend fun deleteGoalById(id: Long) { goalItems.removeAll { it.id == id } }
    override suspend fun insertContribution(contribution: GoalContributionEntity): Long { contribItems.add(contribution); return contribution.id }
    override suspend fun insertAllContributionsReplace(contributions: List<GoalContributionEntity>) { trace.add("INS_GOAL_CONTRIBS"); contribItems.addAll(contributions) }
    override suspend fun deleteContributionById(id: Long) { contribItems.removeAll { it.id == id } }
    override suspend fun deleteAllContributions() { trace.add("DEL_GOAL_CONTRIBS"); contribItems.clear() }
    override suspend fun deleteAllGoals() { trace.add("DEL_GOALS"); goalItems.clear() }
}

private class RecordingLoanDao(private val trace: MutableList<String>) : LoanDao {
    val loanItems = mutableListOf<LoanEntity>()
    val paymentItems = mutableListOf<LoanPaymentEntity>()
    override fun observeAllWithPayments(): Flow<List<LoanWithPayments>> = MutableStateFlow(emptyList())
    override suspend fun getActiveWithPaymentsSync(): List<LoanWithPayments> = emptyList()
    override suspend fun getAllLoansSync(): List<LoanEntity> = loanItems.toList()
    override suspend fun getById(id: Long): LoanEntity? = loanItems.firstOrNull { it.id == id }
    override suspend fun getAllPaymentsSync(): List<LoanPaymentEntity> = paymentItems.toList()
    override suspend fun getPaymentsForLoanSync(loanId: Long): List<LoanPaymentEntity> = paymentItems.filter { it.loanId == loanId }
    override suspend fun insertLoan(loan: LoanEntity): Long { loanItems.add(loan); return loan.id }
    override suspend fun insertAllLoansReplace(loans: List<LoanEntity>) { trace.add("INS_LOANS"); loanItems.addAll(loans) }
    override suspend fun updateLoan(loan: LoanEntity) = Unit
    override suspend fun deleteLoanById(id: Long) { loanItems.removeAll { it.id == id } }
    override suspend fun insertPayment(payment: LoanPaymentEntity): Long { paymentItems.add(payment); return payment.id }
    override suspend fun insertAllPaymentsReplace(payments: List<LoanPaymentEntity>) { trace.add("INS_LOAN_PAYMENTS"); paymentItems.addAll(payments) }
    override suspend fun deletePaymentById(id: Long) { paymentItems.removeAll { it.id == id } }
    override suspend fun deleteAllPayments() { trace.add("DEL_LOAN_PAYMENTS"); paymentItems.clear() }
    override suspend fun deleteAllLoans() { trace.add("DEL_LOANS"); loanItems.clear() }
}

private class RecordingTripDao(private val trace: MutableList<String>) : TripDao {
    val items = mutableListOf<TripEntity>()
    override fun observeAll(): Flow<List<TripEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<TripEntity> = items.toList()
    override suspend fun insert(trip: TripEntity): Long { items.add(trip); return trip.id }
    override suspend fun insertAllReplace(trips: List<TripEntity>) { trace.add("INS_TRIPS"); items.addAll(trips) }
    override suspend fun update(trip: TripEntity) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { trace.add("DEL_TRIPS"); items.clear() }
}

private class RecordingFxRateDao(private val trace: MutableList<String>) : FxRateDao {
    val items = mutableListOf<FxRateCacheEntity>()
    override fun observeAll(): Flow<List<FxRateCacheEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<FxRateCacheEntity> = items.toList()
    override suspend fun getByPairKey(pairKey: String): FxRateCacheEntity? = items.firstOrNull { it.pairKey == pairKey }
    override suspend fun upsert(rate: FxRateCacheEntity) { items.removeAll { it.pairKey == rate.pairKey }; items.add(rate) }
    override suspend fun insertAllReplace(rates: List<FxRateCacheEntity>) { trace.add("INS_FX"); items.addAll(rates) }
    override suspend fun deleteByPairKey(pairKey: String) { items.removeAll { it.pairKey == pairKey } }
    override suspend fun deleteAll() { trace.add("DEL_FX"); items.clear() }
}

private class RecordingReceiptLineItemDao(private val trace: MutableList<String>) : ReceiptLineItemDao {
    val items = mutableListOf<ReceiptLineItemEntity>()
    override fun observeForTransaction(transactionId: Long): Flow<List<ReceiptLineItemEntity>> = MutableStateFlow(items.filter { it.transactionId == transactionId })
    override suspend fun getForTransactionSync(transactionId: Long): List<ReceiptLineItemEntity> = items.filter { it.transactionId == transactionId }
    override suspend fun getAllSync(): List<ReceiptLineItemEntity> = items.toList()
    override suspend fun insertAllReplace(items: List<ReceiptLineItemEntity>) { trace.add("INS_RECEIPT_LINES"); this.items.addAll(items) }
    override suspend fun deleteForTransaction(transactionId: Long) { items.removeAll { it.transactionId == transactionId } }
    override suspend fun deleteAll() { trace.add("DEL_RECEIPT_LINES"); items.clear() }
}

private class RecordingAutoLogRuleDao(private val trace: MutableList<String>) : AutoLogRuleDao {
    val items = mutableListOf<AutoLogRuleEntity>()
    override fun observeAll(): Flow<List<AutoLogRuleEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<AutoLogRuleEntity> = items.toList()
    override suspend fun getEnabledSync(): List<AutoLogRuleEntity> = items.filter { it.isEnabled }
    override suspend fun insert(rule: AutoLogRuleEntity): Long { items.add(rule); return rule.id }
    override suspend fun insertAllReplace(rules: List<AutoLogRuleEntity>) { trace.add("INS_AUTO_RULES"); items.addAll(rules) }
    override suspend fun update(rule: AutoLogRuleEntity) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { trace.add("DEL_AUTO_RULES"); items.clear() }
}

private class RecordingPendingCaptureDao(private val trace: MutableList<String>) : PendingCaptureDao {
    val items = mutableListOf<PendingCaptureEntity>()
    override fun observePending(): Flow<List<PendingCaptureEntity>> = MutableStateFlow(items.filter { it.status == CaptureStatus.PENDING })
    override fun observeAll(): Flow<List<PendingCaptureEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<PendingCaptureEntity> = items.toList()
    override suspend fun getByIdSync(id: Long): PendingCaptureEntity? = items.firstOrNull { it.id == id }
    override suspend fun findRecentByFingerprint(fingerprintHash: String, sinceMillis: Long): PendingCaptureEntity? =
        items.firstOrNull { it.fingerprintHash == fingerprintHash && it.timestampMillis >= sinceMillis }
    override suspend fun countByReceiptImagePath(path: String): Int = items.count { it.receiptImagePath == path }
    override suspend fun insert(capture: PendingCaptureEntity): Long { items.add(capture); return capture.id }
    override suspend fun insertAllReplace(captures: List<PendingCaptureEntity>) { trace.add("INS_CAPTURES"); items.addAll(captures) }
    override suspend fun update(capture: PendingCaptureEntity) = Unit
    override suspend fun updateStatus(id: Long, status: CaptureStatus) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { trace.add("DEL_CAPTURES"); items.clear() }
}

private class RecordingGroupDao(private val trace: MutableList<String>) : GroupDao {
    val groups = mutableListOf<GroupEntity>()
    val members = mutableListOf<GroupMemberEntity>()
    val splits = mutableListOf<GroupExpenseSplitEntity>()
    override fun observeAllWithDetails(): Flow<List<GroupWithDetails>> = MutableStateFlow(emptyList())
    override suspend fun getAllGroupsSync(): List<GroupEntity> = groups.toList()
    override suspend fun getAllMembersSync(): List<GroupMemberEntity> = members.toList()
    override suspend fun getAllSplitsSync(): List<GroupExpenseSplitEntity> = splits.toList()
    override suspend fun insertGroup(group: GroupEntity): Long { groups.add(group); return group.id }
    override suspend fun insertAllGroupsReplace(groups: List<GroupEntity>) { trace.add("INS_GROUPS"); this.groups.addAll(groups) }
    override suspend fun updateGroup(group: GroupEntity) = Unit
    override suspend fun deleteGroupById(id: Long) { groups.removeAll { it.id == id } }
    override suspend fun insertMember(member: GroupMemberEntity): Long { members.add(member); return member.id }
    override suspend fun insertAllMembersReplace(members: List<GroupMemberEntity>) { trace.add("INS_GROUP_MEMBERS"); this.members.addAll(members) }
    override suspend fun deleteMemberById(id: Long) { members.removeAll { it.id == id } }
    override suspend fun updateMember(member: GroupMemberEntity) = Unit
    override suspend fun getMembersForGroupSync(groupId: Long): List<GroupMemberEntity> = members.filter { it.groupId == groupId }
    override suspend fun getSplitsForGroupSync(groupId: Long): List<GroupExpenseSplitEntity> = splits.filter { it.groupId == groupId }
    override suspend fun countSplitsPaidByMember(memberId: Long): Int = splits.count { it.paidByMemberId == memberId }
    override suspend fun markAllUnsettledInGroupSettled(groupId: Long) = Unit
    override suspend fun markSplitIdsSettled(ids: List<Long>) = Unit
    override suspend fun deleteSplitsByIds(ids: List<Long>) { splits.removeAll { it.id in ids } }
    override suspend fun insertSplit(split: GroupExpenseSplitEntity): Long { splits.add(split); return split.id }
    override suspend fun insertAllSplitsReplace(splits: List<GroupExpenseSplitEntity>) { trace.add("INS_GROUP_SPLITS"); this.splits.addAll(splits) }
    override suspend fun updateSplit(split: GroupExpenseSplitEntity) = Unit
    override suspend fun deleteSplitById(id: Long) { splits.removeAll { it.id == id } }
    override suspend fun deleteAllSplits() { trace.add("DEL_GROUP_SPLITS"); splits.clear() }
    override suspend fun deleteAllMembers() { trace.add("DEL_GROUP_MEMBERS"); members.clear() }
    override suspend fun deleteAllGroups() { trace.add("DEL_GROUPS"); groups.clear() }
}

private class RecordingInvestmentHoldingDao(private val trace: MutableList<String>) : InvestmentHoldingDao {
    val items = mutableListOf<InvestmentHoldingEntity>()
    override fun observeAll(): Flow<List<InvestmentHoldingEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<InvestmentHoldingEntity> = items.toList()
    override suspend fun insert(holding: InvestmentHoldingEntity): Long { items.add(holding); return holding.id }
    override suspend fun insertAllReplace(holdings: List<InvestmentHoldingEntity>) { trace.add("INS_HOLDINGS"); items.addAll(holdings) }
    override suspend fun update(holding: InvestmentHoldingEntity) = Unit
    override suspend fun deleteById(id: Long) { items.removeAll { it.id == id } }
    override suspend fun deleteAll() { trace.add("DEL_HOLDINGS"); items.clear() }
}
