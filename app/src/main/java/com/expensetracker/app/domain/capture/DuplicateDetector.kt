package com.expensetracker.app.domain.capture

import com.expensetracker.app.data.local.entity.AutoLogAction
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.domain.finance.PayeeStatsCalculator
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

sealed class AutoLogDecision {
    data class Skip(val rule: AutoLogRuleEntity) : AutoLogDecision()
    data class AutoLogNow(val rule: AutoLogRuleEntity) : AutoLogDecision()
    data class QueueForReview(
        val matchedRule: AutoLogRuleEntity?,
        val reason: String,
    ) : AutoLogDecision()
}

object DuplicateDetector {
    /**
     * Checks existing transactions for a likely duplicate of [parsed]:
     * 1. Exact amount + type within +/- [windowMinutes], OR
     * 2. Same calendar day + exact amount + matching normalized merchant/payee name.
     */
    fun findDuplicateTransactionId(
        parsed: ParsedPaymentMessage,
        existingTransactions: List<TransactionEntity>,
        windowMinutes: Int = 10,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        val windowMillis = windowMinutes.coerceAtLeast(1) * 60_000L
        val parsedDay = Instant.ofEpochMilli(parsed.timestampMillis).atZone(zoneId).toLocalDate()
        val parsedMerchantKey = parsed.merchantName
            ?.takeIf { it.isNotBlank() }
            ?.let { PayeeStatsCalculator.normalizeKey(it) }

        // Pass 1: tight time-window match (same amount and type within +/- windowMinutes)
        existingTransactions.firstOrNull { tx ->
            tx.amountMinor == parsed.amountMinor &&
                tx.type == parsed.detectedType &&
                abs(tx.timestampMillis - parsed.timestampMillis) <= windowMillis
        }?.let { return it.id }

        // Pass 2: same calendar day + exact amount + matching merchant/payee
        if (parsedMerchantKey != null) {
            existingTransactions.firstOrNull { tx ->
                if (tx.amountMinor != parsed.amountMinor || tx.type != parsed.detectedType) return@firstOrNull false
                val txDay = Instant.ofEpochMilli(tx.timestampMillis).atZone(zoneId).toLocalDate()
                if (txDay != parsedDay) return@firstOrNull false
                val txPayee = tx.payeeName?.takeIf { it.isNotBlank() }?.let { PayeeStatsCalculator.normalizeKey(it) }
                txPayee != null && (txPayee == parsedMerchantKey || txPayee.contains(parsedMerchantKey) || parsedMerchantKey.contains(txPayee))
            }?.let { return it.id }
        }

        return null
    }

    /**
     * Evaluates enabled [AutoLogRuleEntity] rows against an incoming parsed capture.
     * Priority:
     * 1. Any matching SKIP rule ("Don't auto-log") wins immediately.
     * 2. Package-specific rules beat wildcard (`packageName == null`) rules.
     * 3. AUTO_LOG only triggers when `duplicateOfTransactionId == null` and confidence is HIGH.
     */
    fun evaluateAutoLogRule(
        parsed: ParsedPaymentMessage,
        rawText: String,
        sourcePackage: String?,
        rules: List<AutoLogRuleEntity>,
        duplicateOfTransactionId: Long?,
    ): AutoLogDecision {
        val matching = rules.filter { rule ->
            if (!rule.isEnabled) return@filter false
            val pkgMatches = rule.packageName.isNullOrBlank() ||
                rule.packageName.equals(sourcePackage, ignoreCase = true)
            if (!pkgMatches) return@filter false

            val pat = rule.merchantPattern.trim()
            if (pat.isEmpty() || pat == "*") {
                true
            } else {
                val merchantHit = parsed.merchantName?.contains(pat, ignoreCase = true) == true
                val rawHit = rawText.contains(pat, ignoreCase = true)
                merchantHit || rawHit
            }
        }

        // SKIP rules ("Don't auto-log") always take highest precedence
        val skipRule = matching
            .filter { it.action == AutoLogAction.SKIP }
            .sortedByDescending { if (it.packageName.isNullOrBlank()) 0 else 1 }
            .firstOrNull()
        if (skipRule != null) {
            return AutoLogDecision.Skip(skipRule)
        }

        val bestRule = matching
            .sortedWith(
                compareByDescending<AutoLogRuleEntity> { if (it.packageName.isNullOrBlank()) 0 else 1 }
                    .thenByDescending { it.merchantPattern.trim().length },
            )
            .firstOrNull()

        if (bestRule != null && bestRule.action == AutoLogAction.AUTO_LOG) {
            return when {
                duplicateOfTransactionId != null -> AutoLogDecision.QueueForReview(
                    matchedRule = bestRule,
                    reason = "Possible duplicate — queued for review",
                )
                parsed.confidence != CaptureConfidence.HIGH -> AutoLogDecision.QueueForReview(
                    matchedRule = bestRule,
                    reason = "Low/medium parser confidence — queued for review",
                )
                else -> AutoLogDecision.AutoLogNow(bestRule)
            }
        }

        return AutoLogDecision.QueueForReview(
            matchedRule = bestRule,
            reason = if (duplicateOfTransactionId != null) "Possible duplicate" else "Pending review",
        )
    }
}
