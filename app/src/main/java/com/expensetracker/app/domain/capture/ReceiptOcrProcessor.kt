package com.expensetracker.app.domain.capture

import android.content.Context
import android.net.Uri
import com.expensetracker.app.data.repository.ReceiptLineDraft
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ReceiptOcrResult(
    val rawText: String,
    val merchantName: String?,
    val totalMinor: Long?,
    val timestampMillis: Long?,
    val lineItems: List<ReceiptLineDraft>,
)

/**
 * Pure-Kotlin deterministic receipt OCR text parser (fully JVM unit-testable).
 * Extracts merchant header, total amount (`BigDecimal`), date, and editable line items.
 */
object ReceiptTextParser {
    private val totalKeywords = listOf(
        "grand total", "net total", "total amount", "amount due", "total", "net",
        "รวมทั้งสิ้น", "ยอดสุทธิ", "ยอดรวม", "รวมสุทธิ", "รวมเงิน",
    )
    private val skipSummaryKeywords = listOf(
        "subtotal", "sub total", "vat", "tax", "service charge", "discount", "change", "cash",
        "visa", "mastercard", "promptpay", "tender", "paid", "balance", "rounding",
        "ภาษี", "ส่วนลด", "เงินทอน", "รับเงิน", "เงินสด", "ค่าบริการ",
    )
    private val skipHeaderKeywords = listOf(
        "tax invoice", "receipt", "abb", "pos", "tel", "phone", "tax id", "branch",
        "ใบเสร็จ", "ใบกำกับภาษี", "เลขประจำตัว", "โทร",
    )

    // e.g. "2 x 65.00" or "2x 65.00 130.00" or "Iced Latte 2x65.00 130.00"
    private val qtyPriceLineRegex = Regex(
        """^(.{0,40}?)\s*(\d+(?:\.\d+)?)\s*[xX*]\s*(?:฿|THB|\$)?\s*([0-9,]+(?:\.[0-9]{1,2})?)(?:\s+(?:฿|THB|\$)?\s*([0-9,]+(?:\.[0-9]{1,2})?))?$""",
    )
    // e.g. "Pad Thai Goong       125.00"
    private val simpleItemPriceRegex = Regex(
        """^(.{2,42}?)\s+(?:฿|THB|\$)?\s*([0-9]{1,3}(?:,[0-9]{3})*|[0-9]+)\.([0-9]{2})\s*(?:฿|THB|บาท)?$""",
    )
    private val trailingAmountRegex = Regex(
        """(?:฿|THB|\$|€|¥|£)?\s*([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.([0-9]{1,2}))?\s*(?:บาท|THB|฿)?\s*$""",
    )

    fun parse(
        rawText: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ReceiptOcrResult {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            return ReceiptOcrResult(rawText, null, null, null, emptyList())
        }

        val merchant = extractMerchant(lines)
        val parsedDate = PaymentMessageParser.parseDateFromText(rawText)
        val timestampMillis = parsedDate?.let { date ->
            val time = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalTime()
            date.atTime(time).atZone(zoneId).toInstant().toEpochMilli()
        }

        val totalMinor = extractTotalMinor(lines)
        val items = extractLineItems(lines, totalMinor)

        return ReceiptOcrResult(
            rawText = rawText,
            merchantName = merchant,
            totalMinor = totalMinor,
            timestampMillis = timestampMillis,
            lineItems = items,
        )
    }

    private fun extractMerchant(lines: List<String>): String? {
        for (line in lines.take(6)) {
            val lower = line.lowercase()
            if (line.length !in 2..48) continue
            if (skipHeaderKeywords.any { lower.contains(it) }) continue
            val digitRatio = line.count { it.isDigit() }.toFloat() / line.length.toFloat()
            if (digitRatio > 0.35f) continue
            return line
        }
        return null
    }

