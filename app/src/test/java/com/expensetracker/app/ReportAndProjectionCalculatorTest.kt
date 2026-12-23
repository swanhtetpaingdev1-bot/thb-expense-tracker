package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.finance.MonthProjectionCalculator
import com.expensetracker.app.domain.finance.ReportCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ReportAndProjectionCalculatorTest {
    private val categoriesById = (SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
        .associateBy { it.id }

    @Test
    fun refundReducesLinkedExpenseCategoryAndNeverInflatesIncome() {
        val current = listOf(
            // Income: ฿10,000
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 1L,
                    type = TransactionType.INCOME,
                    amountMinor = 1_000_000L,
                    accountId = SeedDefaults.BANK_ACCOUNT_ID,
                    categoryId = SeedDefaults.SALARY_CATEGORY_ID,
                ),
            ),
            // Food expense split: Street Food ฿300 + Cafe ฿200
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 2L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 50_000L,
                    accountId = SeedDefaults.CASH_ACCOUNT_ID,
                    isSplit = true,
                ),
                splits = listOf(
                    TransactionSplitEntity(1L, 2L, SeedDefaults.FOOD_CATEGORY_ID, 101L, 30_000L, isRefund = false),
                    TransactionSplitEntity(2L, 2L, SeedDefaults.FOOD_CATEGORY_ID, 102L, 20_000L, isRefund = false),
                ),
            ),
            // Shopping expense ฿1,000 with split refund of ฿200 for Shopping
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 3L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 80_000L,
                    accountId = SeedDefaults.CREDIT_CARD_ACCOUNT_ID,
                    isSplit = true,
                ),
                splits = listOf(
                    TransactionSplitEntity(3L, 3L, SeedDefaults.SHOPPING_CATEGORY_ID, 301L, 100_000L, isRefund = false),
                    TransactionSplitEntity(4L, 3L, SeedDefaults.SHOPPING_CATEGORY_ID, 301L, 20_000L, isRefund = true),
                ),
            ),
            // Standalone refund linked to Shopping ฿300
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 4L,
                    type = TransactionType.REFUND,
                    amountMinor = 30_000L,
                    accountId = SeedDefaults.CREDIT_CARD_ACCOUNT_ID,
                    refundForCategoryId = SeedDefaults.SHOPPING_CATEGORY_ID,
                ),
            ),
            // Refund exceeding Transport spend (net should be omitted from breakdown)
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 5L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 10_000L,
                    accountId = SeedDefaults.CASH_ACCOUNT_ID,
                    categoryId = SeedDefaults.TRANSPORT_CATEGORY_ID,
                ),
            ),
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 6L,
                    type = TransactionType.REFUND,
                    amountMinor = 15_000L,
                    accountId = SeedDefaults.CASH_ACCOUNT_ID,
                    refundForCategoryId = SeedDefaults.TRANSPORT_CATEGORY_ID,
                ),
            ),
            // Transfer should be ignored in cash flow and breakdown
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 7L,
                    type = TransactionType.TRANSFER,
                    amountMinor = 50_000L,
                    accountId = SeedDefaults.BANK_ACCOUNT_ID,
                    toAccountId = SeedDefaults.CASH_ACCOUNT_ID,
                ),
            ),
        )

        val previous = listOf(
            TransactionWithDetails(
                transaction = TransactionEntity(
                    id = 99L,
                    type = TransactionType.EXPENSE,
                    amountMinor = 100_000L,
                    accountId = SeedDefaults.CASH_ACCOUNT_ID,
                    categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                ),
            ),
        )

        val report = ReportCalculator.buildReport(current, previous, categoriesById)

        // Income strictly equals salary (refunds do NOT inflate income).
        assertEquals(1_000_000L, report.cashFlow.totalIncomeMinor)
        // Gross: 300 + 200 + 1000 + 100 = 1,600; Refunds: 200 + 300 + 150 = 650; Net: 950
        assertEquals(160_000L, report.cashFlow.grossExpenseMinor)
        assertEquals(65_000L, report.cashFlow.totalRefundsMinor)
        assertEquals(95_000L, report.cashFlow.netExpenseMinor)
        assertEquals(905_000L, report.cashFlow.netSavingsMinor)
        assertEquals(90.5, report.cashFlow.savingsRatePercent!!, 0.01)

        // Breakdown omits Transport (net -50), keeps Food (500) and Shopping (1000 - 200 - 300 = 500)
        assertEquals(2, report.expenseBreakdown.size)
        val food = report.expenseBreakdown.first { it.categoryId == SeedDefaults.FOOD_CATEGORY_ID }
        assertEquals(50_000L, food.netAmountMinor)
        assertEquals(0.5f, food.share, 0.001f)
        assertEquals(2, food.subCategories.size)
        assertEquals(30_000L, food.subCategories[0].netAmountMinor)
        assertEquals(0.6f, food.subCategories[0].shareOfParent, 0.001f)

        val shopping = report.expenseBreakdown.first { it.categoryId == SeedDefaults.SHOPPING_CATEGORY_ID }
        assertEquals(50_000L, shopping.netAmountMinor)

        // Comparison delta vs previous net expense 1,000: -50 (-5.0%)
        val cmp = report.comparison
        assertNotNull(cmp)
        assertEquals(-5_000L, cmp!!.expenseDeltaMinor)
        assertEquals(-5.0, cmp.expenseDeltaPercent!!, 0.01)
    }

    @Test
    fun monthProjection_projectsBurnRateAndComparesAgainstLastMonth() {
        val midMonth = LocalDate.of(2026, 12, 15) // 31 days in December
        val projection = MonthProjectionCalculator.calculate(
            currentMonthNetExpenseMinor = 150_000L, // ฿100/day across 15 days
            lastMonthNetExpenseMinor = 250_000L,    // ฿2,500 last month
            today = midMonth,
        )
        assertNotNull(projection)
        assertEquals(10_000L, projection!!.dailyAverageMinor)
        assertEquals(310_000L, projection.projectedSpendMinor)
        assertEquals(60_000L, projection.vsLastMonthDeltaMinor)
        assertEquals(24.0, projection.vsLastMonthPercent!!, 0.01)

        assertNull(MonthProjectionCalculator.calculate(0L, 100_000L, midMonth))
    }
}
