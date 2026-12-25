package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.entity.AccountEntity
import com.expensetracker.app.data.local.entity.AutoLogRuleEntity
import com.expensetracker.app.data.local.entity.BudgetEntity
import com.expensetracker.app.data.local.entity.CategoryEntity
import com.expensetracker.app.data.local.entity.DailyCheckInEntity
import com.expensetracker.app.data.local.entity.FxRateCacheEntity
import com.expensetracker.app.data.local.entity.GoalContributionEntity
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupExpenseSplitEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.InvestmentHoldingEntity
import com.expensetracker.app.data.local.entity.LoanEntity
import com.expensetracker.app.data.local.entity.LoanPaymentEntity
import com.expensetracker.app.data.local.entity.PendingCaptureEntity
import com.expensetracker.app.data.local.entity.ReceiptLineItemEntity
import com.expensetracker.app.data.local.entity.RecurringRuleEntity
import com.expensetracker.app.data.local.entity.SavingsGoalEntity
import com.expensetracker.app.data.local.entity.TagEntity
import com.expensetracker.app.data.local.entity.TransactionEntity
import com.expensetracker.app.data.local.entity.TransactionSplitEntity
import com.expensetracker.app.data.local.entity.TransactionTagCrossRef
import com.expensetracker.app.data.local.entity.TripEntity
import kotlinx.serialization.Serializable

@Serializable
data class AppBackupPayload(
    val schemaVersion: Int = 5,
    val exportedAtMillis: Long = 0L,
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val splits: List<TransactionSplitEntity> = emptyList(),
    val transactionTags: List<TransactionTagCrossRef> = emptyList(),
    val dailyCheckIns: List<DailyCheckInEntity> = emptyList(),
    // Phase 2 v4 tables (default emptyList() for backwards compatibility with Phase 1 v3 backups)
    val budgets: List<BudgetEntity> = emptyList(),
    val recurringRules: List<RecurringRuleEntity> = emptyList(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val goalContributions: List<GoalContributionEntity> = emptyList(),
    val loans: List<LoanEntity> = emptyList(),
    val loanPayments: List<LoanPaymentEntity> = emptyList(),
    val trips: List<TripEntity> = emptyList(),
    val fxRates: List<FxRateCacheEntity> = emptyList(),
    // Phase 3 v5 tables (default emptyList() for backwards compatibility with v3 and v4 backups)
    val receiptLineItems: List<ReceiptLineItemEntity> = emptyList(),
    val autoLogRules: List<AutoLogRuleEntity> = emptyList(),
    val pendingCaptures: List<PendingCaptureEntity> = emptyList(),
    val expenseGroups: List<GroupEntity> = emptyList(),
    val groupMembers: List<GroupMemberEntity> = emptyList(),
    val groupExpenseSplits: List<GroupExpenseSplitEntity> = emptyList(),
    val investmentHoldings: List<InvestmentHoldingEntity> = emptyList(),
)

data class BackupRestoreStats(
    val accountsRestored: Int,
    val categoriesRestored: Int,
    val transactionsRestored: Int,
    val budgetsRestored: Int = 0,
    val recurringRulesRestored: Int = 0,
    val savingsGoalsRestored: Int = 0,
    val loansRestored: Int = 0,
    val receiptLineItemsRestored: Int = 0,
    val autoLogRulesRestored: Int = 0,
    val groupsRestored: Int = 0,
    val investmentHoldingsRestored: Int = 0,
)

data class CsvPreview(
    val headers: List<String>,
    val rows: List<List<String>>,
)

data class CsvImportSource(
    val sourceName: String,
    val isZipArchive: Boolean,
    val candidates: List<com.expensetracker.app.domain.export.YnabCsvCandidate>,
    val selectedCandidateIndex: Int,
    val preview: CsvPreview,
)

data class CsvColumnMapping(
    val dateIndex: Int,
    val amountIndex: Int,
    val typeIndex: Int? = null,
    val categoryIndex: Int? = null,
    val subCategoryIndex: Int? = null,
    val accountIndex: Int? = null,
    val payeeIndex: Int? = null,
    val noteIndex: Int? = null,
    val currencyIndex: Int? = null,
    val tagIndex: Int? = null,
    val preset: com.expensetracker.app.domain.export.CsvImportPreset = com.expensetracker.app.domain.export.CsvImportPreset.AUTO_CUSTOM,
    val outflowIndex: Int? = null,
    val inflowIndex: Int? = null,
    val skipStartingBalances: Boolean = true,
    val importYnabTransfers: Boolean = true,
)
