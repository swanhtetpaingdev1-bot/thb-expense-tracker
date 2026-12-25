package com.expensetracker.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.CaptureSource
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.GroupWithDetails
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.InvestmentKind
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanKind
import com.expensetracker.app.data.local.entity.LoanWithPayments
import com.expensetracker.app.data.local.entity.MoneyBucket
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.SavingsGoalWithContributions
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.entity.TripEntity
import com.expensetracker.app.data.local.preferences.AutoLockTimeout
import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.data.local.preferences.TextSizeScale
import com.expensetracker.app.data.local.preferences.ThemePalette
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.data.repository.BackupFileInspection
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.BackupRestoreStats
import com.expensetracker.app.data.repository.CaptureIngestResult
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvImportSource
import com.expensetracker.app.data.repository.CsvPreview
import com.expensetracker.app.data.repository.ReceiptLineDraft
import com.expensetracker.app.data.repository.SmartSuggestion
import com.expensetracker.app.data.repository.SplitDraft
import com.expensetracker.app.data.repository.StreakRepository
import com.expensetracker.app.data.repository.StreakSummary
import com.expensetracker.app.domain.capture.LocalAskAnswer
import com.expensetracker.app.domain.capture.LocalAskEngine
import com.expensetracker.app.domain.capture.ReceiptOcrProcessor
import com.expensetracker.app.domain.capture.ReceiptOcrResult
import com.expensetracker.app.domain.capture.ReceiptStorageHelper
import com.expensetracker.app.domain.export.AiSummaryBuilder
import com.expensetracker.app.domain.export.AiSummaryInput
import com.expensetracker.app.domain.export.AiSummaryOptions
import com.expensetracker.app.domain.export.PdfReportExporter
import com.expensetracker.app.domain.theme.ThemeMode
import com.expensetracker.app.domain.finance.BudgetCalculator
import com.expensetracker.app.domain.finance.BudgetStatus
import com.expensetracker.app.domain.finance.CashFlowSummary
import com.expensetracker.app.domain.finance.CatchUpDayStatus
import com.expensetracker.app.domain.finance.CategoryBreakdownRow
import com.expensetracker.app.domain.finance.FiCalculator
import com.expensetracker.app.domain.finance.GroupSettlementCalculator
import com.expensetracker.app.domain.finance.GroupSummary
import com.expensetracker.app.domain.finance.InsightsCalculator
import com.expensetracker.app.domain.finance.LoanCalculator
import com.expensetracker.app.domain.finance.LoanSummary
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyPlanSummary
import com.expensetracker.app.domain.finance.MonthProjection
import com.expensetracker.app.domain.finance.MonthProjectionCalculator
import com.expensetracker.app.domain.finance.NetWorthSummary
import com.expensetracker.app.domain.finance.PayeeStatsCalculator
import com.expensetracker.app.domain.finance.PayeeSummary
import com.expensetracker.app.domain.finance.PeriodReport
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.PeriodWindow
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.PowerScoreCalculator
import com.expensetracker.app.domain.finance.PowerScoreSummary
import com.expensetracker.app.domain.finance.RecurringScheduleCalculator
import com.expensetracker.app.domain.finance.RepeatChargeCandidate
import com.expensetracker.app.domain.finance.ReportCalculator
import com.expensetracker.app.domain.finance.ReportsInsights
import com.expensetracker.app.domain.finance.SubscriptionSummary
import com.expensetracker.app.domain.finance.TotalMoneyCalculator
import com.expensetracker.app.domain.finance.TotalMoneySummary
import com.expensetracker.app.domain.finance.TrailingMonthlyAverages
import com.expensetracker.app.domain.finance.TripSummary
import com.expensetracker.app.domain.finance.TripSummaryCalculator
import com.expensetracker.app.domain.fx.FxConverter
import com.expensetracker.app.domain.reminder.DailyReminderScheduler
import com.expensetracker.app.domain.security.PinAttemptResult
import com.expensetracker.app.domain.security.PinHasher
import com.expensetracker.app.ui.security.AppLockManager
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

data class PeriodParams(
    val type: PeriodType,
    val offset: Int = 0,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
)

