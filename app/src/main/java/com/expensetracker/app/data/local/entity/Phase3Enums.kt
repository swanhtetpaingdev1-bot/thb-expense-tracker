package com.expensetracker.app.data.local.entity

import kotlinx.serialization.Serializable

@Serializable
enum class AutoLogAction(val label: String) {
    AUTO_LOG("Auto-log"),
    QUEUE_DRAFT("Queue draft"),
    SKIP("Don't auto-log"),
}

@Serializable
enum class CaptureSource(val label: String) {
    NOTIFICATION("Notification"),
    PASTE("Pasted text"),
    SHARE("Shared"),
    RECEIPT("Receipt OCR"),
}

@Serializable
enum class CaptureStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    IGNORED("Skipped"),
    MERGED("Merged"),
}

@Serializable
enum class InvestmentKind(val label: String) {
    CASH("Cash / Deposit"),
    INDEX_FUND("Index Fund / ETF"),
    STOCK("Stock"),
    GOLD("Gold"),
    CRYPTO("Crypto"),
    OTHER("Other Asset"),
}
