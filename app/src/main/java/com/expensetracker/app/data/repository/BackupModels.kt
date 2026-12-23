package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import kotlinx.serialization.Serializable

@Serializable
data class AppBackupPayload(
    val schemaVersion: Int = 3,
    val exportedAtMillis: Long = 0L,
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val splits: List<TransactionSplitEntity> = emptyList(),
    val transactionTags: List<TransactionTagCrossRef> = emptyList(),
    val dailyCheckIns: List<DailyCheckInEntity> = emptyList(),
)

data class BackupRestoreStats(
    val accountsRestored: Int,
    val categoriesRestored: Int,
    val transactionsRestored: Int,
)

data class CsvPreview(
    val headers: List<String>,
    val rows: List<List<String>>,
)

data class CsvColumnMapping(
    val dateIndex: Int,
    val amountIndex: Int,
    val typeIndex: Int? = null,
    val categoryIndex: Int? = null,
    val accountIndex: Int? = null,
    val payeeIndex: Int? = null,
    val noteIndex: Int? = null,
)
