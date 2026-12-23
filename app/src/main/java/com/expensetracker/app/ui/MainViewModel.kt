package com.expensetracker.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.app.data.CategoryDefaults
import com.expensetracker.app.data.CategoryEntity
import com.expensetracker.app.data.CategoryRepository
import com.expensetracker.app.data.CategorySpendTuple
import com.expensetracker.app.data.ExpenseEntity
import com.expensetracker.app.data.ExpenseRepository
import com.expensetracker.app.util.CsvExporter
import com.expensetracker.app.util.DateRangeUtils
import com.expensetracker.app.util.PeriodMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

data class CategoryBreakdownItem(
    val category: CategoryEntity,
    val totalSatang: Long,
    val share: Float,
)

data class MainUiState(
    val periodMode: PeriodMode = PeriodMode.MONTH,
    val periodLabel: String = DateRangeUtils.currentMonthLabel(),
    val canGoNext: Boolean = false,
    val periodTotalSatang: Long = 0L,
    val todayTotalSatang: Long = 0L,
    val categories: List<CategoryEntity> = CategoryDefaults.defaultCategories(),
    val categoriesById: Map<Long, CategoryEntity> = CategoryDefaults.defaultCategories().associateBy { it.id },
    val categoryBreakdown: List<CategoryBreakdownItem> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val totalSavedExpenseCount: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val expenseRepository = ExpenseRepository.getInstance(application)
    private val categoryRepository = CategoryRepository.getInstance(application)

    private val activeDate = MutableStateFlow(LocalDate.now())
    private val periodMode = MutableStateFlow(PeriodMode.MONTH)
    private val periodOffset = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            categoryRepository.ensureSeeded()
        }
    }

    private val periodParams = combine(activeDate, periodMode, periodOffset) { date, mode, offset ->
        val zoneId = ZoneId.systemDefault()
        val fixedClock = Clock.fixed(date.atStartOfDay(zoneId).toInstant(), zoneId)
        val selection = DateRangeUtils.periodSelection(mode, offset, fixedClock, zoneId)
        val todayRange = DateRangeUtils.todayRange(fixedClock, zoneId)
        Triple(selection, todayRange, date)
    }

    val uiState: StateFlow<MainUiState> = periodParams.flatMapLatest { (selection, todayRange, _) ->
        val range = selection.range
        val periodDataFlow = combine(
            expenseRepository.observeExpensesBetween(range.startInclusive, range.endExclusive),
            expenseRepository.observeTotalBetween(range.startInclusive, range.endExclusive),
            expenseRepository.observeCategoryTotalsBetween(range.startInclusive, range.endExclusive),
        ) { expenses, periodTotal, categoryTotals ->
            Triple(expenses, periodTotal, categoryTotals)
        }

        val metaFlow = combine(
            categoryRepository.observeCategories(),
            expenseRepository.observeTotalBetween(todayRange.startInclusive, todayRange.endExclusive),
            expenseRepository.observeTotalExpenseCount(),
        ) { categories, todayTotal, totalCount ->
            Triple(categories, todayTotal, totalCount)
        }

        combine(periodDataFlow, metaFlow) { (expenses, periodTotal, categoryTotals), (categories, todayTotal, totalCount) ->
            val effectiveCategories = categories.ifEmpty { CategoryDefaults.defaultCategories() }
            MainUiState(
                periodMode = selection.mode,
                periodLabel = selection.label,
                canGoNext = selection.canGoNext,
                periodTotalSatang = periodTotal,
                todayTotalSatang = todayTotal,
                categories = effectiveCategories,
                categoriesById = effectiveCategories.associateBy { it.id },
                categoryBreakdown = buildBreakdown(effectiveCategories, categoryTotals, periodTotal),
                expenses = expenses,
                totalSavedExpenseCount = totalCount,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(),
    )

    fun refreshDateBounds() {
        val today = LocalDate.now()
        if (activeDate.value != today) {
            activeDate.value = today
        }
    }

    fun setPeriodMode(mode: PeriodMode) {
        if (periodMode.value != mode) {
            periodMode.value = mode
            periodOffset.value = 0
        }
    }

    fun previousPeriod() {
        periodOffset.value -= 1
    }

    fun nextPeriod() {
        if (periodOffset.value < 0) {
            periodOffset.value += 1
        }
    }

    fun addExpense(
        categoryId: Long,
        amountSatang: Long,
        note: String,
    ) {
        viewModelScope.launch {
            expenseRepository.addExpense(
                amountSatang = amountSatang,
                categoryId = categoryId,
                note = note,
            )
        }
    }

    fun updateExpense(
        original: ExpenseEntity,
        categoryId: Long,
        amountSatang: Long,
        note: String,
    ) {
        viewModelScope.launch {
            expenseRepository.updateExpense(
                original.copy(
                    categoryId = categoryId,
                    amountSatang = amountSatang,
                    note = note,
                ),
            )
        }
    }

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            expenseRepository.deleteExpense(expense)
        }
    }

    fun restoreExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            expenseRepository.restoreExpense(expense)
        }
    }

    fun createCategory(
        name: String,
        iconKey: String,
        colorHex: String,
        onResult: (Result<CategoryEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(categoryRepository.createCategory(name, iconKey, colorHex))
        }
    }

    fun updateCategory(
        id: Long,
        name: String,
        iconKey: String,
        colorHex: String,
        onResult: (Result<CategoryEntity>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(categoryRepository.updateCategory(id, name, iconKey, colorHex))
        }
    }

    fun moveCategory(
        id: Long,
        moveUp: Boolean,
        onResult: (Result<Unit>) -> Unit = {},
    ) {
        viewModelScope.launch {
            onResult(categoryRepository.moveCategory(id, moveUp))
        }
    }

    fun toggleWidgetPin(
        id: Long,
        onResult: (Result<Boolean>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(categoryRepository.toggleWidgetPin(id))
        }
    }

    fun deleteCategory(
        id: Long,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(categoryRepository.deleteCategory(id))
        }
    }

    fun exportCsvToUri(
        uri: Uri,
        onResult: (Result<Int>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runCatching {
                val expenses = expenseRepository.getAllExpensesForExport()
                val categoryNames = categoryRepository.getAllCategoriesSync().associate { it.id to it.name }
                CsvExporter.writeCsvToUri(getApplication(), uri, expenses, categoryNames)
                expenses.size
            }
            onResult(result)
        }
    }

    fun buildShareCsvIntent(onResult: (Result<Intent>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                val expenses = expenseRepository.getAllExpensesForExport()
                val categoryNames = categoryRepository.getAllCategoriesSync().associate { it.id to it.name }
                CsvExporter.createShareIntent(getApplication(), expenses, categoryNames)
            }
            onResult(result)
        }
    }

    private fun buildBreakdown(
        categories: List<CategoryEntity>,
        tuples: List<CategorySpendTuple>,
        periodTotal: Long,
    ): List<CategoryBreakdownItem> {
        val byCategoryId = tuples.associateBy { it.categoryId }
        return categories.map { category ->
            val total = byCategoryId[category.id]?.totalSatang ?: 0L
            val share = if (periodTotal > 0L) {
                total.toFloat() / periodTotal.toFloat()
            } else {
                0f
            }
            CategoryBreakdownItem(
                category = category,
                totalSatang = total,
                share = share,
            )
        }
    }
}
