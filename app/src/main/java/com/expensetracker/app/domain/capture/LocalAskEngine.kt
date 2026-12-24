package com.expensetracker.app.domain.capture

import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.data.local.entity.TransactionWithDetails
import com.expensetracker.app.domain.finance.MoneyFormatConfig
import com.expensetracker.app.domain.finance.MoneyFormatter
import com.expensetracker.app.domain.finance.PeriodType
import com.expensetracker.app.domain.finance.PeriodWindowCalculator
import com.expensetracker.app.domain.finance.ReportCalculator
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

data class LocalAskAnswer(
    val query: String,
    val headline: String,
    val detail: String,
    val periodLabel: String,
    val matchedCount: Int,
)

/**
 * 100% offline deterministic query engine answering plain-English spending questions
 * directly against local Room data (zero network calls).
 */
object LocalAskEngine {
    val sampleQueries: List<String> = listOf(
        "How much on food this month?",
        "Top 3 categories this month",
        "Total coffee last week",
        "Income vs expense this month",
        "Biggest expense this month",
    )

    private val topNRegex = Regex("""top\s+(\d+)""")

    fun answer(
        query: String,
        transactions: List<TransactionWithDetails>,
        categoriesById: Map<Long, CategoryEntity>,
        formatConfig: MoneyFormatConfig,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): LocalAskAnswer {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return LocalAskAnswer(
                query = trimmed,
                headline = "Ask anything about your local finances",
                detail = "Try \"How much on food this month?\" or \"Top 3 categories\".",
                periodLabel = "",
                matchedCount = 0,
            )
        }

        val lower = trimmed.lowercase()
        val fixedClock = Clock.fixed(today.atStartOfDay(zoneId).toInstant(), zoneId)
        val (periodType, offset) = detectPeriod(lower)
        val window = PeriodWindowCalculator.compute(
            type = periodType,
            offset = offset,
            clock = fixedClock,
            zoneId = zoneId,
        )
        val periodTx = transactions.filter {
            it.transaction.timestampMillis in window.range.startInclusive until window.range.endExclusive
        }

