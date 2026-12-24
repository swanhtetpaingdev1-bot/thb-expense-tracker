package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.dao.FxRateDao
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.data.repository.FxRateRepository
import com.expensetracker.app.domain.finance.BudgetCalculator
import com.expensetracker.app.domain.finance.InsightsCalculator
import com.expensetracker.app.domain.finance.PayeeStatsCalculator
import com.expensetracker.app.domain.finance.TripSummaryCalculator
import com.expensetracker.app.domain.fx.FxConverter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

class Phase2BFeaturesTest {
    private val zone = ZoneId.of("Asia/Bangkok")
    private val categoriesById = (SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
        .associateBy { it.id }

    private fun epochMillis(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun fxConverter_roundTripsDirectRateAndBaseThbRate_andRespectsHideBalances() {
        // 1 USD = 35.00 THB => canonical stored base=THB rate = 1 / 35 = 0.0285714286
        val storedRate = FxConverter.primaryPerForeignToStoredRate(BigDecimal("35.00"))
        assertEquals(0.0285714286, storedRate, 1e-9)

        // $100.00 (10_000 minor) -> ฿3,500.00 (350_000 satang)
        assertEquals(350_000L, FxConverter.convertForeignToPrimaryMinor(10_000L, storedRate))
        assertEquals(350_000L, FxConverter.convertForeignToPrimaryUsingDirectMultiplier(10_000L, BigDecimal("35.00")))

        // Round-trip ฿3,500.00 -> $100.00
        assertEquals(10_000L, FxConverter.convertPrimaryToQuoteMinor(350_000L, storedRate))

        // Small currency like MMK: 1 MMK = 0.009 THB => 100,000 MMK (10_000_000 minor) = ฿900.00 (90_000 satang)
        assertEquals(90_000L, FxConverter.convertForeignToPrimaryUsingDirectMultiplier(10_000_000L, BigDecimal("0.009")))

        // Secondary currency formatter respects hideBalances
        val visible = FxConverter.formatSecondaryEquivalent(350_000L, "USD", storedRate, DecimalMode.TWO, hideBalances = false)
        assertEquals("≈ \$100.00", visible)
        val hidden = FxConverter.formatSecondaryEquivalent(350_000L, "USD", storedRate, DecimalMode.TWO, hideBalances = true)
        assertEquals("≈ \$••••", hidden)

        // Frankfurter JSON parser
        val parsed = FxConverter.parseFrankfurterLatest(
            """{"amount":1.0,"base":"THB","date":"2026-12-23","rates":{"USD":0.0285714286,"JPY":4.42}}""",
        )
        assertEquals("THB", parsed.base)
        assertEquals("2026-12-23", parsed.date)
        assertEquals(4.42, parsed.rates["JPY"] ?: 0.0, 1e-6)
    }

    @Test
    fun fxRateRepository_preservesManualOverridesDuringLiveRefresh() = runBlocking {
        val dao = InMemoryFxRateDao()
        val repo = FxRateRepository(
            fxRateDao = dao,
            fetchUrlText = {
                """{"amount":1.0,"base":"THB","date":"2026-12-23","rates":{"USD":0.0300,"EUR":0.0270,"JPY":4.42}}"""
            },
        )

        // Save manual override: 1 USD = 35.00 THB
        val manualRes = repo.saveManualRate("THB", "USD", BigDecimal("35.00"))
        assertTrue(manualRes.isSuccess)
        val manualUsd = dao.getByPairKey("THB_USD")
        assertNotNull(manualUsd)
        assertTrue(manualUsd!!.isManualOverride)

        // Refresh live rates -> EUR and JPY saved, USD manual override NOT overwritten!
        val refreshRes = repo.refreshRates("THB")
        assertTrue(refreshRes.isSuccess)
        assertEquals(2, refreshRes.getOrThrow())

        val usdAfter = dao.getByPairKey("THB_USD")!!
        assertTrue(usdAfter.isManualOverride)
        assertEquals(FxConverter.primaryPerForeignToStoredRate(BigDecimal("35.00")), usdAfter.rate, 1e-9)

        val jpyAfter = dao.getByPairKey("THB_JPY")!!
        assertFalse(jpyAfter.isManualOverride)
        assertEquals(4.42, jpyAfter.rate, 1e-6)

        // Delete manual override -> next live refresh fills USD from live feed
        assertTrue(repo.deleteManualOverride("THB_USD").isSuccess)
        assertTrue(repo.refreshRates("THB").isSuccess)
        val usdLive = dao.getByPairKey("THB_USD")!!
        assertFalse(usdLive.isManualOverride)
        assertEquals(0.0300, usdLive.rate, 1e-6)
    }

    @Test
    fun tripSummaryCalculator_aggregatesDualCurrencyAndNetsRefundsExcludingTransfers() {
        val trip = TripEntity(
            id = 10L,
            name = "Tokyo Trip",
            currencyCode = "JPY",
            startEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
            endEpochDay = LocalDate.of(2026, 12, 10).toEpochDay(),
            budgetMinor = 200_000L, // ฿2,000.00
            isActive = true,
        )
        val rates = mapOf(
            "THB_JPY" to FxRateCacheEntity("THB_JPY", "THB", "JPY", 4.40, "2026-12-01", 0L, false),
        )
        val txs = listOf(
            // Direct JPY payment: ¥5,000.00 (500_000 minor) -> ฿1,136.36 (113_636 satang)
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 1L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 113_636L,
                    accountId = 1L,
                    categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                    timestampMillis = epochMillis(2026, 12, 2),
                    originalCurrencyCode = "JPY",
                    originalAmountMinor = 500_000L,
                    exchangeRate = 4.40,
                    tripId = 10L,
                ),
            ),
            // THB-only payment tagged to trip: ฿500.00 (50_000 satang) -> converted via 4.40 => ¥2,200.00 (220_000 minor)
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 2L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 50_000L,
                    accountId = 1L,
                    categoryId = SeedDefaults.TRANSPORT_CATEGORY_ID,
                    timestampMillis = epochMillis(2026, 12, 3),
                    tripId = 10L,
                ),
            ),
            // JPY refund: ¥1,000.00 (100_000 minor) -> ฿227.27 (22_727 satang)
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 3L,
                    type = TransactionType.REFUND,
                    amountMinor = 22_727L,
                    accountId = 1L,
                    refundForCategoryId = SeedDefaults.FOOD_CATEGORY_ID,
                    timestampMillis = epochMillis(2026, 12, 4),
                    originalCurrencyCode = "JPY",
                    originalAmountMinor = 100_000L,
                    exchangeRate = 4.40,
                    tripId = 10L,
                ),
            ),
            // Transfer tagged to trip -> MUST be excluded from spend
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 4L,
                    type = TransactionType.TRANSFER,
                    amountMinor = 100_000L,
                    accountId = 1L,
                    toAccountId = 2L,
                    timestampMillis = epochMillis(2026, 12, 4),
                    tripId = 10L,
                ),
            ),
            // Untracked tx outside trip -> ignored
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 5L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 999_999L,
                    accountId = 1L,
                    categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                    timestampMillis = epochMillis(2026, 12, 5),
                    tripId = null,
                ),
            ),
        )

        val summary = TripSummaryCalculator.summarize(trip, txs, "THB", rates)
        // Primary net = 113_636 + 50_000 - 22_727 = 140_909
        assertEquals(140_909L, summary.primaryNetSpendMinor)
        // Trip JPY net = 500_000 + 220_000 - 100_000 = 620_000
        assertEquals(620_000L, summary.tripCurrencyNetSpendMinor)
        // Remaining budget = 200_000 - 140_909 = 59_091
        assertEquals(59_091L, summary.remainingBudgetMinor)
        assertEquals(4, summary.transactionCount)
        assertNotNull(summary.budgetUtilizationRatio)
        assertEquals(0.7045f, summary.budgetUtilizationRatio!!, 0.001f)
    }

    @Test
    fun insightsCalculator_detectsCreepingCategoriesRepeatChargesAndBudgetPace() {
        val today = LocalDate.of(2026, 12, 10)
        val prevTxs = listOf(
            // Trailing months Sep, Oct, Nov Food = ฿3,000 each
            tx(1L, TransactionType.EXPENSE, 300_000L, SeedDefaults.FOOD_CATEGORY_ID, "GrabFood", epochMillis(2026, 9, 10)),
            tx(2L, TransactionType.EXPENSE, 300_000L, SeedDefaults.FOOD_CATEGORY_ID, "GrabFood", epochMillis(2026, 10, 10)),
            tx(3L, TransactionType.EXPENSE, 300_000L, SeedDefaults.FOOD_CATEGORY_ID, "GrabFood", epochMillis(2026, 11, 10)),
            // Repeat charge candidate: Netflix ~฿419/mo (not in rules)
            tx(4L, TransactionType.EXPENSE, 41_900L, SeedDefaults.BILLS_CATEGORY_ID, "Netflix", epochMillis(2026, 10, 5)),
            tx(5L, TransactionType.EXPENSE, 41_900L, SeedDefaults.BILLS_CATEGORY_ID, "Netflix", epochMillis(2026, 11, 5)),
            // Repeat charge already covered by rule: Spotify
            tx(6L, TransactionType.EXPENSE, 13_900L, SeedDefaults.BILLS_CATEGORY_ID, "Spotify", epochMillis(2026, 10, 8)),
            tx(7L, TransactionType.EXPENSE, 13_900L, SeedDefaults.BILLS_CATEGORY_ID, "Spotify", epochMillis(2026, 11, 8)),
        )
        val currentTxs = listOf(
            // Dec Food = ฿6,000 (+100% vs ฿3,000 baseline)
            tx(8L, TransactionType.EXPENSE, 600_000L, SeedDefaults.FOOD_CATEGORY_ID, "GrabFood", epochMillis(2026, 12, 4)),
            // Dec Netflix repeat
            tx(9L, TransactionType.EXPENSE, 42_500L, SeedDefaults.BILLS_CATEGORY_ID, "Netflix", epochMillis(2026, 12, 5)),
            // Transfer should NOT trigger creep
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 10L,
                    type = TransactionType.TRANSFER,
                    amountMinor = 5_000_000L,
                    accountId = 1L,
                    toAccountId = 2L,
                    timestampMillis = epochMillis(2026, 12, 6),
                ),
            ),
        )
        val allTxs = prevTxs + currentTxs

        val existingRules = listOf(
            RecurringRuleEntity(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountMinor = 13_900L,
                accountId = 1L,
                categoryId = SeedDefaults.BILLS_CATEGORY_ID,
                payeeName = "spotify",
                frequency = RecurringFrequency.MONTHLY,
                nextDueEpochDay = LocalDate.of(2026, 12, 8).toEpochDay(),
                isSubscription = true,
            ),
        )

        val foodBudget = BudgetEntity(
            id = 1L,
            name = "Food Monthly",
            categoryId = SeedDefaults.FOOD_CATEGORY_ID,
            periodType = BudgetPeriodType.MONTHLY,
            limitMinor = 1_000_000L, // ฿10,000 limit; spent ฿6,000 in 10/31 days -> projected ฿18,600!
        )
        val safeBudget = BudgetEntity(
            id = 2L,
            name = "Bills Monthly",
            categoryId = SeedDefaults.BILLS_CATEGORY_ID,
            periodType = BudgetPeriodType.MONTHLY,
            limitMinor = 500_000L, // ฿5,000 limit; spent ฿425 in 10/31 days -> projected ฿1,318 (safe)
        )
        val statuses = listOf(foodBudget, safeBudget).map {
            BudgetCalculator.evaluateBudget(it, allTxs, categoriesById, today, zone)
        }

        val insights = InsightsCalculator.compute(
            allTransactions = allTxs,
            currentPeriodTransactions = currentTxs,
            previousPeriodTransactions = null,
            budgetStatuses = statuses,
            existingRecurringRules = existingRules,
            categoriesById = categoriesById,
            today = today,
            zoneId = zone,
        )

        // 1. Creeping category detected for Food
        assertEquals(1, insights.creepingCategories.size)
        assertEquals(SeedDefaults.FOOD_CATEGORY_ID, insights.creepingCategories.first().categoryId)
        assertEquals(100, insights.creepingCategories.first().increasePercent)

        // 2. Repeat charge detected for Netflix (Spotify skipped because active rule exists)
        assertTrue(insights.repeatCharges.any { it.payeeName == "Netflix" && it.suggestedFrequency == RecurringFrequency.MONTHLY })
        assertTrue(insights.repeatCharges.none { it.payeeName.equals("Spotify", ignoreCase = true) })

        // 3. Budget pace overrun detected for Food Monthly, NOT Bills Monthly
        assertEquals(1, insights.budgetPaceWarnings.size)
        assertEquals("Food Monthly", insights.budgetPaceWarnings.first().budgetName)
        assertEquals(1_860_000L, insights.budgetPaceWarnings.first().projectedEndMinor)
        assertEquals(860_000L, insights.budgetPaceWarnings.first().projectedOverrunMinor)
    }

    @Test
    fun payeeStatsCalculator_normalizesCaseAndWhitespaceAndBuildsPriceHistory() {
        val txs = listOf(
            tx(1L, TransactionType.EXPENSE, 5_500L, SeedDefaults.FOOD_CATEGORY_ID, "  7-Eleven ", epochMillis(2026, 12, 1)),
            tx(2L, TransactionType.EXPENSE, 6_500L, SeedDefaults.FOOD_CATEGORY_ID, "7-eleven", epochMillis(2026, 12, 5)),
            tx(3L, TransactionType.EXPENSE, 9_000L, SeedDefaults.FOOD_CATEGORY_ID, "7-Eleven", epochMillis(2026, 12, 10)),
            tx(4L, TransactionType.REFUND, 1_000L, null, "7-Eleven", epochMillis(2026, 12, 11), refundFor = SeedDefaults.FOOD_CATEGORY_ID),
            tx(5L, TransactionType.EXPENSE, 12_000L, SeedDefaults.FOOD_CATEGORY_ID, "Starbucks", epochMillis(2026, 12, 12)),
        )

        val summaries = PayeeStatsCalculator.buildSummaries(txs)
        assertEquals(2, summaries.size)

        val seven = summaries.first { it.normalizedKey == "7-eleven" }
        assertEquals("7-Eleven", seven.displayName)
        assertEquals(4, seven.visitCount)
        assertEquals(20_000L, seven.totalNetExpenseMinor) // 55 + 65 + 90 - 10 = ฿200.00
        assertEquals(5_500L, seven.minAmountMinor)
        assertEquals(9_000L, seven.maxAmountMinor)
        assertEquals(7_000L, seven.avgAmountMinor) // (5500 + 6500 + 9000) / 3 = 7000
        assertEquals(9_000L, seven.latestAmountMinor) // latest expense
        assertEquals(2, seven.rawVariants.size)
    }

    private fun tx(
        id: Long,
        type: TransactionType,
        amountMinor: Long,
        categoryId: Long?,
        payee: String?,
        ts: Long,
        refundFor: Long? = null,
    ) = TransactionWithDetails(
        transaction = TransactionEntity(
            id = id,
            type = type,
            amountMinor = amountMinor,
            accountId = 1L,
            categoryId = categoryId,
            refundForCategoryId = refundFor,
            payeeName = payee,
            timestampMillis = ts,
        ),
    )
}

private class InMemoryFxRateDao : FxRateDao {
    val items = mutableListOf<FxRateCacheEntity>()
    override fun observeAll(): Flow<List<FxRateCacheEntity>> = MutableStateFlow(items.toList())
    override suspend fun getAllSync(): List<FxRateCacheEntity> = items.toList()
    override suspend fun getByPairKey(pairKey: String): FxRateCacheEntity? = items.firstOrNull { it.pairKey == pairKey }
    override suspend fun upsert(rate: FxRateCacheEntity) {
        items.removeAll { it.pairKey == rate.pairKey }
        items.add(rate)
    }
    override suspend fun insertAllReplace(rates: List<FxRateCacheEntity>) {
        for (r in rates) upsert(r)
    }
    override suspend fun deleteByPairKey(pairKey: String) {
        items.removeAll { it.pairKey == pairKey }
    }
    override suspend fun deleteAll() {
        items.clear()
    }
}
