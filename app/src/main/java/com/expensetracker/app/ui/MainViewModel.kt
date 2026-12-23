package com.expensetracker.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.app.data.CategorySpendTuple
import com.expensetracker.app.data.ExpenseCategory
import com.expensetracker.app.data.ExpenseEntity
import com.expensetracker.app.data.ExpenseRepository
import com.expensetracker.app.util.CsvExporter
import com.expensetracker.app.util.DateRangeUtils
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
    val category: ExpenseCategory,
    val totalSatang: Long,
    val share: Float,
)

data class MainUiState(
    val monthLabel: String = DateRangeUtils.currentMonthLabel(),
    val monthTotalSatang: Long = 0L,
    val todayTotalSatang: Long = 0L,
    val categoryBreakdown: List<CategoryBreakdownItem> = ExpenseCategory.entries.map {
        CategoryBreakdownItem(category = it, totalSatang = 0L, share = 0f)
    },
    val expenses: List<ExpenseEntity> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ExpenseRepository.getInstance(application)
    private val activeDate = MutableStateFlow(LocalDate.now())

    val uiState: StateFlow<MainUiState> = activeDate.flatMapLatest { date ->
        val zoneId = ZoneId.systemDefault()
        val fixedClock = Clock.fixed(date.atStartOfDay(zoneId).toInstant(), zoneId)
        val todayRange = DateRangeUtils.todayRange(clock = fixedClock, zoneId = zoneId)
        val monthRange = DateRangeUtils.currentMonthRange(clock = fixedClock, zoneId = zoneId)
        val monthLabel = DateRangeUtils.currentMonthLabel(clock = fixedClock, zoneId = zoneId)

        combine(
            repository.observeAllExpenses(),
            repository.observeTotalBetween(todayRange.startInclusive, todayRange.endExclusive),
            repository.observeTotalBetween(monthRange.startInclusive, monthRange.endExclusive),
            repository.observeCategoryTotalsBetween(monthRange.startInclusive, monthRange.endExclusive),
        ) { expenses, todayTotal, monthTotal, categoryTotals ->
            MainUiState(
                monthLabel = monthLabel,
                monthTotalSatang = monthTotal,
                todayTotalSatang = todayTotal,
                categoryBreakdown = buildBreakdown(categoryTotals, monthTotal),
                expenses = expenses,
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

    fun addExpense(
        category: ExpenseCategory,
        amountSatang: Long,
        note: String,
    ) {
        viewModelScope.launch {
            repository.addExpense(
                amountSatang = amountSatang,
                category = category,
                note = note,
            )
        }
    }

    fun updateExpense(
        original: ExpenseEntity,
        category: ExpenseCategory,
        amountSatang: Long,
        note: String,
    ) {
        viewModelScope.launch {
            repository.updateExpense(
                original.copy(
                    category = category,
                    amountSatang = amountSatang,
                    note = note,
                ),
            )
        }
    }

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.deleteExpense(expense)
        }
    }

    fun restoreExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.restoreExpense(expense)
        }
    }

    fun exportCsvToUri(
        uri: Uri,
        onResult: (Result<Int>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runCatching {
                val expenses = repository.getAllExpensesForExport()
                CsvExporter.writeCsvToUri(getApplication(), uri, expenses)
                expenses.size
            }
            onResult(result)
        }
    }

    fun buildShareCsvIntent(onResult: (Result<Intent>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching {
                val expenses = repository.getAllExpensesForExport()
                CsvExporter.createShareIntent(getApplication(), expenses)
            }
            onResult(result)
        }
    }

    private fun buildBreakdown(
        tuples: List<CategorySpendTuple>,
        monthTotal: Long,
    ): List<CategoryBreakdownItem> {
        val byCategory = tuples.associateBy { it.category }
        return ExpenseCategory.entries.map { category ->
            val total = byCategory[category]?.totalSatang ?: 0L
            val share = if (monthTotal > 0L) {
                total.toFloat() / monthTotal.toFloat()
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
