package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import java.math.BigDecimal
import java.math.RoundingMode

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
    val incomeBreakdown: List<CategoryBreakdownRow> = emptyList(),
)

object ReportCalculator {
    private val HUNDRED = BigDecimal(100)

    fun computeShareFraction(partMinor: Long, totalMinor: Long): BigDecimal {
        if (totalMinor <= 0L || partMinor <= 0L) return BigDecimal.ZERO
        return BigDecimal.valueOf(partMinor)
            .divide(BigDecimal.valueOf(totalMinor), 6, RoundingMode.HALF_UP)
    }

    fun computePercent(partMinor: Long, totalMinor: Long, scale: Int = 1): BigDecimal? {
        if (totalMinor <= 0L) return null
        return BigDecimal.valueOf(partMinor)
            .multiply(HUNDRED)
            .divide(BigDecimal.valueOf(totalMinor), scale, RoundingMode.HALF_UP)
    }

    fun formatSharePercentInt(share: Float): Int =
        BigDecimal.valueOf(share.toDouble())
            .multiply(HUNDRED)
            .setScale(0, RoundingMode.HALF_UP)
            .toInt()

    fun buildReport(
        currentTransactions: List<TransactionWithDetails>,
        previousTransactions: List<TransactionWithDetails>?,
        categoriesById: Map<Long, CategoryEntity>,
    ): PeriodReport {
        val currentFlow = computeCashFlow(currentTransactions)
        val expenseBreakdown = computeExpenseBreakdown(currentTransactions, categoriesById)
        val incomeBreakdown = computeIncomeBreakdown(currentTransactions, categoriesById)
        val comparison = previousTransactions?.let { prev ->
            val prevFlow = computeCashFlow(prev)
            val delta = currentFlow.netExpenseMinor - prevFlow.netExpenseMinor
            val deltaPercent = computePercent(delta, prevFlow.netExpenseMinor, scale = 2)?.toDouble()
            PeriodComparisonSummary(
                previousIncomeMinor = prevFlow.totalIncomeMinor,
                previousNetExpenseMinor = prevFlow.netExpenseMinor,
                expenseDeltaMinor = delta,
                expenseDeltaPercent = deltaPercent,
            )
        }
        return PeriodReport(
            cashFlow = currentFlow,
            expenseBreakdown = expenseBreakdown,
            comparison = comparison,
            incomeBreakdown = incomeBreakdown,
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
        val savingsRate = computePercent(netSavings, totalIncome, scale = 2)?.toDouble()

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
     * Transfers are excluded.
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

        return finalizeBreakdownRows(
            parentTotals = parentTotals,
            subTotals = subTotals,
            categoriesById = categoriesById,
            fallbackName = "Other",
            fallbackColorHex = "#0F766E",
            fallbackIconName = "other",
        )
    }

    /**
     * Computes income per category and sub-category strictly from [TransactionType.INCOME].
     * Refunds and inter-account transfers are always excluded.
     */
    fun computeIncomeBreakdown(
        transactions: List<TransactionWithDetails>,
        categoriesById: Map<Long, CategoryEntity>,
    ): List<CategoryBreakdownRow> {
        val parentTotals = linkedMapOf<Long, Long>()
        val subTotals = linkedMapOf<Long, MutableMap<Long, Long>>()

        fun applyIncome(categoryId: Long, subCategoryId: Long?, amountMinor: Long) {
            if (amountMinor <= 0L) return
            val category = categoriesById[categoryId]
            val resolvedParentId = if (category?.parentCategoryId != null) {
                category.parentCategoryId
            } else {
                categoryId
            }
            val resolvedSubId = subCategoryId ?: category?.takeIf { it.parentCategoryId != null }?.id

            parentTotals[resolvedParentId] = (parentTotals[resolvedParentId] ?: 0L) + amountMinor
            if (resolvedSubId != null) {
                val map = subTotals.getOrPut(resolvedParentId) { linkedMapOf() }
                map[resolvedSubId] = (map[resolvedSubId] ?: 0L) + amountMinor
            }
        }

        for (detail in transactions) {
            val tx = detail.transaction
            if (tx.type != TransactionType.INCOME) continue
            if (tx.isSplit && detail.splits.isNotEmpty()) {
                for (split in detail.splits) {
                    if (!split.isRefund && split.amountMinor > 0L) {
                        applyIncome(split.categoryId, split.subCategoryId, split.amountMinor)
                    }
                }
            } else {
                val catId = tx.categoryId ?: SeedDefaults.OTHER_INCOME_CATEGORY_ID
                applyIncome(catId, tx.subCategoryId, tx.amountMinor)
            }
        }

        return finalizeBreakdownRows(
            parentTotals = parentTotals,
            subTotals = subTotals,
            categoriesById = categoriesById,
            fallbackName = "Other Income",
            fallbackColorHex = "#16A34A",
            fallbackIconName = "salary",
        )
    }

    private fun finalizeBreakdownRows(
        parentTotals: Map<Long, Long>,
        subTotals: Map<Long, Map<Long, Long>>,
        categoriesById: Map<Long, CategoryEntity>,
        fallbackName: String,
        fallbackColorHex: String,
        fallbackIconName: String,
    ): List<CategoryBreakdownRow> {
        val positiveRows = parentTotals.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
        val totalPositive = positiveRows.sumOf { it.value }

        return positiveRows.map { (parentId, netAmount) ->
            val parent = categoriesById[parentId]
            val parentShare = computeShareFraction(netAmount, totalPositive).toFloat()
            val subs = subTotals[parentId].orEmpty()
                .entries
                .filter { it.value > 0L }
                .sortedByDescending { it.value }
                .map { (subId, subAmount) ->
                    val sub = categoriesById[subId]
                    SubCategoryBreakdownRow(
                        categoryId = subId,
                        name = sub?.name ?: "Sub-category",
                        colorHex = sub?.colorHex ?: parent?.colorHex ?: fallbackColorHex,
                        iconName = sub?.iconName ?: parent?.iconName ?: fallbackIconName,
                        netAmountMinor = subAmount,
                        shareOfParent = computeShareFraction(subAmount, netAmount).toFloat(),
                    )
                }
            CategoryBreakdownRow(
                categoryId = parentId,
                name = parent?.name ?: fallbackName,
                colorHex = parent?.colorHex ?: fallbackColorHex,
                iconName = parent?.iconName ?: fallbackIconName,
                netAmountMinor = netAmount,
                share = parentShare,
                subCategories = subs,
            )
        }
    }
}
