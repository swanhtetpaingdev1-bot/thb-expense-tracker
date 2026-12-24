package com.expensetracker.app

import com.expensetracker.app.data.local.dao.GroupDao
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupExpenseSplitEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.GroupWithDetails
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.InvestmentKind
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.GroupRepository
import com.expensetracker.app.domain.export.CsvImportPreset
import com.expensetracker.app.domain.export.CsvImportPresets
import com.expensetracker.app.domain.finance.FiCalculator
import com.expensetracker.app.domain.finance.FiProjectionInput
import com.expensetracker.app.domain.finance.GroupSettlementCalculator
import com.expensetracker.app.domain.finance.LoanCalculator
import com.expensetracker.app.domain.finance.PowerBadgeId
import com.expensetracker.app.domain.finance.PowerLevel
import com.expensetracker.app.domain.finance.PowerScoreCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class Phase3BFeaturesTest {

    // ---- 1. PowerScoreCalculator ----

    @Test
    fun powerScore_consistencyFreezesAutoApplyAndSingleDayRule() {
        val today = LocalDate.of(2026, 12, 24).toEpochDay()

        // 7 consecutive logged days ending today earns 1 freeze
        val sevenDays = (0L..6L).map { DailyCheckInEntity(today - it, nothingSpent = false, loggedCount = 1) }
        val earned = PowerScoreCalculator.evaluateFreezeUpdate(
            checkIns = sevenDays,
            availableFreezes = 0,
            usedFreezeDays = emptySet(),
            lastAwardedDay = null,
            todayEpochDay = today,
        )
        assertEquals(1, earned.availableFreezes)
        assertEquals(today, earned.lastAwardedDay)
        assertTrue(earned.changed)

        // Cap at 3 freezes even with 30 days logged
        val thirtyDays = (0L..29L).map { DailyCheckInEntity(today - it, nothingSpent = false, loggedCount = 1) }
        val capped = PowerScoreCalculator.evaluateFreezeUpdate(
            checkIns = thirtyDays,
            availableFreezes = 2,
            usedFreezeDays = emptySet(),
            lastAwardedDay = today - 28L,
            todayEpochDay = today,
        )
        assertEquals(3, capped.availableFreezes)

        // Single missed day (yesterday) with 1 freeze available -> auto-apply freeze
        val missedYesterday = listOf(
            DailyCheckInEntity(today - 3L, false, 1),
            DailyCheckInEntity(today - 2L, true, 0),
        )
        val autoFreeze = PowerScoreCalculator.evaluateFreezeUpdate(
            checkIns = missedYesterday,
            availableFreezes = 1,
            usedFreezeDays = emptySet(),
            lastAwardedDay = null,
            todayEpochDay = today,
        )
        assertEquals(0, autoFreeze.availableFreezes)
        assertEquals(today - 1L, autoFreeze.autoAppliedFreezeDay)
        assertTrue((today - 1L) in autoFreeze.usedFreezeDays)

        // 2-day gap (yesterday AND day before missed) -> do NOT burn freeze
        val twoDayGap = listOf(DailyCheckInEntity(today - 3L, false, 1))
        val noBurn = PowerScoreCalculator.evaluateFreezeUpdate(
            checkIns = twoDayGap,
            availableFreezes = 2,
            usedFreezeDays = emptySet(),
            lastAwardedDay = null,
            todayEpochDay = today,
        )
        assertEquals(2, noBurn.availableFreezes)
        assertNull(noBurn.autoAppliedFreezeDay)
        assertTrue(noBurn.usedFreezeDays.isEmpty())

        // Evaluate summary: frozen yesterday keeps streak intact (3 days) & unlocks badges
        val summary = PowerScoreCalculator.evaluate(
            checkIns = missedYesterday,
            totalTransactions = 52,
            totalBudgets = 1,
            totalGoals = 1,
            receiptTransactionsCount = 1,
            freezesAvailable = autoFreeze.availableFreezes,
            usedFreezeDays = autoFreeze.usedFreezeDays,
            todayEpochDay = today,
        )
        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertTrue(summary.autoAppliedFreezeYesterday)
        assertEquals(10, summary.score) // 3 / 30 * 100
        assertEquals(PowerLevel.STARTER, summary.level)
        val unlocked = summary.badges.filter { it.isUnlocked }.map { it.id }.toSet()
        assertTrue(PowerBadgeId.FIRST_ENTRY in unlocked)
        assertTrue(PowerBadgeId.ENTRIES_50 in unlocked)
        assertTrue(PowerBadgeId.FIRST_BUDGET in unlocked)
        assertTrue(PowerBadgeId.FIRST_GOAL in unlocked)
        assertTrue(PowerBadgeId.FIRST_RECEIPT in unlocked)
        assertFalse(PowerBadgeId.ENTRIES_100 in unlocked)
        assertFalse(PowerBadgeId.STREAK_7 in unlocked)
    }

    @Test
    fun powerScore_buildCatchUpWeekHighlightsUnloggedDays() {
        val zone = ZoneId.of("Asia/Bangkok")
        val today = LocalDate.of(2026, 12, 24)
        val txToday = TransactionWithDetails(
            TransactionEntity(
                id = 1L,
                type = TransactionType.EXPENSE,
                amountMinor = 15_000L,
                accountId = 1L,
                timestampMillis = ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, zone).toInstant().toEpochMilli(),
            ),
        )
        val checkIns = listOf(
            DailyCheckInEntity(today.minusDays(1).toEpochDay(), nothingSpent = true, loggedCount = 0),
        )
        val week = PowerScoreCalculator.buildCatchUpWeek(
            checkIns = checkIns,
            transactions = listOf(txToday),
            usedFreezeDays = setOf(today.minusDays(2).toEpochDay()),
            today = today,
            zoneId = zone,
        )
        assertEquals(7, week.size)
        val todayCell = week.last()
        assertTrue(todayCell.isToday)
        assertEquals(15_000L, todayCell.totalSpendMinor)
        assertFalse(todayCell.isUnlogged)
        val yesterdayCell = week[week.size - 2]
        assertTrue(yesterdayCell.nothingSpent)
        assertFalse(yesterdayCell.isUnlogged)
        val oldest = week.first()
        assertTrue(oldest.isUnlogged)
    }

    // ---- 2. GroupSettlementCalculator & GroupRepository ----

    @Test
    fun groupSettlement_handlesRemainderCustomValidationSimplificationAndDeleteGuard() = runBlocking {
        // Equal split of ฿1.00 (100 satang) across 3 people -> remainder goes to payer (id=1)
        val shares = GroupSettlementCalculator.computeEqualShares(
            totalAmountMinor = 100L,
            memberIds = listOf(1L, 2L, 3L),
            remainderRecipientId = 1L,
        )
        assertEquals(34L, shares[1L])
        assertEquals(33L, shares[2L])
        assertEquals(33L, shares[3L])
        assertEquals(100L, shares.values.sum())

        // Custom exact shares validation
        assertTrue(GroupSettlementCalculator.validateCustomShares(100L, mapOf(1L to 40L, 2L to 60L)).isSuccess)
        assertTrue(GroupSettlementCalculator.validateCustomShares(100L, mapOf(1L to 40L, 2L to 50L)).isFailure)

        // Multi-person simplification: Alice pays 900 split equally (300 each) -> Bob owes 300, Carol owes 300
        // Bob pays 300 split equally (100 each) -> Alice net +500, Bob net -100, Carol net -400
        val alice = GroupMemberEntity(1L, 10L, "Alice", isSelf = true)
        val bob = GroupMemberEntity(2L, 10L, "Bob", isSelf = false)
        val carol = GroupMemberEntity(3L, 10L, "Carol", isSelf = false)
        val splits = listOf(
            GroupExpenseSplitEntity(1L, 10L, "Dinner", 900L, 1L, 1L, 300L, isSettled = true, timestampMillis = 1000L),
            GroupExpenseSplitEntity(2L, 10L, "Dinner", 900L, 1L, 2L, 300L, isSettled = false, timestampMillis = 1000L),
            GroupExpenseSplitEntity(3L, 10L, "Dinner", 900L, 1L, 3L, 300L, isSettled = false, timestampMillis = 1000L),
            GroupExpenseSplitEntity(4L, 10L, "Taxi", 300L, 2L, 1L, 100L, isSettled = false, timestampMillis = 2000L),
            GroupExpenseSplitEntity(5L, 10L, "Taxi", 300L, 2L, 2L, 100L, isSettled = true, timestampMillis = 2000L),
            GroupExpenseSplitEntity(6L, 10L, "Taxi", 300L, 2L, 3L, 100L, isSettled = false, timestampMillis = 2000L),
        )
        val summary = GroupSettlementCalculator.summarizeGroup(
            GroupWithDetails(GroupEntity(10L, "Trip"), listOf(alice, bob, carol), splits),
        )
        assertEquals(500L, summary.balances.first { it.member.id == 1L }.netBalanceMinor)
        assertEquals(-100L, summary.balances.first { it.member.id == 2L }.netBalanceMinor)
        assertEquals(-400L, summary.balances.first { it.member.id == 3L }.netBalanceMinor)
        assertEquals(2, summary.settlements.size)
        assertEquals(400L, summary.settlements.first { it.fromMember.id == 3L }.amountMinor)
        assertEquals(100L, summary.settlements.first { it.fromMember.id == 2L }.amountMinor)

        // paidByMemberId delete guard via GroupRepository
        val fakeDao = InMemoryGroupDao().apply {
            groups.add(GroupEntity(10L, "Trip"))
            members.addAll(listOf(alice, bob, carol))
            this.splits.addAll(splits)
        }
        val repo = GroupRepository(fakeDao)
        assertTrue(repo.deleteMember(1L).isFailure) // Alice is payer
        assertTrue(repo.deleteMember(2L).isFailure) // Bob is payer
        assertTrue(repo.deleteMember(3L).isSuccess) // Carol has never paid
        assertFalse(fakeDao.members.any { it.id == 3L })

        // markTransferSettled zeros balances and closes all unsettled splits in a 2-person group
        val settleDao = InMemoryGroupDao().apply {
            groups.add(GroupEntity(20L, "Flat"))
            val self = GroupMemberEntity(11L, 20L, "Alice", isSelf = true)
            val roommate = GroupMemberEntity(12L, 20L, "Bob", isSelf = false)
            members.addAll(listOf(self, roommate))
            this.splits.addAll(
                listOf(
                    GroupExpenseSplitEntity(101L, 20L, "Internet", 600L, 11L, 11L, 300L, isSettled = true, timestampMillis = 5000L),
                    GroupExpenseSplitEntity(102L, 20L, "Internet", 600L, 11L, 12L, 300L, isSettled = false, timestampMillis = 5000L),
                ),
            )
        }
        val settleRepo = GroupRepository(settleDao)
        val settleResult = settleRepo.markTransferSettled(
            groupId = 20L,
            fromMember = settleDao.members.first { it.id == 12L },
            toMember = settleDao.members.first { it.id == 11L },
            amountMinor = 300L,
        )
        assertTrue(settleResult.isSuccess)
        assertTrue(settleDao.splits.all { it.isSettled })
        val afterSettle = GroupSettlementCalculator.summarizeGroup(
            GroupWithDetails(settleDao.groups.single(), settleDao.members, settleDao.splits),
        )
        assertTrue(afterSettle.balances.all { it.netBalanceMinor == 0L })
        assertTrue(afterSettle.settlements.isEmpty())
    }

    // ---- 3. FiCalculator ----

    @Test
    fun fiCalculator_netWorthFxDivisionLoansAndEdgeCases() {
        val cash = AccountWithBalance(
            account = AccountEntity(1L, "Cash", AccountType.CASH, 0L, "THB", "#16A34A", "wallet"),
            currentBalanceMinor = 100_000L, // ฿1,000
        )
        // Stored rate convention: 1 THB = 0.0285714286 USD (so $100 = ฿3,500.00 -> value / rate)
        val rates = mapOf(
            "THB_USD" to FxRateCacheEntity("THB_USD", "THB", "USD", 1.0 / 35.0, "2026-12-24", 1L, true),
        )
        val usdHolding = InvestmentHoldingEntity(
            id = 1L,
            name = "VOO",
            kind = InvestmentKind.INDEX_FUND,
            quantity = 1.0,
            currentValueMinor = 10_000L, // $100.00 -> ฿3,500.00
            costBasisMinor = 8_000L, // $80.00 -> +25%
            currencyCode = "USD",
        )
        val missingRateHolding = InvestmentHoldingEntity(
            id = 2L,
            name = "Gold MMK",
            kind = InvestmentKind.GOLD,
            quantity = 1.0,
            currentValueMinor = 50_000L,
            costBasisMinor = 50_000L,
            currencyCode = "MMK",
        )
        val lent = LoanCalculator.evaluate(
            LoanWithPayments(LoanEntity(1L, LoanKind.LEND, "Friend", 50_000L, startEpochDay = 100L), emptyList()),
        )
        val borrowed = LoanCalculator.evaluate(
            LoanWithPayments(LoanEntity(2L, LoanKind.BORROW, "Bank", 20_000L, startEpochDay = 100L), emptyList()),
        )

        val nwWithLoans = FiCalculator.computeNetWorth(
            accountsWithBalances = listOf(cash),
            holdings = listOf(usdHolding, missingRateHolding),
            loanSummaries = listOf(lent, borrowed),
            includeLoans = true,
            primaryCurrencyCode = "THB",
            ratesByPairKey = rates,
        )
        assertEquals(350_000L, nwWithLoans.holdingsTotalPrimaryMinor)
        assertEquals(listOf("MMK"), nwWithLoans.missingFxCurrencies)
        // 100_000 + 350_000 + (50_000 - 20_000) = 480_000
        assertEquals(480_000L, nwWithLoans.totalNetWorthMinor)
        assertEquals(25.0, nwWithLoans.holdingValuations.first().unrealizedGainPct!!, 0.01)

        val nwWithoutLoans = FiCalculator.computeNetWorth(
            accountsWithBalances = listOf(cash),
            holdings = listOf(usdHolding),
            loanSummaries = listOf(lent, borrowed),
            includeLoans = false,
            primaryCurrencyCode = "THB",
            ratesByPairKey = rates,
        )
        assertEquals(450_000L, nwWithoutLoans.totalNetWorthMinor)

        // FI standard projection (฿20k/mo expenses -> ฿240k/yr -> ฿6M FI at 4% SWR)
        val proj = FiCalculator.projectFi(
            FiProjectionInput(
                currentNetWorthMinor = 100_000_000L, // ฿1M
                monthlyExpensesMinor = 2_000_000L, // ฿20k
                monthlySavingsMinor = 2_000_000L, // ฿20k
                expectedAnnualReturnPct = 7.0,
                safeWithdrawalRatePct = 4.0,
                currentAge = 30,
                targetFiAge = 50,
            ),
        )
        assertEquals(600_000_000L, proj.fiNumberMinor)
        assertNotNull(proj.yearsToFi)
        assertTrue(proj.yearsToFi!! > 0.0 && proj.yearsToFi!! < 30.0)
        assertNotNull(proj.coastFiNumberMinor)
        assertTrue(proj.coastFiNumberMinor!! < proj.fiNumberMinor!!)

        // Zero expenses & zero savings & 0% return edge cases -> zero NaN/Infinity
        val zeroExp = FiCalculator.projectFi(FiProjectionInput(0L, 0L, 0L, 0.0, 4.0))
        assertNull(zeroExp.fiNumberMinor)
        assertNull(zeroExp.yearsToFi)

        val zeroReturn = FiCalculator.projectFi(FiProjectionInput(0L, 100_000L, 100_000L, 0.0, 4.0))
        assertEquals(25.0, zeroReturn.yearsToFi!!, 0.1)

        val unreachable = FiCalculator.projectFi(FiProjectionInput(0L, 100_000L, -5_000L, 0.0, 4.0))
        assertNull(unreachable.yearsToFi)
        assertFalse(unreachable.isAlreadyFi)
    }

    // ---- 4. CsvImportPresets ----

    @Test
    fun csvImportPresets_detectAndParseMoneyManagerMoneyLoverSpendeeAndAmounts() {
        // BigDecimal amount edge cases
        assertEquals(125_050L, CsvImportPresets.parseCsvAmountMinor("฿1,250.50"))
        assertEquals(-12_050L, CsvImportPresets.parseCsvAmountMinor("฿-120.50"))
        assertEquals(-12_050L, CsvImportPresets.parseCsvAmountMinor("(120.50)"))
        assertEquals(-5_500L, CsvImportPresets.parseCsvAmountMinor("THB -55.00"))
        assertEquals(99_999L, CsvImportPresets.parseCsvAmountMinor("+999.99"))

        // Money Manager preset
        val mmCsv = """
            Date,Account,Category,Subcategory,Note,THB,Income/Expense,Description
            2026-12-20 12:30:00,KBank,Food,Cafe & Coffee,Amazon,75.50,Expense,Iced Latte
        """.trimIndent()
        val mmPreview = BackupRepository.parseCsvPreview(mmCsv)
        val mmPreset = CsvImportPresets.detectPreset(mmPreview.headers)
        assertEquals(CsvImportPreset.MONEY_MANAGER, mmPreset)
        val mmMatch = CsvImportPresets.buildMapping(mmPreview.headers, mmPreset)
        assertTrue(mmMatch.missingHints.isEmpty())
        val mmSummary = CsvImportPresets.buildPreviewSummary(mmPreview, mmMatch.mapping, emptyList())
        assertEquals(1, mmSummary.validRowCount)
        assertEquals(TransactionType.EXPENSE, mmSummary.sampleRows.single().type)
        assertEquals(7_550L, mmSummary.sampleRows.single().amountMinor)
        assertEquals("Cafe & Coffee", mmSummary.sampleRows.single().subCategoryLabel)

        // Money Lover preset (negative = Expense, positive = Income)
        val mlCsv = """
            Date,Amount,Category,Account,Note,Currency
            21/12/2026,-250.00,Food,Cash,Lunch,THB
            22/12/2026,45000.00,Salary,Bank,Dec salary,THB
        """.trimIndent()
        val mlPreview = BackupRepository.parseCsvPreview(mlCsv)
        val mlPreset = CsvImportPresets.detectPreset(mlPreview.headers)
        assertEquals(CsvImportPreset.MONEY_LOVER, mlPreset)
        val mlMatch = CsvImportPresets.buildMapping(mlPreview.headers, mlPreset)
        val mlSummary = CsvImportPresets.buildPreviewSummary(mlPreview, mlMatch.mapping, emptyList())
        assertEquals(2, mlSummary.validRowCount)
        assertEquals(TransactionType.EXPENSE, mlSummary.sampleRows[0].type)
        assertEquals(25_000L, mlSummary.sampleRows[0].amountMinor)
        assertEquals(TransactionType.INCOME, mlSummary.sampleRows[1].type)

        // Spendee preset (with Labels & ISO_OFFSET_DATE_TIME)
        val spCsv = """
            Date,Wallet,Type,Category name,Amount,Currency,Note,Labels
            2026-12-23T09:15:00+07:00,Main Wallet,Expense,Groceries,-320.25,THB,7-Eleven,"daily,snacks"
        """.trimIndent()
        val spPreview = BackupRepository.parseCsvPreview(spCsv)
        val spPreset = CsvImportPresets.detectPreset(spPreview.headers)
        assertEquals(CsvImportPreset.SPENDEE, spPreset)
        val spMatch = CsvImportPresets.buildMapping(spPreview.headers, spPreset)
        assertNotNull(spMatch.mapping.tagIndex)
        val existingTx = listOf(
            TransactionWithDetails(
                TransactionEntity(
                    id = 9L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 32_025L,
                    accountId = 1L,
                    timestampMillis = ZonedDateTime.of(2026, 12, 23, 8, 0, 0, 0, ZoneId.of("Asia/Bangkok")).toInstant().toEpochMilli(),
                ),
            ),
        )
        val spSummary = CsvImportPresets.buildPreviewSummary(
            spPreview,
            spMatch.mapping,
            existingTx,
            zoneId = ZoneId.of("Asia/Bangkok"),
        )
        assertEquals(1, spSummary.potentialDuplicateCount)
        assertTrue(spSummary.sampleRows.single().isPotentialDuplicate)
    }
}