    private fun extractTotalMinor(lines: List<String>): Long? {
        // 1. Look bottom-up for explicit total keywords (excluding subtotal/change/cash)
        for (i in lines.lastIndex downTo 0) {
            val line = lines[i]
            val lower = line.lowercase()
            if (lower.contains("subtotal") || lower.contains("sub total") || lower.contains("change") || lower.contains("เงินทอน")) {
                continue
            }
            if (totalKeywords.any { lower.contains(it) }) {
                val amt = parseTrailingAmount(line)
                    ?: lines.getOrNull(i + 1)?.let { parseTrailingAmount(it) }
                if (amt != null && amt > 0L) return amt
            }
        }
        // 2. Fallback: largest decimal amount in the bottom half of the receipt
        val bottomStart = (lines.size / 2).coerceAtLeast(0)
        return lines.subList(bottomStart, lines.size)
            .filterNot { l ->
                val low = l.lowercase()
                low.contains("change") || low.contains("cash") || low.contains("เงินทอน") || low.contains("รับเงิน")
            }
            .mapNotNull { parseTrailingAmount(it) }
            .filter { it in 100L..100_000_000L }
            .maxOrNull()
    }

    private fun extractLineItems(lines: List<String>, totalMinor: Long?): List<ReceiptLineDraft> {
        val result = mutableListOf<ReceiptLineDraft>()
        for (line in lines) {
            val lower = line.lowercase()
            if (totalKeywords.any { lower.contains(it) } || skipSummaryKeywords.any { lower.contains(it) }) {
                continue
            }

            val qtyMatch = qtyPriceLineRegex.find(line)
            if (qtyMatch != null) {
                val name = qtyMatch.groupValues[1].trim().ifBlank { "Item ${result.size + 1}" }
                val qty = qtyMatch.groupValues[2].toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
                val unitMinor = parseDecimalStringToMinor(qtyMatch.groupValues[3]) ?: continue
                val explicitTotal = qtyMatch.groupValues[4].takeIf { it.isNotBlank() }?.let { parseDecimalStringToMinor(it) }
                val computedTotal = explicitTotal ?: BigDecimal.valueOf(unitMinor)
                    .multiply(BigDecimal.valueOf(qty))
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact()
                if (computedTotal > 0L && (totalMinor == null || computedTotal <= totalMinor)) {
                    result.add(
                        ReceiptLineDraft(
                            itemName = name.take(60),
                            quantity = qty,
                            unitPriceMinor = unitMinor,
                            totalMinor = computedTotal,
                        ),
                    )
                }
                continue
            }

            val simpleMatch = simpleItemPriceRegex.find(line)
            if (simpleMatch != null) {
                val name = simpleMatch.groupValues[1].trim()
                if (name.length < 2 || name.all { it.isDigit() || it == '#' || it == '-' || it == ' ' }) continue
                val total = PaymentMessageParser.parseToMinorBigDecimal(
                    simpleMatch.groupValues[2],
                    simpleMatch.groupValues[3],
                ) ?: continue
                if (total > 0L && (totalMinor == null || total <= totalMinor)) {
                    result.add(
                        ReceiptLineDraft(
                            itemName = name.take(60),
                            quantity = 1.0,
                            unitPriceMinor = total,
                            totalMinor = total,
                        ),
                    )
                }
            }
        }
        return result.take(30)
    }

    private fun parseTrailingAmount(line: String): Long? {
        val m = trailingAmountRegex.find(line) ?: return null
        return PaymentMessageParser.parseToMinorBigDecimal(m.groupValues[1], m.groupValues[2])
    }

    private fun parseDecimalStringToMinor(raw: String): Long? {
        val clean = raw.replace(",", "").trim()
        return runCatching {
            BigDecimal(clean)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrNull()
    }
}

/**
 * On-device ML Kit Text Recognition wrapper. Properly closes the `TextRecognizer`
 * instance after each scan inside `try/finally` to prevent native resource leaks.
 */
object ReceiptOcrProcessor {
    suspend fun recognizeFile(
        context: Context,
        receiptFile: File,
    ): Result<ReceiptOcrResult> = runCatching {
        withContext(Dispatchers.IO) {
            val image = InputImage.fromFilePath(context, Uri.fromFile(receiptFile))
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val visionText = suspendCancellableCoroutine { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { text ->
                            if (cont.isActive) cont.resume(text.text)
                        }
                        .addOnFailureListener { err ->
                            if (cont.isActive) cont.resumeWithException(err)
                        }
                }
                ReceiptTextParser.parse(visionText)
            } finally {
                recognizer.close()
            }
        }
    }
}
