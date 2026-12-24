package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.RecurringRuleDao
import com.expensetracker.app.data.local.dao.TransactionDao

class PayeeRepository(
    private val transactionDao: TransactionDao,
    private val recurringRuleDao: RecurringRuleDao,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
) {
    suspend fun renamePayee(oldName: String, newName: String): Result<Unit> = runCatching {
        val cleanOld = oldName.trim()
        val cleanNew = newName.trim()
        require(cleanOld.isNotEmpty() && cleanNew.isNotEmpty()) { "Payee name cannot be empty" }
        runInTransaction {
            transactionDao.renamePayee(cleanOld, cleanNew)
            recurringRuleDao.renamePayee(cleanOld, cleanNew)
        }
    }

    suspend fun mergePayees(sourceNames: List<String>, targetName: String): Result<Int> = runCatching {
        val cleanTarget = targetName.trim()
        require(cleanTarget.isNotEmpty()) { "Target store/payee name cannot be empty" }
        val distinctSources = sourceNames.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        require(distinctSources.isNotEmpty()) { "Select at least one payee to merge" }
        runInTransaction {
            for (src in distinctSources) {
                transactionDao.renamePayee(src, cleanTarget)
                recurringRuleDao.renamePayee(src, cleanTarget)
            }
        }
        distinctSources.size
    }
}
