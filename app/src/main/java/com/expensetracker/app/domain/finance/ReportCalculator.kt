package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails

data class SubCategoryBreakdownRow(
    val categoryId: Long,
    val name: String,
    val colorHex: String,
    val iconName: String,
    val netAmountMinor: Long,
    val shareOfParent: Float,
)

data class CategoryBreakdownRow(
    val categoryId: Long,
    val name: String,
    val colorHex: String,
    val iconName: String,
    val netAmountMinor: Long,
    val share: Float,
    val subCategories: List<SubCategoryBreakdownRow> = emptyList(),
)

data class CashFlowSummary(
    val totalIncomeMinor: Long = 0L,
    val grossExpenseMinor: Long = 0L,
    val totalRefundsMinor: Long = 0L,
    val netExpenseMinor: Long = 0L,
    val netSavingsMinor: Long = 0L,
    val savingsRatePercent: Double? = null,
)

data class PeriodComparisonSummary(
    val previousIncomeMinor: Long,
    val previousNetExpenseMinor: Long,
    val expenseDeltaMinor: Long,
    val expenseDeltaPercent: Double?,
)

data class PeriodReport(
    val cashFlow: CashFlowSummary,
    val expenseBreakdown: List<CategoryBreakdownRow>,
    val comparison: PeriodComparisonSummary?,
)

object ReportCalculator {
    fun buildReport(
        currentTransactions: List<TransactionWithDetails>,
        previousTransactions: List<TransactionWithDetails>?,
        categoriesById: Map<Long, CategoryEntity>,
    ): PeriodReport {
        val currentFlow = computeCashFlow(currentTransactions)
        val breakdown = computeExpenseBreakdown(currentTransactions, categoriesById)
        val comparison = previousTransactions?.let { prev ->
            val prevFlow = computeCashFlow(prev)
            val delta = currentFlow.netExpenseMinor - prevFlow.netExpenseMinor
            val deltaPercent = if (prevFlow.netExpenseMinor > 0L) {
                (delta.toDouble() / prevFlow.netExpenseMinor.toDouble()) * 100.0
            } else {
                null
            }
            PeriodComparisonSummary(
                previousIncomeMinor = prevFlow.totalIncomeMinor,
                previousNetExpenseMinor = prevFlow.netExpenseMinor,
                expenseDeltaMinor = delta,
                expenseDeltaPercent = deltaPercent,
            )
        }
        return PeriodReport(
            cashFlow = currentFlow,
            expenseBreakdown = breakdown,
            comparison = comparison,
        )
    }

    fun computeCashFlow(transactions: List<TransactionWithDetails>): CashFlowSummary {
        var totalIncome = 0L
        var grossExpense = 0L
        var totalRefunds = 0L

        for (detail in transactions) {
            val tx = detail.transaction
            when (tx.type) {
                TransactionType.INCOME -> totalIncome += tx.amountMinor
                TransactionType.REFUND -> totalRefunds += tx.amountMinor
                TransactionType.EXPENSE -> {
                    if (tx.isSplit && detail.splits.isNotEmpty()) {
                        for (split in detail.splits) {
                            if (split.isRefund) {
                                totalRefunds += split.amountMinor
                            } else {
                                grossExpense += split.amountMinor
                            }
                        }
                    } else {
                        grossExpense += tx.amountMinor
                    }
                }
                TransactionType.TRANSFER -> Unit
            }
        }

        val netExpense = grossExpense - totalRefunds
        val netSavings = totalIncome - netExpense
        val savingsRate = if (totalIncome > 0L) {
            (netSavings.toDouble() / totalIncome.toDouble()) * 100.0
        } else {
            null
        }

        return CashFlowSummary(
            totalIncomeMinor = totalIncome,
            grossExpenseMinor = grossExpense,
            totalRefundsMinor = totalRefunds,
            netExpenseMinor = netExpense,
            netSavingsMinor = netSavings,
            savingsRatePercent = savingsRate,
        )
    }

    /**
     * Computes net expense per category and sub-category.
     * Refunds subtract from their linked Expense category instead of inflating income.
     */
    fun computeExpenseBreakdown(
        transactions: List<TransactionWithDetails>,
        categoriesById: Map<Long, CategoryEntity>,
    ): List<CategoryBreakdownRow> {
        val parentTotals = linkedMapOf<Long, Long>()
        val subTotals = linkedMapOf<Long, MutableMap<Long, Long>>()

        fun applyDelta(categoryId: Long, subCategoryId: Long?, delta: Long) {
            val category = categoriesById[categoryId]
            val resolvedParentId = if (category?.parentCategoryId != null) {
                category.parentCategoryId
            } else {
                categoryId
            }
            val resolvedSubId = subCategoryId ?: category?.takeIf { it.parentCategoryId != null }?.id

            parentTotals[resolvedParentId] = (parentTotals[resolvedParentId] ?: 0L) + delta
            if (resolvedSubId != null) {
                val map = subTotals.getOrPut(resolvedParentId) { linkedMapOf() }
                map[resolvedSubId] = (map[resolvedSubId] ?: 0L) + delta
            }
        }

        for (detail in transactions) {
            val tx = detail.transaction
            when (tx.type) {
                TransactionType.EXPENSE -> {
                    if (tx.isSplit && detail.splits.isNotEmpty()) {
                        for (split in detail.splits) {
                            val sign = if (split.isRefund) -1L else 1L
                            applyDelta(split.categoryId, split.subCategoryId, sign * split.amountMinor)
                        }
                    } else {
                        val catId = tx.categoryId ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                        applyDelta(catId, tx.subCategoryId, tx.amountMinor)
                    }
                }
                TransactionType.REFUND -> {
                    val linkedCatId = tx.refundForCategoryId ?: tx.categoryId ?: SeedDefaults.OTHER_EXPENSE_CATEGORY_ID
                    applyDelta(linkedCatId, tx.subCategoryId, -tx.amountMinor)
                }
                TransactionType.INCOME,
                TransactionType.TRANSFER,
                -> Unit
            }
        }

        val positiveRows = parentTotals.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
        val totalPositive = positiveRows.sumOf { it.value }

        return positiveRows.map { (parentId, netAmount) ->
            val parent = categoriesById[parentId]
            val parentShare = if (totalPositive > 0L) {
                netAmount.toFloat() / totalPositive.toFloat()
            } else {
                0f
            }
            val subs = subTotals[parentId].orEmpty()
                .entries
                .filter { it.value > 0L }
                .sortedByDescending { it.value }
                .map { (subId, subAmount) ->
                    val sub = categoriesById[subId]
                    SubCategoryBreakdownRow(
                        categoryId = subId,
                        name = sub?.name ?: "Sub-category",
                        colorHex = sub?.colorHex ?: parent?.colorHex ?: "#0F766E",
                        iconName = sub?.iconName ?: parent?.iconName ?: "other",
                        netAmountMinor = subAmount,
                        shareOfParent = if (netAmount > 0L) {
                            subAmount.toFloat() / netAmount.toFloat()
                        } else {
                            0f
                        },
                    )
                }
            CategoryBreakdownRow(
                categoryId = parentId,
                name = parent?.name ?: "Other",
                colorHex = parent?.colorHex ?: "#0F766E",
                iconName = parent?.iconName ?: "other",
                netAmountMinor = netAmount,
                share = parentShare,
                subCategories = subs,
            )
        }
    }
}
