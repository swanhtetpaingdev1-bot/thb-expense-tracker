package com.expensetracker.app.domain.capture

import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.domain.finance.PayeeStatsCalculator
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class CaptureConfidence {
    HIGH,
    MEDIUM,
    LOW,
}

data class ParsedPaymentMessage(
    val detectedType: TransactionType,
    val amountMinor: Long,
    val currencyCode: String,
    val merchantName: String?,
    val timestampMillis: Long,
    val confidence: CaptureConfidence,
    val fingerprintHash: String,
)

/**
 * Pluggable interface for extracting transaction drafts from notifications, SMS text,
 * or OCR text. Future on-device LLM/ML models can implement this without touching repositories.
 */
interface CaptureParser {
    fun parse(
        rawText: String,
        sourcePackage: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        defaultCurrencyCode: String = "THB",
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ParsedPaymentMessage?
}

object PaymentMessageParser : CaptureParser {
    private val currencySymbolToCode = mapOf(
        "฿" to "THB",
        "thb" to "THB",
        "บาท" to "THB",
        "$" to "USD",
        "usd" to "USD",
        "€" to "EUR",
        "eur" to "EUR",
        "¥" to "JPY",
        "jpy" to "JPY",
        "£" to "GBP",
        "gbp" to "GBP",
        "sgd" to "SGD",
        "mmk" to "MMK",
        "vnd" to "VND",
    )

    // Strip balance fragments so we never accidentally pick remaining balance instead of tx amount
    private val balanceClauseRegex = Regex(
        """(?i)(คงเหลือ|ยอดคงเหลือ|ยอดเงินคงเหลือ|remaining\s*bal(?:ance)?|avail(?:able)?\s*bal(?:ance)?|balance|bal\.?)\s*[:：]?\s*(?:THB|USD|EUR|JPY|GBP|SGD|฿|\$|€|¥|£)?\s*[0-9,]+(?:\.[0-9]{1,2})?\s*(?:บาท|THB|USD|EUR|JPY|GBP|SGD)?""",
    )

    // Matches currency before amount: "THB 1,250.50", "฿85", "$12.99"
    private val prefixAmountRegex = Regex(
        """(?i)(THB|USD|EUR|JPY|GBP|SGD|MMK|VND|฿|\$|€|¥|£)\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.([0-9]{1,2}))?""",
    )

    // Matches amount before currency: "1,250.50 บาท", "185.00 THB", "500บาท"
    private val suffixAmountRegex = Regex(
        """(?i)([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.([0-9]{1,2}))?\s*(บาท|THB|USD|EUR|JPY|GBP|SGD|MMK|VND|฿)""",
    )

    // Contextual fallback amount after payment verbs when no currency symbol is present
    private val contextualAmountRegex = Regex(
        """(?i)(?:เงินออก|เงินเข้า|โอนเงิน|โอนออก|รับเงิน|รับโอน|ชำระเงิน|ชำระ|จ่ายเงิน|จ่าย|คืนเงิน|amount|paid|spent|transfer(?:red)?|received|debited|credited|refund)\s*[:：]?\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.([0-9]{1,2}))?""",
    )

    private val merchantPatterns = listOf(
        Regex("""(?:โอน/ชำระไปยัง|โอนไปยัง|ชำระไปยัง|จ่ายไปยัง|ไปยัง|จ่ายที่|ชำระที่|ที่ร้าน|ร้าน|ที่)\s*[:：]?\s*([^\n\r,;|()]{2,55})"""),
        Regex("""(?i)(?:paid\s+to|transfer(?:red)?\s+to|payment\s+(?:to|at)|spent\s+at|purchase\s+at|merchant|payee|store|at|to|from)\s*[:：]?\s*([^\n\r,;|()]{2,55})"""),
        Regex("""(?:จาก)\s*[:：]?\s*([^\n\r,;|()]{2,55})"""),
    )

    private val timeRegex = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
    private val isoDateRegex = Regex("""\b(20\d{2})-(\d{2})-(\d{2})\b""")
    private val dmyDateRegex = Regex("""\b(\d{1,2})[/-](\d{1,2})[/-](\d{2,4})\b""")

    private val refundKeywords = listOf("refund", "reversed", "reversal", "cashback", "คืนเงิน", "เงินคืน", "ยกเลิกรายการ")
    private val incomeKeywords = listOf("เงินเข้า", "รับเงิน", "รับโอน", "เงินเดือน", "received", "credited", "deposit", "incoming", "salary")
    private val ownTransferKeywords = listOf("own account", "between accounts", "บัญชีตนเอง", "โอนระหว่างบัญชี")
    private val expenseKeywords = listOf(
        "เงินออก", "โอนเงิน", "โอนออก", "ชำระเงิน", "ชำระ", "จ่ายเงิน", "จ่าย", "ตัดบัญชี", "ถอนเงิน", "ซื้อ",
        "paid", "payment", "spent", "purchase", "debit", "debited", "withdrawn", "charged", "bill", "promptpay", "transfer",
    )