        // 1. Top N categories
        if (lower.contains("top") && (lower.contains("categor") || lower.contains("spend") || lower.contains("where"))) {
            val n = topNRegex.find(lower)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 10) ?: 3
            val breakdown = ReportCalculator.computeExpenseBreakdown(periodTx, categoriesById).take(n)
            if (breakdown.isEmpty()) {
                return LocalAskAnswer(trimmed, "No expenses in ${window.label}", "Nothing spent in this period yet.", window.label, 0)
            }
            val top = breakdown.first()
            val detail = breakdown.mapIndexed { idx, row ->
                val pct = BigDecimal.valueOf(row.share.toDouble() * 100.0).setScale(0, RoundingMode.HALF_UP)
                "${idx + 1}. ${row.name}: ${MoneyFormatter.format(row.netAmountMinor, formatConfig)} ($pct%)"
            }.joinToString("\n")
            return LocalAskAnswer(
                query = trimmed,
                headline = "#1 ${top.name} · ${MoneyFormatter.format(top.netAmountMinor, formatConfig)}",
                detail = detail,
                periodLabel = window.label,
                matchedCount = periodTx.count { it.transaction.type == TransactionType.EXPENSE },
            )
        }

        // 2. Biggest / largest expense
        if (lower.contains("biggest") || lower.contains("largest") || lower.contains("most expensive")) {
            val biggest = periodTx
                .filter { it.transaction.type == TransactionType.EXPENSE }
                .maxByOrNull { it.transaction.amountMinor }
            if (biggest == null) {
                return LocalAskAnswer(trimmed, "No expenses in ${window.label}", "No expense entries recorded.", window.label, 0)
            }
            val tx = biggest.transaction
            val label = tx.payeeName?.takeIf { it.isNotBlank() }
                ?: tx.note?.takeIf { it.isNotBlank() }
                ?: categoriesById[tx.categoryId]?.name
                ?: "Expense"
            return LocalAskAnswer(
                query = trimmed,
                headline = MoneyFormatter.format(tx.amountMinor, formatConfig),
                detail = "Biggest expense in ${window.label}: $label",
                periodLabel = window.label,
                matchedCount = 1,
            )
        }

        // 3. Income vs Expense / Savings summary
        if (lower.contains("income") || lower.contains("saving") || lower.contains("save") || lower.contains("cash flow") || lower.contains("balance")) {
            val flow = ReportCalculator.computeCashFlow(periodTx)
            val rate = flow.savingsRatePercent?.let {
                "${BigDecimal.valueOf(it).setScale(1, RoundingMode.HALF_UP)}%"
            } ?: "—"
            return LocalAskAnswer(
                query = trimmed,
                headline = "Net ${MoneyFormatter.format(flow.netSavingsMinor, formatConfig)}",
                detail = "Income ${MoneyFormatter.format(flow.totalIncomeMinor, formatConfig)} · Net Spend ${MoneyFormatter.format(flow.netExpenseMinor, formatConfig)} · Savings rate $rate",
                periodLabel = window.label,
                matchedCount = periodTx.size,
            )
        }

        // 4. Category, sub-category, payee, or note keyword match
        val matchedCategory = findBestCategoryMatch(lower, categoriesById.values)
        if (matchedCategory != null) {
            val filtered = periodTx.filter { detail ->
                val tx = detail.transaction
                if (tx.type == TransactionType.TRANSFER || tx.type == TransactionType.INCOME) return@filter false
                tx.categoryId == matchedCategory.id ||
                    tx.subCategoryId == matchedCategory.id ||
                    tx.refundForCategoryId == matchedCategory.id ||
                    detail.splits.any { it.categoryId == matchedCategory.id || it.subCategoryId == matchedCategory.id }
            }
            val netMinor = computeNetForCategory(filtered, matchedCategory.id)
            return LocalAskAnswer(
                query = trimmed,
                headline = MoneyFormatter.format(netMinor, formatConfig),
                detail = "Net spend in ${matchedCategory.name} (${window.label}) across ${filtered.size} entry(s)",
                periodLabel = window.label,
                matchedCount = filtered.size,
            )
        }

        // 5. Keyword / payee search (strip stop words & timeframe words)
        val keyword = extractSearchKeyword(lower)
        if (keyword != null) {
            val matched = periodTx.filter { detail ->
                val tx = detail.transaction
                if (tx.type == TransactionType.TRANSFER) return@filter false
                tx.payeeName.orEmpty().lowercase().contains(keyword) ||
                    tx.note.orEmpty().lowercase().contains(keyword) ||
                    detail.tags.any { it.name.lowercase().contains(keyword) } ||
                    detail.receiptLineItems.any { it.itemName.lowercase().contains(keyword) }
            }
            val flow = ReportCalculator.computeCashFlow(matched)
            return LocalAskAnswer(
                query = trimmed,
                headline = MoneyFormatter.format(flow.netExpenseMinor, formatConfig),
                detail = if (matched.isEmpty()) {
                    "No transactions matching \"$keyword\" in ${window.label}."
                } else {
                    "Net spend matching \"$keyword\" in ${window.label} across ${matched.size} entry(s)"
                },
                periodLabel = window.label,
                matchedCount = matched.size,
            )
        }

        // 6. General total spend fallback
        val flow = ReportCalculator.computeCashFlow(periodTx)
        return LocalAskAnswer(
            query = trimmed,
            headline = MoneyFormatter.format(flow.netExpenseMinor, formatConfig),
            detail = "Total net spend in ${window.label} across ${periodTx.count { it.transaction.type == TransactionType.EXPENSE }} expense(s)",
            periodLabel = window.label,
            matchedCount = periodTx.size,
        )
    }

    private fun detectPeriod(lower: String): Pair<PeriodType, Int> = when {
        lower.contains("yesterday") -> PeriodType.DAY to -1
        lower.contains("today") -> PeriodType.DAY to 0
        lower.contains("last week") -> PeriodType.WEEK to -1
        lower.contains("this week") -> PeriodType.WEEK to 0
        lower.contains("last month") -> PeriodType.MONTH to -1
        lower.contains("this month") -> PeriodType.MONTH to 0
        lower.contains("last year") -> PeriodType.YEAR to -1
        lower.contains("this year") -> PeriodType.YEAR to 0
        lower.contains("all time") || lower.contains("ever") -> PeriodType.ALL_TIME to 0
        else -> PeriodType.MONTH to 0
    }

    private fun findBestCategoryMatch(lowerQuery: String, categories: Collection<CategoryEntity>): CategoryEntity? {
        val active = categories.filter { !it.isArchived }
        // Exact full name substring match first (preferring longer/more specific names such as sub-categories)
        active
            .filter { lowerQuery.contains(it.name.lowercase()) }
            .maxByOrNull { it.name.length }
            ?.let { return it }

        // Token match against individual words of category name (e.g., "food" matches "Food & Dining", "coffee" matches "Cafe & Coffee").
        // Prefer more matched tokens; on a tie (e.g., "food" matches both "Food & Dining" and "Street Food"), prefer parent categories.
        val queryTokens = lowerQuery.split(Regex("""[^a-z0-9\u0E00-\u0E7F]+""")).filter { it.length >= 3 }.toSet()
        return active
            .mapNotNull { cat ->
                val catTokens = cat.name.lowercase().split(Regex("""[^a-z0-9\u0E00-\u0E7F]+""")).filter { it.length >= 3 }
                val hits = catTokens.count { it in queryTokens }
                if (hits > 0) cat to hits else null
            }
            .maxWithOrNull(
                compareBy<Pair<CategoryEntity, Int>> { it.second }
                    .thenBy { if (it.first.parentCategoryId == null) 1 else 0 }
                    .thenBy { -it.first.name.length },
            )
            ?.first
    }

    private fun computeNetForCategory(details: List<TransactionWithDetails>, categoryId: Long): Long {
        var total = 0L
        for (detail in details) {
            val tx = detail.transaction
            if (tx.isSplit && detail.splits.isNotEmpty()) {
                for (split in detail.splits) {
                    if (split.categoryId == categoryId || split.subCategoryId == categoryId) {
                        total += if (split.isRefund) -split.amountMinor else split.amountMinor
                    }
                }
            } else if (tx.type == TransactionType.REFUND) {
                total -= tx.amountMinor
            } else if (tx.type == TransactionType.EXPENSE) {
                total += tx.amountMinor
            }
        }
        return total.coerceAtLeast(0L)
    }

    private fun extractSearchKeyword(lower: String): String? {
        val stopWords = setOf(
            "how", "much", "did", "i", "spend", "spent", "spending", "total", "on", "at", "for", "in", "of",
            "the", "my", "this", "last", "today", "yesterday", "week", "month", "year", "all", "time",
            "what", "was", "is", "show", "me", "expenses", "expense", "money", "cost",
        )
        val tokens = lower
            .split(Regex("""[^a-z0-9\u0E00-\u0E7F-]+"""))
            .map { it.trim('-') }
            .filter { it.length >= 2 && it !in stopWords }
        return tokens.joinToString(" ").takeIf { it.isNotBlank() }
    }
}
