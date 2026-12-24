package com.expensetracker.app

import com.expensetracker.app.data.local.SeedDefaults
import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.capture.AutoLogDecision
import com.expensetracker.app.domain.capture.CaptureConfidence
import com.expensetracker.app.domain.capture.DuplicateDetector
import com.expensetracker.app.domain.capture.LocalAskEngine
import com.expensetracker.app.domain.capture.PaymentMessageParser
import com.expensetracker.app.domain.capture.ReceiptTextParser
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class Phase3ACaptureAndOcrTest {
    private val zone = ZoneId.of("Asia/Bangkok")
    private val categoriesById = (SeedDefaults.defaultParentCategories() + SeedDefaults.defaultSubCategories())
        .associateBy { it.id }

    private fun epochMillis(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        LocalDate.of(year, month, day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun paymentMessageParser_parsesThaiBankFormatsIgnoringBalanceAndExtractingMerchant() {
        val now = epochMillis(2026, 12, 23, 14, 0)

        // K PLUS Thai expense with trailing remaining balance (must NOT pick 5,200.00!)
        val kplus = PaymentMessageParser.parse(
            rawText = "K PLUS\nเงินออก 185.50 บาท บัญชี xxx-x-x1234-x โอน/ชำระไปยัง 7-Eleven คงเหลือ 5,200.00 บาท",
            sourcePackage = "com.kasikorn.retail.mbanking.wap",
            nowMillis = now,
            zoneId = zone,
        )
        assertNotNull(kplus)
        assertEquals(TransactionType.EXPENSE, kplus!!.detectedType)
        assertEquals(18_550L, kplus.amountMinor)
        assertEquals("THB", kplus.currencyCode)
        assertEquals("7-Eleven", kplus.merchantName)
        assertEquals(CaptureConfidence.HIGH, kplus.confidence)

        // SCB Thai income
        val scbIncome = PaymentMessageParser.parse(
            rawText = "SCB EASY: รับเงิน 15,000.00 บาท จาก Acme Thailand",
            sourcePackage = "com.scb.phone",
            nowMillis = now,
            zoneId = zone,
        )
        assertNotNull(scbIncome)
        assertEquals(TransactionType.INCOME, scbIncome!!.detectedType)
        assertEquals(1_500_000L, scbIncome.amountMinor)
        assertEquals("Acme Thailand", scbIncome.merchantName)

        // TrueMoney refund
        val refund = PaymentMessageParser.parse(
            rawText = "TrueMoney Wallet: คืนเงิน 249.50 บาท จาก Shopee",
            sourcePackage = "th.co.truemoney.wallet",
            nowMillis = now,
            zoneId = zone,
        )
        assertNotNull(refund)
        assertEquals(TransactionType.REFUND, refund!!.detectedType)
        assertEquals(24_950L, refund.amountMinor)
        assertEquals("Shopee", refund.merchantName)

        // English USD card spend
        val usd = PaymentMessageParser.parse(
            rawText = "Card spend USD 12.99 at Netflix",
            sourcePackage = null,
            nowMillis = now,
            zoneId = zone,
        )
        assertNotNull(usd)
        assertEquals(TransactionType.EXPENSE, usd!!.detectedType)
        assertEquals(1_299L, usd.amountMinor)
        assertEquals("USD", usd.currencyCode)
        assertEquals("Netflix", usd.merchantName)

        // Buddhist Era date conversion (23/12/2569 -> 2026-12-23)
        assertEquals(LocalDate.of(2026, 12, 23), PaymentMessageParser.parseDateFromText("วันที่ 23/12/2569"))
    }

    @Test
    fun duplicateDetector_andAutoLogRuleEvaluation_enforceWindowAndSkipPriority() {
        val baseTs = epochMillis(2026, 12, 23, 12, 30)
        val parsed = PaymentMessageParser.parse(
            rawText = "Paid THB 185.00 to 7-Eleven",
            sourcePackage = "com.kasikorn.retail.mbanking.wap",
            nowMillis = baseTs,
            zoneId = zone,
        )!!

        val existingNear = listOf(
            TransactionEntity(
                id = 42L,
                type = TransactionType.EXPENSE,
                amountMinor = 18_500L,
                accountId = 1L,
                categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                payeeName = "Other",
                timestampMillis = baseTs - 4L * 60_000L, // 4 min earlier -> inside 10-min window
            ),
        )
        assertEquals(42L, DuplicateDetector.findDuplicateTransactionId(parsed, existingNear, windowMinutes = 10, zoneId = zone))

        val existingFarSameMerchant = listOf(
            TransactionEntity(
                id = 99L,
                type = TransactionType.EXPENSE,
                amountMinor = 18_500L,
                accountId = 1L,
                categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                payeeName = "  7-eleven ",
                timestampMillis = epochMillis(2026, 12, 23, 8, 0), // 4.5h earlier, same day + same merchant
            ),
        )
        assertEquals(99L, DuplicateDetector.findDuplicateTransactionId(parsed, existingFarSameMerchant, windowMinutes = 10, zoneId = zone))

        val existingFarDifferentMerchant = listOf(
            TransactionEntity(
                id = 100L,
                type = TransactionType.EXPENSE,
                amountMinor = 18_500L,
                accountId = 1L,
                categoryId = SeedDefaults.FOOD_CATEGORY_ID,
                payeeName = "Starbucks",
                timestampMillis = epochMillis(2026, 12, 23, 8, 0),
            ),
        )
        assertNull(DuplicateDetector.findDuplicateTransactionId(parsed, existingFarDifferentMerchant, windowMinutes = 10, zoneId = zone))

        // Rule priority: SKIP beats wildcard AUTO_LOG; duplicate forces AUTO_LOG into QueueForReview
        val wildcardAuto = AutoLogRuleEntity(id = 1L, packageName = null, merchantPattern = "*", action = AutoLogAction.AUTO_LOG)
        val skipSeven = AutoLogRuleEntity(id = 2L, packageName = null, merchantPattern = "7-Eleven", action = AutoLogAction.SKIP)

        assertTrue(
            DuplicateDetector.evaluateAutoLogRule(parsed, "Paid THB 185.00 to 7-Eleven", null, listOf(wildcardAuto, skipSeven), null)
                is AutoLogDecision.Skip,
        )
        assertTrue(
            DuplicateDetector.evaluateAutoLogRule(parsed, "Paid THB 185.00 to 7-Eleven", null, listOf(wildcardAuto), duplicateOfTransactionId = 42L)
                is AutoLogDecision.QueueForReview,
        )
        assertTrue(
            DuplicateDetector.evaluateAutoLogRule(parsed, "Paid THB 185.00 to 7-Eleven", null, listOf(wildcardAuto), duplicateOfTransactionId = null)
                is AutoLogDecision.AutoLogNow,
        )
    }

    @Test
    fun receiptTextParser_extractsMerchantTotalAndLineItems() {
        val ocrText = """
            TAX INVOICE (ABB)
            Cafe Amazon Silom
            Date: 23/12/2026 09:15
            Iced Latte 2 x 65.00 130.00
            Croissant 85.00
            SUBTOTAL 215.00
            VAT 7% 15.05
            GRAND TOTAL 230.05
            CASH 500.00
            CHANGE 269.95
        """.trimIndent()

        val result = ReceiptTextParser.parse(ocrText, nowMillis = epochMillis(2026, 12, 23, 9, 15), zoneId = zone)
        assertEquals("Cafe Amazon Silom", result.merchantName)
        assertEquals(23_005L, result.totalMinor)
        assertEquals(2, result.lineItems.size)
        assertEquals("Iced Latte", result.lineItems[0].itemName)
        assertEquals(2.0, result.lineItems[0].quantity, 0.001)
        assertEquals(13_000L, result.lineItems[0].totalMinor)
        assertEquals("Croissant", result.lineItems[1].itemName)
        assertEquals(8_500L, result.lineItems[1].totalMinor)
    }

    @Test
    fun localAskEngine_answersCategoryPayeeTopCategoriesAndSavingsOffline() {
        val today = LocalDate.of(2026, 12, 23)
        val cfg = MoneyFormatConfig(currencySymbol = "฿")
        val txs = listOf(
            TransactionWithDetails(
                TransactionEntity(1L, TransactionType.EXPENSE, 20_000L, 1L, categoryId = SeedDefaults.FOOD_CATEGORY_ID, payeeName = "7-Eleven", timestampMillis = epochMillis(2026, 12, 10)),
            ),
            TransactionWithDetails(
                TransactionEntity(2L, TransactionType.REFUND, 5_000L, 1L, refundForCategoryId = SeedDefaults.FOOD_CATEGORY_ID, payeeName = "7-Eleven", timestampMillis = epochMillis(2026, 12, 11)),
            ),
            TransactionWithDetails(
                TransactionEntity(3L, TransactionType.EXPENSE, 50_000L, 1L, categoryId = SeedDefaults.SHOPPING_CATEGORY_ID, payeeName = "Uniqlo", timestampMillis = epochMillis(2026, 12, 12)),
            ),
            TransactionWithDetails(
                TransactionEntity(4L, TransactionType.INCOME, 200_000L, 1L, categoryId = SeedDefaults.SALARY_CATEGORY_ID, payeeName = "Employer", timestampMillis = epochMillis(2026, 12, 1)),
            ),
            TransactionWithDetails(
                TransactionEntity(5L, TransactionType.TRANSFER, 100_000L, 1L, toAccountId = 2L, timestampMillis = epochMillis(2026, 12, 5)),
            ),
        )

        // Net Food = 200 - 50 = ฿150
        val foodAns = LocalAskEngine.answer("How much on food this month?", txs, categoriesById, cfg, today, zone)
        assertTrue(foodAns.headline.contains("150"))

        // Top 2 categories -> #1 Shopping (฿500), #2 Food (฿150)
        val topAns = LocalAskEngine.answer("Top 2 categories this month", txs, categoriesById, cfg, today, zone)
        assertTrue(topAns.headline.contains("Shopping"))
        assertTrue(topAns.detail.contains("Food"))

        // Payee search: 7-Eleven -> ฿150
        val payeeAns = LocalAskEngine.answer("How much at 7-Eleven this month?", txs, categoriesById, cfg, today, zone)
        assertTrue(payeeAns.headline.contains("150"))

        // Income vs expense -> Net ฿1,350 (2,000 - 650, transfer excluded)
        val flowAns = LocalAskEngine.answer("Income vs expense this month", txs, categoriesById, cfg, today, zone)
        assertTrue(flowAns.headline.contains("1,350"))
    }
}