    private val trailingNoiseRegex = Regex(
        """(?i)\s*(?:via\s+.*|through\s+.*|on\s+\d{1,2}[/-]\d{1,2}.*|เวลา\s*\d{1,2}:\d{2}.*|บัญชี\s*[xX\d-]+.*|ref\.?\s*[:#]?\s*\S+.*|หมายเลข.*|สำเร็จ.*|เรียบร้อย.*)$""",
    )

    override fun parse(
        rawText: String,
        sourcePackage: String?,
        nowMillis: Long,
        defaultCurrencyCode: String,
        zoneId: ZoneId,
    ): ParsedPaymentMessage? {
        val cleanedFull = rawText.replace('\u00A0', ' ').trim()
        if (cleanedFull.isEmpty()) return null

        // Remove balance clauses first so transaction amount is extracted cleanly
        val textWithoutBalance = balanceClauseRegex.replace(cleanedFull, " ")
        val amountMatch = extractAmount(textWithoutBalance, defaultCurrencyCode)
            ?: return null

        val (amountMinor, currencyCode, hadExplicitCurrency) = amountMatch
        if (amountMinor <= 0L) return null

        val detectedType = detectType(textWithoutBalance)
        val merchant = extractMerchant(textWithoutBalance, sourcePackage)
        val timestampMillis = extractTimestamp(cleanedFull, nowMillis, zoneId)

        val hasStrongKeyword = hasAnyKeyword(textWithoutBalance.lowercase(), refundKeywords + incomeKeywords + expenseKeywords)
        val confidence = when {
            hadExplicitCurrency && hasStrongKeyword -> CaptureConfidence.HIGH
            hadExplicitCurrency || (hasStrongKeyword && merchant != null) -> CaptureConfidence.MEDIUM
            else -> CaptureConfidence.LOW
        }

        val fingerprint = computeFingerprint(
            timestampMillis = timestampMillis,
            amountMinor = amountMinor,
            detectedType = detectedType,
            merchantName = merchant,
            zoneId = zoneId,
        )

        return ParsedPaymentMessage(
            detectedType = detectedType,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            merchantName = merchant,
            timestampMillis = timestampMillis,
            confidence = confidence,
            fingerprintHash = fingerprint,
        )
    }