private class InMemoryGroupDao : GroupDao {
    val groups = mutableListOf<GroupEntity>()
    val members = mutableListOf<GroupMemberEntity>()
    val splits = mutableListOf<GroupExpenseSplitEntity>()

    override fun observeAllWithDetails(): Flow<List<GroupWithDetails>> = MutableStateFlow(emptyList())
    override suspend fun getAllGroupsSync(): List<GroupEntity> = groups.toList()
    override suspend fun getAllMembersSync(): List<GroupMemberEntity> = members.toList()
    override suspend fun getAllSplitsSync(): List<GroupExpenseSplitEntity> = splits.toList()
    override suspend fun insertGroup(group: GroupEntity): Long { groups.add(group); return group.id }
    override suspend fun insertAllGroupsReplace(groups: List<GroupEntity>) { this.groups.addAll(groups) }
    override suspend fun updateGroup(group: GroupEntity) = Unit
    override suspend fun deleteGroupById(id: Long) { groups.removeAll { it.id == id } }
    override suspend fun insertMember(member: GroupMemberEntity): Long { members.add(member); return member.id }
    override suspend fun insertAllMembersReplace(members: List<GroupMemberEntity>) { this.members.addAll(members) }
    override suspend fun deleteMemberById(id: Long) { members.removeAll { it.id == id } }
    override suspend fun updateMember(member: GroupMemberEntity) = Unit
    override suspend fun getMembersForGroupSync(groupId: Long): List<GroupMemberEntity> = members.filter { it.groupId == groupId }
    override suspend fun getSplitsForGroupSync(groupId: Long): List<GroupExpenseSplitEntity> = splits.filter { it.groupId == groupId }
    override suspend fun countSplitsPaidByMember(memberId: Long): Int = splits.count { it.paidByMemberId == memberId }
    override suspend fun markAllUnsettledInGroupSettled(groupId: Long) {
        for (i in splits.indices) {
            val row = splits[i]
            if (row.groupId == groupId && !row.isSettled) {
                splits[i] = row.copy(isSettled = true)
            }
        }
    }
    override suspend fun markSplitIdsSettled(ids: List<Long>) = Unit
    override suspend fun deleteSplitsByIds(ids: List<Long>) { splits.removeAll { it.id in ids } }
    override suspend fun insertSplit(split: GroupExpenseSplitEntity): Long { splits.add(split); return split.id }
    override suspend fun insertAllSplitsReplace(splits: List<GroupExpenseSplitEntity>) { this.splits.addAll(splits) }
    override suspend fun updateSplit(split: GroupExpenseSplitEntity) = Unit
    override suspend fun deleteSplitById(id: Long) { splits.removeAll { it.id == id } }
    override suspend fun deleteAllSplits() { splits.clear() }
    override suspend fun deleteAllMembers() { members.clear() }
    override suspend fun deleteAllGroups() { groups.clear() }
}
