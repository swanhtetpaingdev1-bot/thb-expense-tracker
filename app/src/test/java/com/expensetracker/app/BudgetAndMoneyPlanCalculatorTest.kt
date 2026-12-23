package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.BudgetPeriodType
import com.expensetracker.app.data.local.entity.MoneyBucket
import com.expensetracker.app.data.local.entity.RecurringFrequency
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.data.local.preferences.MoneyPlanPrefs
import com.expensetracker.app.domain.finance.BudgetCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BudgetAndMoneyPlanCalculatorTest {
    private val bkk = ZoneId.of("Asia/Bangkok")
    private val categoriesById = (SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
        .associateBy { it.id }

    private fun ts(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).atZone(bkk).toInstant().toEpochMilli()

    @Test
    fun periodWindowForDate_handlesAllFiveTypesAndCustomStartDay() {
        val dec23 = LocalDate.of(2026, 12, 23)
        val weekly = BudgetCalculator.periodWindowForDate(BudgetPeriodType.WEEKLY, dec23, zoneId = bkk)
        assertEquals(LocalDate.of(2026, 12, 21), weekly.startDate)
        assertEquals(LocalDate.of(2026, 12, 27), weekly.endDateInclusive)

        val semi1 = BudgetCalculator.periodWindowForDate(BudgetPeriodType.SEMI_MONTHLY, LocalDate.of(2026, 12, 10), zoneId = bkk)
        assertEquals(LocalDate.of(2026, 12, 1), semi1.startDate)
        assertEquals(LocalDate.of(2026, 12, 15), semi1.endDateInclusive)

        val semi2 = BudgetCalculator.periodWindowForDate(BudgetPeriodType.SEMI_MONTHLY, dec23, zoneId = bkk)
        assertEquals(LocalDate.of(2026, 12, 16), semi2.startDate)
        assertEquals(LocalDate.of(2026, 12, 31), semi2.endDateInclusive)

        val customMonth = BudgetCalculator.periodWindowForDate(BudgetPeriodType.MONTHLY, LocalDate.of(2026, 12, 20), startDayOfMonth = 25, zoneId = bkk)
        assertEquals(LocalDate.of(2026, 11, 25), customMonth.startDate)
        assertEquals(LocalDate.of(2026, 12, 24), customMonth.endDateInclusive)

        val yearly = BudgetCalculator.periodWindowForDate(BudgetPeriodType.YEARLY, dec23, zoneId = bkk)
        assertEquals("Y-2026", yearly.periodKey)
    }

    @Test
    fun rolloverSurplusDeficitOverridesRefundRestorationAndTransferExclusion() {
        val overrides = BudgetCalculator.encodeMonthlyOverrides(mapOf("2026-12" to 120_000L))
        val budget = BudgetEntity(
            id = 1L,
            name = "Food",
            categoryId = SeedDefaults.FOOD_CATEGORY_ID,
            periodType = BudgetPeriodType.MONTHLY,
            limitMinor = 100_000L, // ฿1,000 default
            monthlyOverridesJson = overrides, // ฿1,200 in Dec 2026
            rolloverEnabled = true,
        )

        val txs = listOf(
            // Nov 2026: spent ฿700 -> +฿300 surplus rolls into Dec
            TransactionWithDetails(
                TransactionEntity(1L, TransactionType.EXPENSE, 70_000L, 1L, categoryId = SeedDefaults.FOOD_CATEGORY_ID, timestampMillis = ts(2026, 11, 10)),
            ),
            // Dec 2026: spent ฿1,400 on Food, refunded ฿200 -> net ฿1,200
            TransactionWithDetails(
                TransactionEntity(2L, TransactionType.EXPENSE, 140_000L, 1L, categoryId = SeedDefaults.FOOD_CATEGORY_ID, timestampMillis = ts(2026, 12, 5)),
            ),
            TransactionWithDetails(
                TransactionEntity(3L, TransactionType.REFUND, 20_000L, 1L, refundForCategoryId = SeedDefaults.FOOD_CATEGORY_ID, timestampMillis = ts(2026, 12, 8)),
            ),
            // Transfer must NOT count toward budget spend
            TransactionWithDetails(
                TransactionEntity(4L, TransactionType.TRANSFER, 500_000L, 2L, toAccountId = 1L, timestampMillis = ts(2026, 12, 9)),
            ),
        )

        val status = BudgetCalculator.evaluateBudget(
            budget = budget,
            transactions = txs,
            categoriesById = categoriesById,
            today = LocalDate.of(2026, 12, 23),
            zoneId = bkk,
        )
        // Base limit (override Dec) = 120,000; Rollover from Nov (+30,000) -> Effective = 150,000
        assertEquals(120_000L, status.baseLimitMinor)
        assertEquals(30_000L, status.rolloverDeltaMinor)
        assertEquals(150_000L, status.effectiveLimitMinor)
        assertEquals(120_000L, status.spentMinor) // 140k - 20k refund, transfer ignored
        assertEquals(30_000L, status.remainingMinor)
        assertEquals(80, status.percentUsed)
        assertTrue(status.shouldAlert80)
        assertFalse(status.shouldAlert100)

        // Marking alert80LastPeriodKey suppresses repeat alert in same period
        val marked = BudgetCalculator.evaluateBudget(
            budget = budget.copy(alert80LastPeriodKey = status.window.periodKey),
            transactions = txs,
            categoriesById = categoriesById,
            today = LocalDate.of(2026, 12, 23),
            zoneId = bkk,
        )
        assertFalse(marked.shouldAlert80)
    }

    @Test
    fun moneyPlan_computesSafeToSpendAfterUpcomingBillsAnd503020Buckets() {
        val today = LocalDate.of(2026, 12, 22) // 10 days remaining inclusive (Dec 22..31)
        val txs = listOf(
            TransactionWithDetails(
                TransactionEntity(1L, TransactionType.INCOME, 5_000_000L, 2L, categoryId = SeedDefaults.SALARY_CATEGORY_ID, timestampMillis = ts(2026, 12, 1)),
            ),
            TransactionWithDetails(
                TransactionEntity(2L, TransactionType.EXPENSE, 2_000_000L, 2L, categoryId = SeedDefaults.FOOD_CATEGORY_ID, timestampMillis = ts(2026, 12, 10)),
            ),
            TransactionWithDetails(
                TransactionEntity(3L, TransactionType.EXPENSE, 500_000L, 2L, categoryId = SeedDefaults.SHOPPING_CATEGORY_ID, timestampMillis = ts(2026, 12, 15)),
            ),
        )
        val upcomingBill = RecurringRuleEntity(
            id = 1L,
            type = TransactionType.EXPENSE,
            amountMinor = 500_000L,
            accountId = 2L,
            categoryId = SeedDefaults.BILLS_CATEGORY_ID,
            payeeName = "Internet",
            frequency = RecurringFrequency.MONTHLY,
            intervalCount = 1,
            nextDueEpochDay = LocalDate.of(2026, 12, 28).toEpochDay(),
        )

        val plan = BudgetCalculator.computeMoneyPlan(
            prefs = MoneyPlanPrefs(),
            monthTransactions = txs,
            budgetStatuses = emptyList(),
            activeRecurringRules = listOf(upcomingBill),
            activeLoans = emptyList(),
            categoriesById = categoriesById,
            today = today,
        )

        // Income 50,000 - Net Spend 25,000 - Upcoming Bill 5,000 = 20,000 over 10 days = 2,000/day
        assertEquals(10, plan.daysRemainingInMonth)
        assertEquals(500_000L, plan.upcomingBillsAndLoansMinor)
        assertEquals(2_000_000L, plan.remainingSafePoolMinor)
        assertEquals(200_000L, plan.dailySafeToSpendMinor)

        val needs = plan.bucketRows.first { it.bucket == MoneyBucket.NEEDS }
        val wants = plan.bucketRows.first { it.bucket == MoneyBucket.WANTS }
        val savings = plan.bucketRows.first { it.bucket == MoneyBucket.SAVINGS }
        assertEquals(2_000_000L, needs.actualMinor)
        assertEquals(40, needs.actualPctOfIncome)
        assertEquals(500_000L, wants.actualMinor)
        assertEquals(10, wants.actualPctOfIncome)
        assertEquals(2_500_000L, savings.actualMinor)
        assertEquals(50, savings.actualPctOfIncome)
    }
}