    fun computeFingerprint(
        timestampMillis: Long,
        amountMinor: Long,
        detectedType: TransactionType,
        merchantName: String?,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val bucket10Min = timestampMillis / (10L * 60_000L)
        val day = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate().toEpochDay()
        val normMerchant = merchantName?.takeIf { it.isNotBlank() }?.let { PayeeStatsCalculator.normalizeKey(it) }.orEmpty()
        val raw = "$day|$bucket10Min|$amountMinor|${detectedType.name}|$normMerchant"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    private fun extractAmount(text: String, defaultCurrencyCode: String): Triple<Long, String, Boolean>? {
        val prefix = prefixAmountRegex.find(text)
        val suffix = suffixAmountRegex.find(text)

        val chosen = when {
            prefix != null && suffix != null -> if (prefix.range.first <= suffix.range.first) prefix to true else suffix to false
            prefix != null -> prefix to true
            suffix != null -> suffix to false
            else -> null
        }

        if (chosen != null) {
            val (match, isPrefix) = chosen
            val curToken: String
            val wholePart: String
            val fracPart: String
            if (isPrefix) {
                curToken = match.groupValues[1]
                wholePart = match.groupValues[2]
                fracPart = match.groupValues[3]
            } else {
                wholePart = match.groupValues[1]
                fracPart = match.groupValues[2]
                curToken = match.groupValues[3]
            }
            val minor = parseToMinorBigDecimal(wholePart, fracPart) ?: return null
            val code = currencySymbolToCode[curToken.trim().lowercase()] ?: defaultCurrencyCode.uppercase()
            return Triple(minor, code, true)
        }

        val ctx = contextualAmountRegex.find(text) ?: return null
        val minor = parseToMinorBigDecimal(ctx.groupValues[1], ctx.groupValues[2]) ?: return null
        return Triple(minor, defaultCurrencyCode.uppercase(), false)
    }

    internal fun parseToMinorBigDecimal(wholeWithCommas: String, fraction: String): Long? {
        val cleanWhole = wholeWithCommas.replace(",", "").trim()
        if (cleanWhole.isEmpty() || !cleanWhole.all { it.isDigit() }) return null
        val numberStr = if (fraction.isNotBlank()) "$cleanWhole.$fraction" else cleanWhole
        return runCatching {
            BigDecimal(numberStr)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrNull()
    }

    private fun detectType(text: String): TransactionType {
        val lower = text.lowercase()
        return when {
            hasAnyKeyword(lower, refundKeywords) -> TransactionType.REFUND
            hasAnyKeyword(lower, ownTransferKeywords) -> TransactionType.TRANSFER
            hasAnyKeyword(lower, incomeKeywords) -> TransactionType.INCOME
            else -> TransactionType.EXPENSE
        }
    }

    private fun hasAnyKeyword(lower: String, keywords: List<String>): Boolean =
        keywords.any { lower.contains(it) }

    private fun extractMerchant(text: String, sourcePackage: String?): String? {
        for (regex in merchantPatterns) {
            val match = regex.find(text) ?: continue
            val candidate = sanitizeMerchant(match.groupValues[1])
            if (candidate != null) return candidate
        }
        // Fallback: if message has multiple lines and first line looks like an app/merchant title without numbers
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size >= 2) {
            val first = lines[0]
            if (first.length in 2..40 && !first.any { it.isDigit() } && !isGenericBankHeader(first)) {
                return first
            }
        }
        return knownAppFallbackName(sourcePackage)
    }

    private fun sanitizeMerchant(raw: String): String? {
        var cleaned = trailingNoiseRegex.replace(raw.trim(), "").trim()
        cleaned = cleaned.trimEnd('.', '-', ':', '/', ' ')
        // Skip account mask strings like "xxx-x-x1234-x" or pure digits/amounts
        if (cleaned.length < 2) return null
        if (cleaned.all { it.isDigit() || it == 'x' || it == 'X' || it == '-' || it == '.' || it == ',' || it == ' ' }) {
            return null
        }
        if (cleaned.lowercase() in setOf("account", "your account", "promptpay", "thb", "บาท", "บัญชี")) {
            return null
        }
        return cleaned.take(50)
    }

    private fun isGenericBankHeader(line: String): Boolean {
        val l = line.lowercase()
        return l in setOf(
            "k plus", "scb easy", "krungthai next", "bangkok bank", "truemoney", "truemoney wallet",
            "ttb touch", "kma", "mymo", "alert", "notification", "แจ้งเตือน", "รายการเงินออก", "รายการเงินเข้า",
        )
    }

    private fun knownAppFallbackName(packageName: String?): String? = when (packageName) {
        "com.kasikorn.retail.mbanking.wap" -> "K PLUS"
        "com.scb.phone" -> "SCB EASY"
        "ktbcs.netbank" -> "Krungthai NEXT"
        "com.bbl.mobilebanking" -> "Bangkok Bank"
        "com.krungsri.kma" -> "KMA Krungsri"
        "com.TMBTOUCH.PRODUCTION" -> "ttb touch"
        "com.gsb.mymo" -> "MyMo"
        "th.co.truemoney.wallet" -> "TrueMoney"
        "com.google.android.apps.walletnfcrel" -> "Google Wallet"
        else -> null
    }

    private fun extractTimestamp(text: String, nowMillis: Long, zoneId: ZoneId): Long {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val parsedDate = parseDateFromText(text)
        val parsedTime = timeRegex.find(text)?.let { m ->
            val h = m.groupValues[1].toIntOrNull()
            val min = m.groupValues[2].toIntOrNull()
            if (h != null && min != null && h in 0..23 && min in 0..59) LocalTime.of(h, min) else null
        }
        if (parsedDate == null && parsedTime == null) return nowMillis
        val date = parsedDate ?: nowZdt.toLocalDate()
        val time = parsedTime ?: nowZdt.toLocalTime()
        return date.atTime(time).atZone(zoneId).toInstant().toEpochMilli()
    }

    internal fun parseDateFromText(text: String): LocalDate? {
        isoDateRegex.find(text)?.let { m ->
            val y = normalizeYear(m.groupValues[1].toIntOrNull() ?: return null)
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val d = m.groupValues[3].toIntOrNull() ?: return null
            return runCatching { LocalDate.of(y, mo, d) }.getOrNull()
        }
        dmyDateRegex.find(text)?.let { m ->
            val d = m.groupValues[1].toIntOrNull() ?: return null
            val mo = m.groupValues[2].toIntOrNull() ?: return null
            val rawY = m.groupValues[3].toIntOrNull() ?: return null
            val y = normalizeYear(rawY)
            return runCatching { LocalDate.of(y, mo, d) }.getOrNull()
        }
        return null
    }

    private fun normalizeYear(rawYear: Int): Int = when {
        rawYear in 2500..2650 -> rawYear - 543 // Buddhist Era (พ.ศ.) to Gregorian
        rawYear in 0..99 -> {
            val expanded = 2000 + rawYear
            if (expanded >= 2055) expanded - 43 else expanded // Handle 2-digit BE like 69 -> 2026
        }
        else -> rawYear
    }
}
