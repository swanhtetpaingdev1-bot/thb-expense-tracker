package com.expensetracker.app.domain.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.TextPaint
import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object PdfReportExporter {
    private const val PAGE_WIDTH = 595 // A4 width in points (72 dpi)
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN_X = 36f
    private const val MARGIN_TOP = 42f
    private const val MARGIN_BOTTOM = 44f

    private val fileDateFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val generatedFmt = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.US)
    private val rowDateFmt = DateTimeFormatter.ofPattern("d MMM yy", Locale.US)

    fun defaultPdfFileName(date: LocalDate = LocalDate.now()): String =
        "thb_finance_report_${date.format(fileDateFmt)}.pdf"

    suspend fun exportToUri(
        context: Context,
        uri: Uri,
        periodLabel: String,
        report: PeriodReport,
        transactions: List<TransactionWithDetails>,
        accountsById: Map<Long, AccountEntity>,
        categoriesById: Map<Long, CategoryEntity>,
        formatConfig: MoneyFormatConfig,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Result<Int> = runCatching {
        withContext(Dispatchers.IO) {
            val safeConfig = formatConfig.copy(hideBalances = false)
            val document = PdfDocument()
            try {
                val writer = PageWriter(document)
                writer.drawReportHeader(periodLabel, ZonedDateTime.now(zoneId).format(generatedFmt))
                writer.drawSummaryBlock(report, safeConfig)
                writer.drawCategoryBreakdown(report, safeConfig)
                writer.drawIncomeBreakdown(report, safeConfig)
                writer.drawTransactionTable(transactions, accountsById, categoriesById, safeConfig, zoneId)
                writer.finishCurrentPage()

                val stream = context.contentResolver.openOutputStream(uri)
                    ?: error("Unable to open PDF output stream")
                stream.use { out -> document.writeTo(out) }
                transactions.size
            } finally {
                document.close()
            }
        }
    }

    private class PageWriter(private val document: PdfDocument) {
        private var pageNumber = 0
        private var currentPage: PdfDocument.Page? = null
        private var canvas: Canvas = Canvas()
        private var y = MARGIN_TOP

        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 10f
            typeface = Typeface.SANS_SERIF
        }
        private val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 118, 110)
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(51, 65, 85)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 9.5f
            typeface = Typeface.SANS_SERIF
        }
        private val mutedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 9f
            typeface = Typeface.SANS_SERIF
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.8f
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(241, 245, 249)
            style = Paint.Style.FILL
        }

        init {
            startNewPage()
        }

        private fun startNewPage() {
            finishCurrentPage()
            pageNumber += 1
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = document.startPage(info)
            currentPage = page
            canvas = page.canvas
            y = MARGIN_TOP
        }

        fun finishCurrentPage() {
            val page = currentPage ?: return
            val footerText = "Page $pageNumber · Money Flow Local Report"
            page.canvas.drawText(footerText, MARGIN_X, PAGE_HEIGHT - 18f, mutedPaint)
            document.finishPage(page)
            currentPage = null
        }

        private fun ensureSpace(heightNeeded: Float, onPageBreak: (() -> Unit)? = null) {
            if (y + heightNeeded > PAGE_HEIGHT - MARGIN_BOTTOM) {
                startNewPage()
                onPageBreak?.invoke()
            }
        }

        fun drawReportHeader(periodLabel: String, generatedAt: String) {
            canvas.drawText("Money Flow — Financial Report", MARGIN_X, y, titlePaint)
            y += 18f
            canvas.drawText("Period: $periodLabel   ·   Generated: $generatedAt", MARGIN_X, y, subtitlePaint)
            y += 12f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, linePaint)
            y += 18f
        }

        fun drawSummaryBlock(report: PeriodReport, config: MoneyFormatConfig) {
            ensureSpace(96f)
            val flow = report.cashFlow
            val boxTop = y
            val boxBottom = y + 74f
            canvas.drawRect(MARGIN_X, boxTop, PAGE_WIDTH - MARGIN_X, boxBottom, fillPaint)

            val colWidth = (PAGE_WIDTH - 2 * MARGIN_X) / 3f
            val row1Y = boxTop + 18f
            val row2Y = boxTop + 50f

            drawMetric(MARGIN_X + 10f, row1Y, "Income", MoneyFormatter.format(flow.totalIncomeMinor, config, forceVisible = true))
            drawMetric(MARGIN_X + 10f + colWidth, row1Y, "Net Expenses", MoneyFormatter.format(flow.netExpenseMinor, config, forceVisible = true))
            drawMetric(MARGIN_X + 10f + colWidth * 2, row1Y, "Refunds Deducted", MoneyFormatter.format(flow.totalRefundsMinor, config, forceVisible = true))

            val rateStr = flow.savingsRatePercent?.let {
                "${BigDecimal.valueOf(it).setScale(1, RoundingMode.HALF_UP)}%"
            } ?: "—"
            drawMetric(MARGIN_X + 10f, row2Y, "Net Cash Flow", MoneyFormatter.format(flow.netSavingsMinor, config, forceVisible = true))
            drawMetric(MARGIN_X + 10f + colWidth, row2Y, "Savings Rate", rateStr)
            drawMetric(MARGIN_X + 10f + colWidth * 2, row2Y, "Gross Expenses", MoneyFormatter.format(flow.grossExpenseMinor, config, forceVisible = true))

            y = boxBottom + 20f
        }

        private fun drawMetric(x: Float, topY: Float, label: String, value: String) {
            canvas.drawText(label, x, topY, mutedPaint)
            canvas.drawText(value, x, topY + 14f, headerPaint)
        }

        fun drawCategoryBreakdown(report: PeriodReport, config: MoneyFormatConfig) {
            ensureSpace(44f)
            canvas.drawText("Spending by Category & Sub-category (Refund-Netted)", MARGIN_X, y, sectionPaint)
            y += 16f

            if (report.expenseBreakdown.isEmpty()) {
                canvas.drawText("No net expenses recorded in this period.", MARGIN_X, y, mutedPaint)
                y += 22f
                return
            }

            drawCategoryTableHeader("Net Amount")
            for (row in report.expenseBreakdown) {
                ensureSpace(18f) { drawCategoryTableHeader("Net Amount") }
                val pctStr = "${BigDecimal.valueOf(row.share.toDouble() * 100.0).setScale(1, RoundingMode.HALF_UP)}%"
                val amtStr = MoneyFormatter.format(row.netAmountMinor, config, forceVisible = true)
                canvas.drawText(truncate(row.name, 38), MARGIN_X, y, bodyPaint)
                drawRightAligned(amtStr, PAGE_WIDTH - MARGIN_X - 65f, y, bodyPaint)
                drawRightAligned(pctStr, PAGE_WIDTH - MARGIN_X, y, bodyPaint)
                y += 15f

                for (sub in row.subCategories) {
                    ensureSpace(15f) { drawCategoryTableHeader("Net Amount") }
                    val subAmt = MoneyFormatter.format(sub.netAmountMinor, config, forceVisible = true)
                    val subPct = "${BigDecimal.valueOf(sub.shareOfParent.toDouble() * 100.0).setScale(0, RoundingMode.HALF_UP)}%"
                    canvas.drawText("   ↳ ${truncate(sub.name, 34)}", MARGIN_X, y, mutedPaint)
                    drawRightAligned(subAmt, PAGE_WIDTH - MARGIN_X - 65f, y, mutedPaint)
                    drawRightAligned(subPct, PAGE_WIDTH - MARGIN_X, y, mutedPaint)
                    y += 14f
                }
            }
            y += 12f
        }

        fun drawIncomeBreakdown(report: PeriodReport, config: MoneyFormatConfig) {
            if (report.incomeBreakdown.isEmpty()) return
            ensureSpace(44f)
            canvas.drawText("Income by Category & Sub-category", MARGIN_X, y, sectionPaint)
            y += 16f

            drawCategoryTableHeader("Amount")
            for (row in report.incomeBreakdown) {
                ensureSpace(18f) { drawCategoryTableHeader("Amount") }
                val pctStr = "${BigDecimal.valueOf(row.share.toDouble() * 100.0).setScale(1, RoundingMode.HALF_UP)}%"
                val amtStr = MoneyFormatter.format(row.netAmountMinor, config, forceVisible = true)
                canvas.drawText(truncate(row.name, 38), MARGIN_X, y, bodyPaint)
                drawRightAligned(amtStr, PAGE_WIDTH - MARGIN_X - 65f, y, bodyPaint)
                drawRightAligned(pctStr, PAGE_WIDTH - MARGIN_X, y, bodyPaint)
                y += 15f

                for (sub in row.subCategories) {
                    ensureSpace(15f) { drawCategoryTableHeader("Amount") }
                    val subAmt = MoneyFormatter.format(sub.netAmountMinor, config, forceVisible = true)
                    val subPct = "${BigDecimal.valueOf(sub.shareOfParent.toDouble() * 100.0).setScale(0, RoundingMode.HALF_UP)}%"
                    canvas.drawText("   ↳ ${truncate(sub.name, 34)}", MARGIN_X, y, mutedPaint)
                    drawRightAligned(subAmt, PAGE_WIDTH - MARGIN_X - 65f, y, mutedPaint)
                    drawRightAligned(subPct, PAGE_WIDTH - MARGIN_X, y, mutedPaint)
                    y += 14f
                }
            }
            y += 12f
        }

        private fun drawCategoryTableHeader(amountHeader: String = "Net Amount") {
            canvas.drawText("Category", MARGIN_X, y, headerPaint)
            drawRightAligned(amountHeader, PAGE_WIDTH - MARGIN_X - 65f, y, headerPaint)
            drawRightAligned("Share", PAGE_WIDTH - MARGIN_X, y, headerPaint)
            y += 5f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, linePaint)
            y += 13f
        }

        fun drawTransactionTable(
            transactions: List<TransactionWithDetails>,
            accountsById: Map<Long, AccountEntity>,
            categoriesById: Map<Long, CategoryEntity>,
            config: MoneyFormatConfig,
            zoneId: ZoneId,
        ) {
            ensureSpace(44f)
            canvas.drawText("Transaction Log (${transactions.size})", MARGIN_X, y, sectionPaint)
            y += 16f

            if (transactions.isEmpty()) {
                canvas.drawText("No transactions in this period.", MARGIN_X, y, mutedPaint)
                return
            }

            drawTxTableHeader()
            for (detail in transactions) {
                ensureSpace(18f) { drawTxTableHeader() }
                val tx = detail.transaction
                val dateStr = Instant.ofEpochMilli(tx.timestampMillis).atZone(zoneId).toLocalDate().format(rowDateFmt)
                val typeStr = tx.type.name.take(4)
                val catName = when (tx.type) {
                    TransactionType.TRANSFER -> {
                        val toName = tx.toAccountId?.let { accountsById[it]?.name } ?: "Account"
                        "→ $toName"
                    }
                    TransactionType.REFUND -> categoriesById[tx.refundForCategoryId ?: tx.categoryId]?.name ?: "Refund"
                    else -> categoriesById[tx.categoryId]?.name ?: if (tx.isSplit) "Split" else "Other"
                }
                val desc = listOfNotNull(
                    tx.payeeName?.takeIf { it.isNotBlank() },
                    catName.takeIf { it.isNotBlank() },
                    tx.note?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                val accName = accountsById[tx.accountId]?.name.orEmpty()
                val sign = when (tx.type) {
                    TransactionType.INCOME, TransactionType.REFUND -> "+"
                    TransactionType.EXPENSE -> "-"
                    TransactionType.TRANSFER -> "⇄"
                }
                val amtStr = "$sign${MoneyFormatter.format(tx.amountMinor, config, forceVisible = true)}"

                canvas.drawText(dateStr, MARGIN_X, y, bodyPaint)
                canvas.drawText(typeStr, MARGIN_X + 58f, y, mutedPaint)
                canvas.drawText(truncate(desc, 38), MARGIN_X + 94f, y, bodyPaint)
                canvas.drawText(truncate(accName, 14), MARGIN_X + 345f, y, mutedPaint)
                drawRightAligned(amtStr, PAGE_WIDTH - MARGIN_X, y, bodyPaint)
                y += 15f
            }
        }

        private fun drawTxTableHeader() {
            canvas.drawText("Date", MARGIN_X, y, headerPaint)
            canvas.drawText("Type", MARGIN_X + 58f, y, headerPaint)
            canvas.drawText("Payee / Category / Note", MARGIN_X + 94f, y, headerPaint)
            canvas.drawText("Account", MARGIN_X + 345f, y, headerPaint)
            drawRightAligned("Amount", PAGE_WIDTH - MARGIN_X, y, headerPaint)
            y += 5f
            canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, linePaint)
            y += 13f
        }

        private fun drawRightAligned(text: String, rightX: Float, baselineY: Float, paint: Paint) {
            val w = paint.measureText(text)
            canvas.drawText(text, rightX - w, baselineY, paint)
        }

        private fun truncate(text: String, maxChars: Int): String =
            if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
    }
}