data class AppUiState(
    val isPreferencesLoaded: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val formatConfig: MoneyFormatConfig = MoneyFormatConfig(),
    val accountsWithBalances: List<AccountWithBalance> = emptyList(),
    val accountsById: Map<Long, AccountEntity> = emptyMap(),
    val categories: List<CategoryEntity> = emptyList(),
    val categoriesById: Map<Long, CategoryEntity> = emptyMap(),
    val tags: List<TagEntity> = emptyList(),
    val allTransactions: List<TransactionWithDetails> = emptyList(),
    val payeeSuggestions: List<String> = emptyList(),
    val expenseSmartSuggestions: List<SmartSuggestion> = emptyList(),
    val incomeSmartSuggestions: List<SmartSuggestion> = emptyList(),
    val streakSummary: StreakSummary = StreakSummary(),
    val homeWindow: PeriodWindow = PeriodWindowCalculator.compute(PeriodType.MONTH, 0),
    val homeCashFlow: CashFlowSummary = CashFlowSummary(),
    val homeCarryOverMinor: Long = 0L,
    val homeBreakdown: List<CategoryBreakdownRow> = emptyList(),
    val homeTransactions: List<TransactionWithDetails> = emptyList(),
    val homeMonthProjection: MonthProjection? = null,
    val reportWindow: PeriodWindow = PeriodWindowCalculator.compute(PeriodType.MONTH, 0),
    val reportTransactions: List<TransactionWithDetails> = emptyList(),
    val periodReport: PeriodReport = PeriodReport(CashFlowSummary(), emptyList(), null),
    // Phase 2A planning state
    val budgetStatuses: List<BudgetStatus> = emptyList(),
    val moneyPlanSummary: MoneyPlanSummary? = null,
    val recurringRules: List<RecurringRuleEntity> = emptyList(),
    val subscriptionSummary: SubscriptionSummary = SubscriptionSummary(0, 0L, 0L),
    val savingsGoals: List<SavingsGoalWithContributions> = emptyList(),
    val loanSummaries: List<LoanSummary> = emptyList(),
    // Phase 2B FX, Trips, Payees & Insights state
    val fxRates: List<FxRateCacheEntity> = emptyList(),
    val fxRatesByPairKey: Map<String, FxRateCacheEntity> = emptyMap(),
    val secondaryCurrencyRate: Double? = null,
    val tripSummaries: List<TripSummary> = emptyList(),
    val payeeSummaries: List<PayeeSummary> = emptyList(),
    val reportInsights: ReportsInsights = ReportsInsights(),
    // Phase 3A Capture & Auto-Log state
    val pendingCaptures: List<PendingCaptureEntity> = emptyList(),
    val autoLogRules: List<AutoLogRuleEntity> = emptyList(),
    // Phase 3B Power Score, Catch-up Week, Groups & FI/Net Worth state
    val powerScoreSummary: PowerScoreSummary = PowerScoreSummary(),
    val catchUpWeek: List<CatchUpDayStatus> = emptyList(),
    val unloggedRecentDaysCount: Int = 0,
    val groupSummaries: List<GroupSummary> = emptyList(),
    val investmentHoldings: List<InvestmentHoldingEntity> = emptyList(),
    val totalMoneySummary: TotalMoneySummary = TotalMoneySummary(),
    val hasInvestmentsOrOpenLoans: Boolean = false,
    val netWorthSummary: NetWorthSummary = NetWorthSummary(),
    val trailingMonthlyAverages: TrailingMonthlyAverages = TrailingMonthlyAverages(),
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.getInstance(application)

    private val activeDate = MutableStateFlow(LocalDate.now())
    private val homeParams = MutableStateFlow(PeriodParams(PeriodType.MONTH, 0))
    private val reportParams = MutableStateFlow(PeriodParams(PeriodType.MONTH, 0))

    init {
        viewModelScope.launch {
            container.ensureSeeded()
            val logged = container.recurringRepository.processDueAutoLogRules()
            if (logged > 0) {
                container.checkAndNotifyBudgetAlerts()
            }
            container.streakRepository.reconcileStreakFreezes(container.preferencesRepository)
            val prefs = container.preferencesRepository.current()
            if (!prefs.secondaryCurrencyCode.isNullOrBlank()) {
                container.fxRateRepository.refreshIfStale(prefs.currencyCode)
            }
        }
    }

    private data class CoreData(
        val prefs: UserPreferences,
        val accounts: List<AccountWithBalance>,
        val categories: List<CategoryEntity>,
        val tags: List<TagEntity>,
        val transactions: List<TransactionWithDetails>,
    )

    private data class AuxData(
        val checkIns: List<DailyCheckInEntity>,
        val payees: List<String>,
        val expSuggestions: List<SmartSuggestion>,
        val incSuggestions: List<SmartSuggestion>,
    )

    private data class PlanData(
        val budgets: List<BudgetEntity>,
        val recurringRules: List<RecurringRuleEntity>,
        val goals: List<SavingsGoalWithContributions>,
        val loans: List<LoanWithPayments>,
    )

    private data class TravelFxData(
        val trips: List<TripEntity>,
        val fxRates: List<FxRateCacheEntity>,
        val pendingCaptures: List<PendingCaptureEntity>,
        val autoLogRules: List<AutoLogRuleEntity>,
    )

    private data class ExtrasData(
        val travelFx: TravelFxData,
        val groups: List<GroupWithDetails>,
        val holdings: List<InvestmentHoldingEntity>,
    )

    private val coreFlow = combine(
        container.preferencesRepository.preferencesFlow,
        container.accountRepository.observeAccountsWithBalances(),
        container.categoryRepository.observeCategories(),
        container.transactionRepository.observeAllTags(),
        container.transactionRepository.observeAllTransactionsWithDetails(),
    ) { prefs, accounts, categories, tags, transactions ->
        CoreData(prefs, accounts, categories, tags, transactions)
    }

    private val auxFlow = combine(
        container.streakRepository.observeAllCheckIns(),
        container.transactionRepository.observeRecentPayees(),
        container.transactionRepository.observeSmartSuggestions(TransactionType.EXPENSE),
        container.transactionRepository.observeSmartSuggestions(TransactionType.INCOME),
    ) { checkIns, payees, expSug, incSug ->
        AuxData(checkIns, payees, expSug, incSug)
    }

    private val planFlow = combine(
        container.budgetRepository.observeBudgets(),
        container.recurringRepository.observeRules(),
        container.savingsGoalRepository.observeGoals(),
        container.loanRepository.observeLoans(),
    ) { budgets, rules, goals, loans ->
        PlanData(budgets, rules, goals, loans)
    }

    private val travelFxFlow = combine(
        container.tripRepository.observeTrips(),
        container.fxRateRepository.observeRates(),
        container.captureRepository.observePendingCaptures(),
        container.captureRepository.observeAutoLogRules(),
    ) { trips, fx, pendingCaptures, autoLogRules ->
        TravelFxData(trips, fx, pendingCaptures, autoLogRules)
    }

    private val extrasFlow = combine(
        travelFxFlow,
        container.groupRepository.observeGroupsWithDetails(),
        container.investmentHoldingRepository.observeHoldings(),
    ) { travelFx, groups, holdings ->
        ExtrasData(travelFx, groups, holdings)
    }

    private val periodFlow = combine(activeDate, homeParams, reportParams) { date, hParams, rParams ->
        Triple(date, hParams, rParams)
    }

    val uiState: StateFlow<AppUiState> = combine(
        coreFlow,
        auxFlow,
        planFlow,
        extrasFlow,
        periodFlow,
    ) { core, aux, plan, extras, (today, hParams, rParams) ->
        val travelFx = extras.travelFx
        val zoneId = ZoneId.systemDefault()
        val fixedClock = Clock.fixed(today.atStartOfDay(zoneId).toInstant(), zoneId)

        val homeWin = PeriodWindowCalculator.compute(
            type = hParams.type,
            offset = hParams.offset,
            customStartMillis = hParams.customStartMillis,
            customEndMillis = hParams.customEndMillis,
            clock = fixedClock,
            zoneId = zoneId,
        )
        val reportWin = PeriodWindowCalculator.compute(
            type = rParams.type,
            offset = rParams.offset,
            customStartMillis = rParams.customStartMillis,
            customEndMillis = rParams.customEndMillis,
            clock = fixedClock,
            zoneId = zoneId,
        )

        val categoriesById = core.categories.associateBy { it.id }
        val accountsById = core.accounts.associate { it.account.id to it.account }

        val homeTx = core.transactions.filter {
            it.transaction.timestampMillis in homeWin.range.startInclusive until homeWin.range.endExclusive
        }
        val homeCashFlow = ReportCalculator.computeCashFlow(homeTx)
        val homeBreakdown = ReportCalculator.computeExpenseBreakdown(homeTx, categoriesById)

        val carryOver = if (core.prefs.carryOverBalance && homeWin.type != PeriodType.ALL_TIME) {
            val openingTotal = core.accounts.filter { !it.account.isArchived }.sumOf { it.account.openingBalanceMinor }
            val priorTx = core.transactions.filter { it.transaction.timestampMillis < homeWin.range.startInclusive }
            val priorFlow = ReportCalculator.computeCashFlow(priorTx)
            openingTotal + priorFlow.netSavingsMinor
        } else {
            0L
        }

        val currentMonthRange = PeriodWindowCalculator.monthRange(YearMonth.from(today), zoneId)
        val currentMonthTx = core.transactions.filter {
            it.transaction.timestampMillis in currentMonthRange.startInclusive until currentMonthRange.endExclusive
        }

        val monthProjection = if (homeWin.isCurrentMonth) {
            val prevMonthRange = PeriodWindowCalculator.monthRange(YearMonth.from(today).minusMonths(1), zoneId)
            val prevMonthTx = core.transactions.filter {
                it.transaction.timestampMillis in prevMonthRange.startInclusive until prevMonthRange.endExclusive
            }
            val lastMonthNet = ReportCalculator.computeCashFlow(prevMonthTx).netExpenseMinor
            MonthProjectionCalculator.calculate(
                currentMonthNetExpenseMinor = homeCashFlow.netExpenseMinor,
                lastMonthNetExpenseMinor = lastMonthNet,
                today = today,
            )
        } else {
            null
        }

        val reportTx = core.transactions.filter {
            it.transaction.timestampMillis in reportWin.range.startInclusive until reportWin.range.endExclusive
        }
        val prevReportTx = reportWin.previousComparisonRange?.let { prevRange ->
            core.transactions.filter {
                it.transaction.timestampMillis in prevRange.startInclusive until prevRange.endExclusive
            }
        }
        val report = ReportCalculator.buildReport(reportTx, prevReportTx, categoriesById)

        val budgetStatuses = plan.budgets.map { budget ->
            BudgetCalculator.evaluateBudget(
                budget = budget,
                transactions = core.transactions,
                categoriesById = categoriesById,
                today = today,
                zoneId = zoneId,
            )
        }
        val moneyPlanSummary = BudgetCalculator.computeMoneyPlan(
            prefs = core.prefs.moneyPlan,
            monthTransactions = currentMonthTx,
            budgetStatuses = budgetStatuses,
            activeRecurringRules = plan.recurringRules.filter { !it.isPaused },
            activeLoans = plan.loans.filter { !it.loan.isClosed },
            categoriesById = categoriesById,
            today = today,
        )
        val subscriptionSummary = RecurringScheduleCalculator.summarizeSubscriptions(plan.recurringRules)
        val loanSummaries = plan.loans.map { LoanCalculator.evaluate(it, today) }

        val ratesByKey = travelFx.fxRates.associateBy { it.pairKey }
        val secondaryRate = core.prefs.secondaryCurrencyCode?.let { sec ->
            ratesByKey[FxConverter.pairKey(core.prefs.currencyCode, sec)]?.rate
        }
        val tripSummaries = travelFx.trips.map { trip ->
            TripSummaryCalculator.summarize(
                trip = trip,
                allTransactions = core.transactions,
                primaryCurrencyCode = core.prefs.currencyCode,
                ratesByPairKey = ratesByKey,
            )
        }
        val payeeSummaries = PayeeStatsCalculator.buildSummaries(core.transactions)
        val reportInsights = InsightsCalculator.compute(
            allTransactions = core.transactions,
            currentPeriodTransactions = reportTx,
            previousPeriodTransactions = prevReportTx,
            budgetStatuses = budgetStatuses,
            existingRecurringRules = plan.recurringRules,
            categoriesById = categoriesById,
            today = today,
            zoneId = zoneId,
        )

        val fmtConfig = MoneyFormatConfig(
            currencySymbol = core.prefs.currencySymbol,
            decimalMode = core.prefs.decimalMode,
            hideBalances = core.prefs.hideBalances,
        )

        val todayEpochDay = today.toEpochDay()
        val powerScoreSummary = PowerScoreCalculator.evaluate(
            checkIns = aux.checkIns,
            totalTransactions = core.transactions.size,
            totalBudgets = plan.budgets.size,
            totalGoals = plan.goals.size,
            receiptTransactionsCount = core.transactions.count { !it.transaction.receiptImagePath.isNullOrBlank() },
            freezesAvailable = core.prefs.streakFreezeCount,
            usedFreezeDays = core.prefs.streakFreezeUsedDays,
            todayEpochDay = todayEpochDay,
        )
        val streakSummary = StreakSummary(
            currentStreakDays = powerScoreSummary.currentStreakDays,
            powerScore = powerScoreSummary.score,
            todayLoggedCount = powerScoreSummary.todayLoggedCount,
            todayMarkedNothingSpent = powerScoreSummary.todayMarkedNothingSpent,
        )
        val catchUpWeek = PowerScoreCalculator.buildCatchUpWeek(
            checkIns = aux.checkIns,
            transactions = core.transactions,
            usedFreezeDays = core.prefs.streakFreezeUsedDays,
            today = today,
            zoneId = zoneId,
        )
        val unloggedRecentDaysCount = catchUpWeek.count { it.isUnlogged }

        val groupSummaries = extras.groups.map { GroupSettlementCalculator.summarizeGroup(it) }
        val totalMoneySummary = TotalMoneyCalculator.compute(
            accountsWithBalances = core.accounts,
            primaryCurrencyCode = core.prefs.currencyCode,
            ratesByPairKey = ratesByKey,
        )
        val hasInvestmentsOrOpenLoans = extras.holdings.isNotEmpty() || plan.loans.any { !it.loan.isClosed }
        val netWorthSummary = FiCalculator.computeNetWorth(
            accountsWithBalances = core.accounts,
            holdings = extras.holdings,
            loanSummaries = loanSummaries,
            includeLoans = core.prefs.fiIncludeLoansInNetWorth,
            primaryCurrencyCode = core.prefs.currencyCode,
            ratesByPairKey = ratesByKey,
        )
        val trailingAverages = FiCalculator.estimateTrailingMonthlyAverages(
            transactions = core.transactions,
            today = today,
            zoneId = zoneId,
            maxMonths = 3,
        )

        AppUiState(
            isPreferencesLoaded = true,
            preferences = core.prefs,
            formatConfig = fmtConfig,
            accountsWithBalances = core.accounts,
            accountsById = accountsById,
            categories = core.categories,
            categoriesById = categoriesById,
            tags = core.tags,
            allTransactions = core.transactions,
            payeeSuggestions = aux.payees,
            expenseSmartSuggestions = aux.expSuggestions,
            incomeSmartSuggestions = aux.incSuggestions,
            streakSummary = streakSummary,
            homeWindow = homeWin,
            homeCashFlow = homeCashFlow,
            homeCarryOverMinor = carryOver,
            homeBreakdown = homeBreakdown,
            homeTransactions = homeTx,
            homeMonthProjection = monthProjection,
            reportWindow = reportWin,
            reportTransactions = reportTx,
            periodReport = report,
            budgetStatuses = budgetStatuses,
            moneyPlanSummary = moneyPlanSummary,
            recurringRules = plan.recurringRules,
            subscriptionSummary = subscriptionSummary,
            savingsGoals = plan.goals,
            loanSummaries = loanSummaries,
            fxRates = travelFx.fxRates,
            fxRatesByPairKey = ratesByKey,
            secondaryCurrencyRate = secondaryRate,
            tripSummaries = tripSummaries,
            payeeSummaries = payeeSummaries,
            reportInsights = reportInsights,
            pendingCaptures = travelFx.pendingCaptures,
            autoLogRules = travelFx.autoLogRules,
            powerScoreSummary = powerScoreSummary,
            catchUpWeek = catchUpWeek,
            unloggedRecentDaysCount = unloggedRecentDaysCount,
            groupSummaries = groupSummaries,
            investmentHoldings = extras.holdings,
            totalMoneySummary = totalMoneySummary,
            hasInvestmentsOrOpenLoans = hasInvestmentsOrOpenLoans,
            netWorthSummary = netWorthSummary,
            trailingMonthlyAverages = trailingAverages,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(),
    )

    fun refreshToday() {
        val now = LocalDate.now()
        if (activeDate.value != now) activeDate.value = now
        viewModelScope.launch {
            val logged = container.recurringRepository.processDueAutoLogRules(today = now)
            if (logged > 0) container.checkAndNotifyBudgetAlerts(today = now)
            container.streakRepository.reconcileStreakFreezes(container.preferencesRepository, today = now)
        }
    }

    fun setHomePeriodMode(type: PeriodType) {
        homeParams.value = PeriodParams(type = type, offset = 0)
    }

    fun setHomeCustomRange(startMillis: Long, endMillis: Long) {
        homeParams.value = PeriodParams(PeriodType.CUSTOM, 0, startMillis, endMillis)
    }

    fun shiftHomePeriod(delta: Int) {
        val cur = homeParams.value
        val next = (cur.offset + delta).coerceAtMost(0)
        homeParams.value = cur.copy(offset = next)
    }

    fun setReportPeriodMode(type: PeriodType) {
        reportParams.value = PeriodParams(type = type, offset = 0)
    }

    fun setReportCustomRange(startMillis: Long, endMillis: Long) {
        reportParams.value = PeriodParams(PeriodType.CUSTOM, 0, startMillis, endMillis)
    }

    fun shiftReportPeriod(delta: Int) {
        val cur = reportParams.value
        val next = (cur.offset + delta).coerceAtMost(0)
        reportParams.value = cur.copy(offset = next)
    }

    fun toggleHideBalances() {
        viewModelScope.launch { container.preferencesRepository.toggleHideBalances() }
    }

    fun markNothingSpentToday() {
        viewModelScope.launch {
            container.streakRepository.markNothingSpentToday()
            container.streakRepository.reconcileStreakFreezes(container.preferencesRepository)
        }
    }

    fun toggleNothingSpentForDate(date: LocalDate, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val updated = container.streakRepository.toggleNothingSpentForDate(date)
            container.streakRepository.reconcileStreakFreezes(container.preferencesRepository)
            onResult(updated)
        }
    }

    fun saveTransaction(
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
        isSplit: Boolean,
        splits: List<SplitDraft>,
        tagIds: List<Long>,
        transferFeeMinor: Long = 0L,
        originalCurrencyCode: String? = null,
        originalAmountMinor: Long? = null,
        exchangeRate: Double? = null,
        tripId: Long? = null,
        receiptImagePath: String? = null,
        receiptLineItems: List<ReceiptLineDraft> = emptyList(),
        approveCaptureId: Long? = null,
        onResult: (Result<Long>) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            val accountsById = uiState.value.accountsById
            val result = container.transactionRepository.saveTransaction(
                existingId = existingId,
                previousTimestampMillis = previousTimestampMillis,
                type = type,
                amountMinor = amountMinor,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                subCategoryId = subCategoryId,
                refundForCategoryId = refundForCategoryId,
                payeeName = payeeName,
                note = note,
                timestampMillis = timestampMillis,
                hasTime = hasTime,
                currencyCode = prefs.currencyCode,
                isSplit = isSplit,
                splits = splits,
                tagIds = tagIds,
                transferFeeMinor = transferFeeMinor,
                fromAccountName = accountsById[accountId]?.name,
                toAccountName = toAccountId?.let { accountsById[it]?.name },
                originalCurrencyCode = originalCurrencyCode,
                originalAmountMinor = originalAmountMinor,
                exchangeRate = exchangeRate,
                tripId = tripId,
                receiptImagePath = receiptImagePath,
                receiptLineItems = receiptLineItems,
            )
            if (result.isSuccess && approveCaptureId != null) {
                container.captureRepository.markCaptureApprovedAfterEdit(approveCaptureId)
            }
            onResult(result)
        }
    }

    fun deleteTransaction(detail: TransactionWithDetails, deleteReceiptFile: Boolean = true) {
        viewModelScope.launch { container.transactionRepository.deleteTransaction(detail, deleteReceiptFile) }
    }

    fun restoreTransaction(detail: TransactionWithDetails) {
        viewModelScope.launch { container.transactionRepository.restoreTransaction(detail) }
    }

    // --- Phase 3A Actions: Capture, Notification Auto-Log, Receipt OCR & Local Ask ---

    fun askLocalFinance(query: String): LocalAskAnswer {
        val snap = uiState.value
        return LocalAskEngine.answer(
            query = query,
            transactions = snap.allTransactions,
            categoriesById = snap.categoriesById,
            formatConfig = snap.formatConfig,
            today = activeDate.value,
        )
    }

    fun ingestPastedOrSharedText(
        rawText: String,
        source: CaptureSource,
        onResult: (CaptureIngestResult) -> Unit,
    ) {
        viewModelScope.launch {
            container.ensureSeeded()
            onResult(container.captureRepository.ingestText(rawText = rawText, source = source))
        }
    }

    fun importAndScanReceiptUri(
        sourceUri: Uri,
        tempCameraFile: File? = null,
        source: CaptureSource = CaptureSource.RECEIPT,
        queueCapture: Boolean = false,
        onResult: (Result<Pair<String, ReceiptOcrResult?>>) -> Unit,
    ) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val importRes = ReceiptStorageHelper.importAndCompressReceipt(
                context = app,
                sourceUri = sourceUri,
                tempCameraFileToDelete = tempCameraFile,
            )
            val relativePath = importRes.getOrElse { err ->
                onResult(Result.failure(err))
                return@launch
            }
            val file = ReceiptStorageHelper.resolveReceiptFile(app, relativePath)
            val ocrResult = if (file != null) {
                ReceiptOcrProcessor.recognizeFile(app, file).getOrNull()
            } else {
                null
            }
            if (queueCapture) {
                container.ensureSeeded()
                container.captureRepository.queueReceiptCapture(
                    receiptImagePath = relativePath,
                    ocrResult = ocrResult,
                    source = source,
                )
            }
            onResult(Result.success(relativePath to ocrResult))
        }
    }

    fun scanExistingReceipt(
        relativePath: String,
        onResult: (Result<ReceiptOcrResult>) -> Unit,
    ) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val file = ReceiptStorageHelper.resolveReceiptFile(app, relativePath)
            if (file == null) {
                onResult(Result.failure(IllegalStateException("Receipt image file is not available on this device")))
                return@launch
            }
            onResult(ReceiptOcrProcessor.recognizeFile(app, file))
        }
    }

    fun approvePendingCapture(
        capture: PendingCaptureEntity,
        onResult: (Result<Long>) -> Unit,
    ) {
        viewModelScope.launch { onResult(container.captureRepository.approveCapture(capture)) }
    }

    fun mergePendingCaptureAsDuplicate(
        capture: PendingCaptureEntity,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch { onResult(container.captureRepository.mergeCaptureAsDuplicate(capture)) }
    }

    fun ignorePendingCapture(capture: PendingCaptureEntity) {
        viewModelScope.launch { container.captureRepository.ignoreCapture(capture) }
    }

    fun neverAutoLogMerchant(
        capture: PendingCaptureEntity,
        onResult: (Result<AutoLogRuleEntity>) -> Unit,
    ) {
        viewModelScope.launch { onResult(container.captureRepository.neverAutoLogMerchant(capture)) }
    }

    fun saveAutoLogRule(
        existingId: Long = 0L,
        packageName: String?,
        merchantPattern: String,
        action: AutoLogAction,
        defaultCategoryId: Long?,
        defaultSubCategoryId: Long? = null,
        defaultAccountId: Long?,
        isEnabled: Boolean = true,
        onResult: (Result<AutoLogRuleEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.captureRepository.saveAutoLogRule(
                    existingId = existingId,
                    packageName = packageName,
                    merchantPattern = merchantPattern,
                    action = action,
                    defaultCategoryId = defaultCategoryId,
                    defaultSubCategoryId = defaultSubCategoryId,
                    defaultAccountId = defaultAccountId,
                    isEnabled = isEnabled,
                ),
            )
        }
    }

    fun toggleAutoLogRuleEnabled(rule: AutoLogRuleEntity, enabled: Boolean) {
        viewModelScope.launch { container.captureRepository.toggleRuleEnabled(rule, enabled) }
    }

    fun deleteAutoLogRule(ruleId: Long) {
        viewModelScope.launch { container.captureRepository.deleteAutoLogRule(ruleId) }
    }

    fun setDuplicateWindowMinutes(minutes: Int) {
        viewModelScope.launch { container.preferencesRepository.setDuplicateWindowMinutes(minutes) }
    }

    fun createTag(name: String, onResult: (Result<TagEntity>) -> Unit) {
        viewModelScope.launch { onResult(container.transactionRepository.createTag(name)) }
    }

    fun createCategory(
        name: String,
        type: CategoryType,
        parentCategoryId: Long?,
        iconName: String,
        colorHex: String,
        onResult: (Result<CategoryEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.categoryRepository.createCategory(name, type, parentCategoryId, iconName, colorHex))
        }
    }

    fun updateCategory(
        id: Long,
        name: String,
        iconName: String,
        colorHex: String,
        onResult: (Result<CategoryEntity>) -> Unit,
    ) {
        viewModelScope.launch { onResult(container.categoryRepository.updateCategory(id, name, iconName, colorHex)) }
    }

    fun moveCategory(id: Long, moveUp: Boolean) {
        viewModelScope.launch { container.categoryRepository.moveCategory(id, moveUp) }
    }

    fun toggleWidgetPin(id: Long, onResult: (Result<Boolean>) -> Unit) {
        viewModelScope.launch { onResult(container.categoryRepository.toggleWidgetPin(id)) }
    }

    fun deleteCategory(id: Long, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.categoryRepository.deleteCategory(id)) }
    }

    fun createAccount(
        name: String,
        type: AccountType,
        openingBalanceMinor: Long,
        iconName: String,
        colorHex: String,
        isPot: Boolean = false,
        onResult: (Result<AccountEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            onResult(
                container.accountRepository.createAccount(
                    name = name,
                    type = type,
                    openingBalanceMinor = openingBalanceMinor,
                    currencyCode = prefs.currencyCode,
                    iconName = iconName,
                    colorHex = colorHex,
                    isPot = isPot,
                ),
            )
        }
    }

    fun updateAccount(account: AccountEntity, onResult: (Result<AccountEntity>) -> Unit) {
        viewModelScope.launch { onResult(container.accountRepository.updateAccount(account)) }
    }

    fun archiveAccount(id: Long, archived: Boolean, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.accountRepository.setArchived(id, archived)) }
    }

    // --- Phase 2A Actions ---

    fun saveBudget(
        existingId: Long = 0L,
        name: String,
        categoryId: Long?,
        subCategoryId: Long?,
        periodType: BudgetPeriodType,
        limitMinor: Long,
        monthlyOverrides: Map<String, Long>,
        rolloverEnabled: Boolean,
        startDayOfMonth: Int,
        onResult: (Result<BudgetEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            val res = container.budgetRepository.saveBudget(
                existingId = existingId,
                name = name,
                categoryId = categoryId,
                subCategoryId = subCategoryId,
                periodType = periodType,
                limitMinor = limitMinor,
                monthlyOverrides = monthlyOverrides,
                rolloverEnabled = rolloverEnabled,
                startDayOfMonth = startDayOfMonth,
            )
            if (res.isSuccess) container.checkAndNotifyBudgetAlerts()
            onResult(res)
        }
    }

    fun deleteBudget(id: Long, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.budgetRepository.deleteBudget(id)) }
    }

    fun setMoneyPlanSplit(needsPct: Int, wantsPct: Int, savingsPct: Int) {
        viewModelScope.launch { container.preferencesRepository.setMoneyPlanSplit(needsPct, wantsPct, savingsPct) }
    }

    fun setCategoryBucket(categoryId: Long, bucket: MoneyBucket) {
        viewModelScope.launch { container.preferencesRepository.setCategoryBucket(categoryId, bucket) }
    }

    fun setSafeToSpendEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setSafeToSpendEnabled(enabled) }
    }

    fun saveRecurringRule(
        existingId: Long = 0L,
        type: TransactionType,
        amountMinor: Long,
        accountId: Long,
        toAccountId: Long? = null,
        categoryId: Long?,
        subCategoryId: Long?,
        payeeName: String?,
        note: String?,
        frequency: RecurringFrequency,
        intervalCount: Int,
        nextDueEpochDay: Long,
        endEpochDay: Long? = null,
        isSubscription: Boolean,
        reminderDaysBefore: Int,
        isPaused: Boolean,
        autoLog: Boolean,
        backfillPastOccurrences: Boolean,
        onResult: (Result<RecurringRuleEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            val res = container.recurringRepository.saveRule(
                existingId = existingId,
                type = type,
                amountMinor = amountMinor,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                subCategoryId = subCategoryId,
                payeeName = payeeName,
                note = note,
                frequency = frequency,
                intervalCount = intervalCount,
                nextDueEpochDay = nextDueEpochDay,
                endEpochDay = endEpochDay,
                isSubscription = isSubscription,
                reminderDaysBefore = reminderDaysBefore,
                isPaused = isPaused,
                autoLog = autoLog,
                currencyCode = prefs.currencyCode,
                backfillPastOccurrences = backfillPastOccurrences,
            )
            if (res.isSuccess) container.checkAndNotifyBudgetAlerts()
            onResult(res)
        }
    }

    fun createRuleFromRepeatCharge(
        candidate: RepeatChargeCandidate,
        onResult: (Result<RecurringRuleEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            val nextDue = RecurringScheduleCalculator.nextOccurrence(
                date = LocalDate.now(),
                frequency = candidate.suggestedFrequency,
                intervalCount = 1,
            ).toEpochDay()
            onResult(
                container.recurringRepository.saveRule(
                    type = TransactionType.EXPENSE,
                    amountMinor = candidate.typicalAmountMinor,
                    accountId = candidate.accountId,
                    categoryId = candidate.categoryId,
                    subCategoryId = null,
                    payeeName = candidate.payeeName,
                    note = "Detected repeat charge",
                    frequency = candidate.suggestedFrequency,
                    intervalCount = 1,
                    nextDueEpochDay = nextDue,
                    isSubscription = true,
                    reminderDaysBefore = 1,
                    isPaused = false,
                    autoLog = false,
                    currencyCode = prefs.currencyCode,
                ),
            )
        }
    }

    fun toggleRecurringPaused(ruleId: Long, paused: Boolean) {
        viewModelScope.launch { container.recurringRepository.setPaused(ruleId, paused) }
    }

    fun backfillRecurringRule(ruleId: Long, startEpochDay: Long, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val res = container.recurringRepository.backfillRule(ruleId, startEpochDay)
            if (res.isSuccess) container.checkAndNotifyBudgetAlerts()
            onResult(res)
        }
    }

    fun deleteRecurringRule(ruleId: Long) {
        viewModelScope.launch { container.recurringRepository.deleteRule(ruleId) }
    }

    fun saveSavingsGoal(
        existingId: Long = 0L,
        name: String,
        targetMinor: Long,
        targetEpochDay: Long?,
        linkedAccountId: Long?,
        colorHex: String,
        iconName: String,
        onResult: (Result<SavingsGoalEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.savingsGoalRepository.saveGoal(
                    existingId = existingId,
                    name = name,
                    targetMinor = targetMinor,
                    targetEpochDay = targetEpochDay,
                    linkedAccountId = linkedAccountId,
                    colorHex = colorHex,
                    iconName = iconName,
                ),
            )
        }
    }

    fun addGoalContribution(goalId: Long, amountMinor: Long, note: String?, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.savingsGoalRepository.addContribution(goalId, amountMinor, note)) }
    }

    fun moveSavingsGoal(goalId: Long, moveUp: Boolean) {
        viewModelScope.launch { container.savingsGoalRepository.moveGoal(goalId, moveUp) }
    }

    fun deleteSavingsGoal(goalId: Long) {
        viewModelScope.launch { container.savingsGoalRepository.deleteGoal(goalId) }
    }

    fun saveLoan(
        existingId: Long = 0L,
        kind: LoanKind,
        counterpartyName: String,
        principalMinor: Long,
        interestRateAnnualPct: Double?,
        monthlyPaymentMinor: Long?,
        dueDayOfMonth: Int?,
        dueEpochDay: Long?,
        startEpochDay: Long,
        note: String?,
        reminderEnabled: Boolean,
        onResult: (Result<LoanEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.loanRepository.saveLoan(
                    existingId = existingId,
                    kind = kind,
                    counterpartyName = counterpartyName,
                    principalMinor = principalMinor,
                    interestRateAnnualPct = interestRateAnnualPct,
                    monthlyPaymentMinor = monthlyPaymentMinor,
                    dueDayOfMonth = dueDayOfMonth,
                    dueEpochDay = dueEpochDay,
                    startEpochDay = startEpochDay,
                    note = note,
                    reminderEnabled = reminderEnabled,
                ),
            )
        }
    }

    fun recordLoanPayment(
        loanId: Long,
        amountMinor: Long,
        principalPortionMinor: Long,
        interestPortionMinor: Long,
        accountIdForTransaction: Long?,
        note: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            onResult(
                container.loanRepository.recordPayment(
                    loanId = loanId,
                    amountMinor = amountMinor,
                    principalPortionMinor = principalPortionMinor,
                    interestPortionMinor = interestPortionMinor,
                    accountIdForTransaction = accountIdForTransaction,
                    currencyCode = prefs.currencyCode,
                    note = note,
                ),
            )
        }
    }

    fun toggleLoanClosed(loanId: Long, closed: Boolean) {
        viewModelScope.launch { container.loanRepository.setClosed(loanId, closed) }
    }

    fun deleteLoan(loanId: Long) {
        viewModelScope.launch { container.loanRepository.deleteLoan(loanId) }
    }

    // --- Phase 2B Actions: FX, Trips, Payees, PDF Export ---

    fun setSecondaryCurrencyCode(code: String?) {
        viewModelScope.launch {
            container.preferencesRepository.setSecondaryCurrencyCode(code)
            if (!code.isNullOrBlank()) {
                val prefs = container.preferencesRepository.current()
                container.fxRateRepository.refreshIfStale(prefs.currencyCode)
            }
        }
    }

    fun refreshFxRates(onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            onResult(container.fxRateRepository.refreshRates(prefs.currencyCode))
        }
    }

    fun saveManualFxRate(quoteCurrency: String, primaryPerOneForeign: BigDecimal, onResult: (Result<FxRateCacheEntity>) -> Unit) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
            onResult(container.fxRateRepository.saveManualRate(prefs.currencyCode, quoteCurrency, primaryPerOneForeign))
        }
    }

    fun deleteManualFxOverride(pairKey: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.fxRateRepository.deleteManualOverride(pairKey)) }
    }

    fun saveTrip(
        existingId: Long = 0L,
        name: String,
        currencyCode: String,
        startEpochDay: Long,
        endEpochDay: Long,
        budgetMinor: Long?,
        isActive: Boolean,
        note: String?,
        onResult: (Result<TripEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.tripRepository.saveTrip(
                    existingId = existingId,
                    name = name,
                    currencyCode = currencyCode,
                    startEpochDay = startEpochDay,
                    endEpochDay = endEpochDay,
                    budgetMinor = budgetMinor,
                    isActive = isActive,
                    note = note,
                ),
            )
        }
    }

    fun toggleTripActive(trip: TripEntity, active: Boolean) {
        viewModelScope.launch { container.tripRepository.setActive(trip, active) }
    }

    fun deleteTrip(tripId: Long) {
        viewModelScope.launch { container.tripRepository.deleteTrip(tripId) }
    }

    fun renamePayee(oldName: String, newName: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.payeeRepository.renamePayee(oldName, newName)) }
    }

    fun mergePayees(sourceNames: List<String>, targetName: String, onResult: (Result<Int>) -> Unit) {
        viewModelScope.launch { onResult(container.payeeRepository.mergePayees(sourceNames, targetName)) }
    }

    fun exportPdfReportToUri(
        uri: Uri,
        useCurrentReportPeriod: Boolean = true,
        onResult: (Result<Int>) -> Unit,
    ) {
        viewModelScope.launch {
            val snap = uiState.value
            val label = if (useCurrentReportPeriod) snap.reportWindow.label else "All Time"
            val txs = if (useCurrentReportPeriod) snap.reportTransactions else snap.allTransactions
            val report = if (useCurrentReportPeriod) {
                snap.periodReport
            } else {
                ReportCalculator.buildReport(snap.allTransactions, null, snap.categoriesById)
            }
            onResult(
                PdfReportExporter.exportToUri(
                    context = getApplication(),
                    uri = uri,
                    periodLabel = label,
                    report = report,
                    transactions = txs,
                    accountsById = snap.accountsById,
                    categoriesById = snap.categoriesById,
                    formatConfig = snap.formatConfig,
                ),
            )
        }
    }

    // --- Settings & Portability Actions ---

    fun setHomeLayoutMode(mode: HomeLayoutMode) {
        viewModelScope.launch { container.preferencesRepository.setHomeLayoutMode(mode) }
    }

    fun setCarryOverBalance(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setCarryOverBalance(enabled) }
    }

    fun setCurrency(code: String, symbol: String) {
        viewModelScope.launch {
            container.preferencesRepository.setCurrency(code, symbol)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setDecimalMode(mode: DecimalMode) {
        viewModelScope.launch {
            container.preferencesRepository.setDecimalMode(mode)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setTextSizeScale(scale: TextSizeScale) {
        viewModelScope.launch { container.preferencesRepository.setTextSizeScale(scale) }
    }

    fun setThemePalette(palette: ThemePalette) {
        viewModelScope.launch {
            container.preferencesRepository.setThemePalette(palette)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.preferencesRepository.setThemeMode(mode)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setAmoledDarkEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setAmoledDarkEnabled(enabled)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setNightScheduleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setNightScheduleEnabled(enabled)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setNightScheduleWindow(startMinuteOfDay: Int, endMinuteOfDay: Int) {
        viewModelScope.launch {
            container.preferencesRepository.setNightScheduleWindow(startMinuteOfDay, endMinuteOfDay)
            WidgetUpdater.refreshAll(getApplication())
        }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setUseDynamicColor(enabled) }
    }

    fun setShowTransactionTime(show: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setShowTransactionTime(show) }
    }

    fun updateDailyReminder(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            container.preferencesRepository.setDailyReminder(enabled, hour, minute)
            if (enabled) {
                DailyReminderScheduler.scheduleNext(getApplication(), hour, minute)
            } else {
                DailyReminderScheduler.cancel(getApplication())
            }
        }
    }

    fun exportBackupJsonToUri(uri: Uri, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            onResult(container.backupRepository.writeJsonToUri(getApplication(), uri))
        }
    }

    fun restoreBackupJsonFromUri(uri: Uri, onResult: (Result<BackupRestoreStats>) -> Unit) {
        viewModelScope.launch {
            onResult(container.backupRepository.readAndRestoreJsonFromUri(getApplication(), uri))
        }
    }

    fun exportCsvToUri(
        uri: Uri,
        filtered: List<TransactionWithDetails>? = null,
        onResult: (Result<Int>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.exportCsvToUri(getApplication(), uri, filtered))
        }
    }

    fun shareCsv(
        filtered: List<TransactionWithDetails>? = null,
        onResult: (Result<Intent>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.createShareCsvIntent(getApplication(), filtered))
        }
    }

    fun loadCsvImportSourceFromUri(uri: Uri, onResult: (Result<CsvImportSource>) -> Unit) {
        viewModelScope.launch {
            onResult(container.backupRepository.loadImportSourceFromUri(getApplication(), uri))
        }
    }

    fun loadCsvPreviewFromUri(uri: Uri, onResult: (Result<CsvPreview>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val stream = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: error("Unable to open CSV file")
                    val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    BackupRepository.parseCsvPreview(text)
                }
            }
            onResult(result)
        }
    }

    fun importMappedCsv(
        preview: CsvPreview,
        mapping: CsvColumnMapping,
        skipDuplicates: Boolean = false,
        onResult: (Result<Int>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.importMappedCsv(preview, mapping, skipDuplicates = skipDuplicates))
        }
    }

    // ---- Phase 3B Offline Groups ----

    fun createGroup(
        name: String,
        currencyCode: String,
        note: String?,
        selfMemberName: String,
        extraMembers: List<String>,
        onResult: (Result<Long>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.groupRepository.createGroup(
                    name = name,
                    currencyCode = currencyCode,
                    note = note,
                    selfMemberName = selfMemberName,
                    extraMemberNames = extraMembers,
                ),
            )
        }
    }

    fun updateGroup(group: GroupEntity, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.groupRepository.updateGroup(group)) }
    }

    fun toggleArchiveGroup(group: GroupEntity) {
        viewModelScope.launch { container.groupRepository.toggleArchiveGroup(group) }
    }

    fun deleteGroup(groupId: Long) {
        viewModelScope.launch { container.groupRepository.deleteGroup(groupId) }
    }

    fun addGroupMember(
        groupId: Long,
        name: String,
        isSelf: Boolean = false,
        onResult: (Result<Long>) -> Unit,
    ) {
        viewModelScope.launch { onResult(container.groupRepository.addMember(groupId, name, isSelf)) }
    }

    fun renameGroupMember(member: GroupMemberEntity, newName: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.groupRepository.renameMember(member, newName)) }
    }

    fun setGroupSelfMember(groupId: Long, memberId: Long) {
        viewModelScope.launch { container.groupRepository.setSelfMember(groupId, memberId) }
    }

    fun deleteGroupMember(memberId: Long, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.groupRepository.deleteMember(memberId)) }
    }

    fun logSharedBill(
        groupId: Long,
        title: String,
        totalAmountMinor: Long,
        paidByMemberId: Long,
        memberSharesMinor: Map<Long, Long>,
        timestampMillis: Long,
        logToMyTransactions: Boolean,
        countOnlyMyShareInBudget: Boolean,
        accountId: Long?,
        categoryId: Long?,
        groupName: String,
        note: String?,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.groupRepository.logSharedBill(
                    groupId = groupId,
                    title = title,
                    totalAmountMinor = totalAmountMinor,
                    paidByMemberId = paidByMemberId,
                    memberSharesMinor = memberSharesMinor,
                    timestampMillis = timestampMillis,
                    logToMyTransactions = logToMyTransactions,
                    countOnlyMyShareInBudget = countOnlyMyShareInBudget,
                    accountId = accountId,
                    categoryId = categoryId,
                    groupName = groupName,
                    note = note,
                ),
            )
        }
    }

    fun markGroupBillSettled(splitIds: List<Long>) {
        viewModelScope.launch { container.groupRepository.markBillSettled(splitIds) }
    }

    fun markGroupTransferSettled(
        groupId: Long,
        fromMember: GroupMemberEntity,
        toMember: GroupMemberEntity,
        amountMinor: Long,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.groupRepository.markTransferSettled(groupId, fromMember, toMember, amountMinor))
        }
    }

    fun deleteGroupBill(splitIds: List<Long>) {
        viewModelScope.launch { container.groupRepository.deleteBill(splitIds) }
    }

    // ---- Phase 3B Investments & Path to FI ----

    fun saveInvestmentHolding(
        existingId: Long,
        name: String,
        kind: InvestmentKind,
        quantity: Double,
        currentValueMinor: Long,
        costBasisMinor: Long,
        currencyCode: String,
        onResult: (Result<Long>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.investmentHoldingRepository.saveHolding(
                    existingId = existingId,
                    name = name,
                    kind = kind,
                    quantity = quantity,
                    currentValueMinor = currentValueMinor,
                    costBasisMinor = costBasisMinor,
                    currencyCode = currencyCode,
                ),
            )
        }
    }

    fun deleteInvestmentHolding(id: Long) {
        viewModelScope.launch { container.investmentHoldingRepository.deleteHolding(id) }
    }

    fun setFiIncludeLoansInNetWorth(include: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setFiIncludeLoansInNetWorth(include) }
    }

    fun setFiAssumptions(
        expectedReturnPct: Double,
        safeWithdrawalRatePct: Double,
        currentAge: Int?,
        targetAge: Int?,
    ) {
        viewModelScope.launch {
            container.preferencesRepository.setFiAssumptions(
                expectedReturnPct = expectedReturnPct,
                safeWithdrawalRatePct = safeWithdrawalRatePct,
                currentAge = currentAge,
                targetAge = targetAge,
            )
        }
    }

    // ---- Phase 4A Encrypted Backup, AI Summary & App Lock ----

    fun exportEncryptedBackupJsonToUri(
        uri: Uri,
        password: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(
                container.backupRepository.writeEncryptedJsonToUri(
                    context = getApplication(),
                    uri = uri,
                    password = password,
                ),
            )
        }
    }

    fun inspectBackupUri(
        uri: Uri,
        onResult: (Result<BackupFileInspection>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.inspectBackupUri(getApplication(), uri))
        }
    }

    fun restorePlainBackupJsonText(
        rawJson: String,
        onResult: (Result<BackupRestoreStats>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.restoreBackupJson(rawJson))
        }
    }

    fun restoreEncryptedBackupJsonText(
        envelopeJson: String,
        password: String,
        onResult: (Result<BackupRestoreStats>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.restoreEncryptedBackupJson(envelopeJson, password))
        }
    }

    fun buildAiSummary(options: AiSummaryOptions): String {
        val state = uiState.value
        val prefs = state.preferences
        return AiSummaryBuilder.build(
            input = AiSummaryInput(
                allTransactions = state.allTransactions,
                categoriesById = state.categoriesById,
                accountsWithBalances = state.accountsWithBalances,
                budgetStatuses = state.budgetStatuses,
                recurringRules = state.recurringRules,
                subscriptionSummary = state.subscriptionSummary,
                savingsGoals = state.savingsGoals,
                loanSummaries = state.loanSummaries,
                investmentHoldings = state.investmentHoldings,
                netWorthSummary = state.netWorthSummary,
                trailingMonthlyAverages = state.trailingMonthlyAverages,
                fiExpectedReturnPct = prefs.fiExpectedReturnPct,
                fiSafeWithdrawalRatePct = prefs.fiSafeWithdrawalRatePct,
                currencyCode = prefs.currencyCode,
                formatConfig = state.formatConfig,
                today = activeDate.value,
                zoneId = ZoneId.systemDefault(),
            ),
            options = options,
        )
    }

    fun setNewAppPin(
        newPin: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            val res = runCatching {
                require(PinHasher.isValidPinFormat(newPin)) { "PIN must be 4 to 6 digits." }
                val record = withContext(Dispatchers.Default) { PinHasher.hashPin(newPin) }
                // Keep the current session unlocked so enabling PIN doesn't cover Settings immediately
                AppLockManager.markUnlockedForCurrentSession()
                container.preferencesRepository.setPinLock(
                    hashB64 = record.hashB64,
                    saltB64 = record.saltB64,
                    pinLength = record.pinLength,
                )
            }
            onResult(res)
        }
    }

    fun changeAppPin(
        currentPin: String,
        newPin: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            val res = runCatching {
                val prefs = container.preferencesRepository.current()
                val matches = withContext(Dispatchers.Default) {
                    PinHasher.verifyPin(currentPin, prefs.pinHashB64, prefs.pinSaltB64)
                }
                require(matches) { "Current PIN is incorrect." }
                require(PinHasher.isValidPinFormat(newPin)) { "New PIN must be 4 to 6 digits." }
                val record = withContext(Dispatchers.Default) { PinHasher.hashPin(newPin) }
                AppLockManager.markUnlockedForCurrentSession()
                container.preferencesRepository.setPinLock(
                    hashB64 = record.hashB64,
                    saltB64 = record.saltB64,
                    pinLength = record.pinLength,
                )
            }
            onResult(res)
        }
    }

    fun disableAppPin(
        currentPin: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            val res = runCatching {
                val prefs = container.preferencesRepository.current()
                if (AppLockManager.isLockEffectivelyEnabled(prefs)) {
                    val matches = withContext(Dispatchers.Default) {
                        PinHasher.verifyPin(currentPin, prefs.pinHashB64, prefs.pinSaltB64)
                    }
                    require(matches) { "Current PIN is incorrect." }
                }
                container.preferencesRepository.disablePinLock()
                AppLockManager.markUnlockedForCurrentSession()
            }
            onResult(res)
        }
    }

    suspend fun verifyAndRecordPinAttempt(candidatePin: String): PinAttemptResult {
        val prefs = container.preferencesRepository.current()
        val now = System.currentTimeMillis()
        val result = withContext(Dispatchers.Default) {
            PinHasher.evaluateAttempt(
                candidatePin = candidatePin,
                storedHashB64 = prefs.pinHashB64,
                storedSaltB64 = prefs.pinSaltB64,
                currentFailedAttempts = prefs.pinFailedAttempts,
                lockoutUntilEpochMillis = prefs.pinLockoutUntilEpochMillis,
                nowEpochMillis = now,
            )
        }
        when (result) {
            PinAttemptResult.Success -> {
                container.preferencesRepository.updatePinAttemptState(0, 0L)
                AppLockManager.markUnlockedForCurrentSession()
            }
            is PinAttemptResult.WrongPin -> {
                container.preferencesRepository.updatePinAttemptState(
                    failedAttempts = result.failedAttempts,
                    lockoutUntilEpochMillis = result.lockoutUntilEpochMillis,
                )
            }
            is PinAttemptResult.LockedOut -> Unit
        }
        return result
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setBiometricUnlockEnabled(enabled) }
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        viewModelScope.launch { container.preferencesRepository.setAutoLockTimeout(timeout) }
    }

    fun setRequireLockForQuickAdd(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setRequireLockForQuickAdd(enabled) }
    }

    fun setHideInAppSwitcher(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setHideInAppSwitcher(enabled) }
    }
}
