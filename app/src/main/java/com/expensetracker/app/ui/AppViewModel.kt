package com.expensetracker.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AccountType
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.CategoryType
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.DecimalMode
import com.expensetracker.app.data.local.preferences.HomeLayoutMode
import com.expensetracker.app.data.local.preferences.TextSizeScale
import com.expensetracker.app.data.local.preferences.ThemePalette
import com.expensetracker.app.data.local.preferences.UserPreferences
import com.expensetracker.app.data.repository.AccountWithBalance
import com.expensetracker.app.data.repository.AppContainer
import com.expensetracker.app.data.repository.BackupRepository
import com.expensetracker.app.data.repository.BackupRestoreStats
import com.expensetracker.app.data.repository.CsvColumnMapping
import com.expensetracker.app.data.repository.CsvPreview
import com.expensetracker.app.data.repository.SmartSuggestion
import com.expensetracker.app.data.repository.SplitDraft
import com.expensetracker.app.data.repository.StreakSummary
import com.expensetracker.app.domain.finance.CashFlowSummary
import com.expensetracker.app.domain.finance.CategoryBreakdownRow
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MonthProjection
import com.expensetracker.app.domain.finance.MonthProjectionCalculator
import com.expensetracker.app.domain.finance.PeriodReport
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.PeriodWindow
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.ReportCalculator
import com.expensetracker.app.domain.reminder.DailyReminderScheduler
import com.expensetracker.app.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val periodReport: PeriodReport = PeriodReport(CashFlowSummary(), emptyList(), null),
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = AppContainer.getInstance(application)

    private val activeDate = MutableStateFlow(LocalDate.now())
    private val homeParams = MutableStateFlow(PeriodParams(PeriodType.MONTH, 0))
    private val reportParams = MutableStateFlow(PeriodParams(PeriodType.MONTH, 0))

    init {
        viewModelScope.launch {
            container.ensureSeeded()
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
        val streak: StreakSummary,
        val payees: List<String>,
        val expSuggestions: List<SmartSuggestion>,
        val incSuggestions: List<SmartSuggestion>,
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
        container.streakRepository.observeStreakSummary(),
        container.transactionRepository.observeRecentPayees(),
        container.transactionRepository.observeSmartSuggestions(TransactionType.EXPENSE),
        container.transactionRepository.observeSmartSuggestions(TransactionType.INCOME),
    ) { streak, payees, expSug, incSug ->
        AuxData(streak, payees, expSug, incSug)
    }

    private val periodFlow = combine(activeDate, homeParams, reportParams) { date, hParams, rParams ->
        Triple(date, hParams, rParams)
    }

    val uiState: StateFlow<AppUiState> = combine(
        coreFlow,
        auxFlow,
        periodFlow,
    ) { core, aux, (today, hParams, rParams) ->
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

        val fmtConfig = MoneyFormatConfig(
            currencySymbol = core.prefs.currencySymbol,
            decimalMode = core.prefs.decimalMode,
            hideBalances = core.prefs.hideBalances,
        )

        AppUiState(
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
            streakSummary = aux.streak,
            homeWindow = homeWin,
            homeCashFlow = homeCashFlow,
            homeCarryOverMinor = carryOver,
            homeBreakdown = homeBreakdown,
            homeTransactions = homeTx,
            homeMonthProjection = monthProjection,
            reportWindow = reportWin,
            periodReport = report,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState(),
    )

    fun refreshToday() {
        val now = LocalDate.now()
        if (activeDate.value != now) activeDate.value = now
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
        viewModelScope.launch { container.streakRepository.markNothingSpentToday() }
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
        onResult: (Result<Long>) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesRepository.current()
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
            )
            onResult(result)
        }
    }

    fun deleteTransaction(detail: TransactionWithDetails) {
        viewModelScope.launch { container.transactionRepository.deleteTransaction(detail) }
    }

    fun restoreTransaction(detail: TransactionWithDetails) {
        viewModelScope.launch { container.transactionRepository.restoreTransaction(detail) }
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

    fun archiveCategory(id: Long, archived: Boolean, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch { onResult(container.categoryRepository.setArchived(id, archived)) }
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
        viewModelScope.launch { container.preferencesRepository.setThemePalette(palette) }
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
        onResult: (Result<Int>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(container.backupRepository.importMappedCsv(preview, mapping))
        }
    }
}
