package com.expensetracker.app.data.repository

import com.expensetracker.app.data.local.dao.GroupDao
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupExpenseSplitEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.GroupWithDetails
import com.expensetracker.app.data.local.entity.TransactionType
import com.expensetracker.app.domain.finance.GroupSettlementCalculator
import com.expensetracker.app.domain.finance.MoneyFormatter
import kotlinx.coroutines.flow.Flow

class GroupRepository(
    private val groupDao: GroupDao,
    private val transactionRepository: TransactionRepository? = null,
    private val runInTransaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
    private val onWidgetRefresh: suspend () -> Unit = {},
) {
    fun observeGroupsWithDetails(): Flow<List<GroupWithDetails>> =
        groupDao.observeAllWithDetails()

    suspend fun createGroup(
        name: String,
        currencyCode: String = "THB",
        note: String? = null,
        selfMemberName: String = "You",
        extraMemberNames: List<String> = emptyList(),
    ): Result<Long> = runCatching {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Group name cannot be empty" }
        val cleanCurrency = currencyCode.trim().uppercase().ifBlank { "THB" }
        val cleanSelf = selfMemberName.trim().ifBlank { "You" }
        var createdId = 0L
        runInTransaction {
            createdId = groupDao.insertGroup(
                GroupEntity(
                    name = cleanName,
                    currencyCode = cleanCurrency,
                    note = note?.trim()?.takeIf { it.isNotEmpty() },
                    createdAtMillis = System.currentTimeMillis(),
                ),
            )
            groupDao.insertMember(
                GroupMemberEntity(groupId = createdId, name = cleanSelf, isSelf = true),
            )
            extraMemberNames
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .forEach { memberName ->
                    groupDao.insertMember(
                        GroupMemberEntity(groupId = createdId, name = memberName, isSelf = false),
                    )
                }
        }
        createdId
    }

    suspend fun updateGroup(group: GroupEntity): Result<Unit> = runCatching {
        val cleanName = group.name.trim()
        require(cleanName.isNotEmpty()) { "Group name cannot be empty" }
        groupDao.updateGroup(
            group.copy(
                name = cleanName,
                currencyCode = group.currencyCode.trim().uppercase().ifBlank { "THB" },
                note = group.note?.trim()?.takeIf { it.isNotEmpty() },
            ),
        )
    }

    suspend fun toggleArchiveGroup(group: GroupEntity) {
        groupDao.updateGroup(group.copy(isArchived = !group.isArchived))
    }

    suspend fun deleteGroup(groupId: Long) {
        groupDao.deleteGroupById(groupId)
    }

    suspend fun addMember(
        groupId: Long,
        name: String,
        isSelf: Boolean = false,
    ): Result<Long> = runCatching {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Member name cannot be empty" }
        var id = 0L
        runInTransaction {
            if (isSelf) {
                groupDao.getMembersForGroupSync(groupId).forEach { existing ->
                    if (existing.isSelf) {
                        groupDao.updateMember(existing.copy(isSelf = false))
                    }
                }
            }
            id = groupDao.insertMember(
                GroupMemberEntity(groupId = groupId, name = cleanName, isSelf = isSelf),
            )
        }
        id
    }

    suspend fun renameMember(member: GroupMemberEntity, newName: String): Result<Unit> = runCatching {
        val clean = newName.trim()
        require(clean.isNotEmpty()) { "Member name cannot be empty" }
        groupDao.updateMember(member.copy(name = clean))
    }

    suspend fun setSelfMember(groupId: Long, memberId: Long) {
        runInTransaction {
            groupDao.getMembersForGroupSync(groupId).forEach { member ->
                val shouldBeSelf = member.id == memberId
                if (member.isSelf != shouldBeSelf) {
                    groupDao.updateMember(member.copy(isSelf = shouldBeSelf))
                }
            }
        }
    }

    /**
     * Phase 3A hygiene guard: `group_expense_splits.paidByMemberId` intentionally has no formal
     * SQLite FK in Room v5, so block deleting any member referenced as payer on existing splits.
     */
    suspend fun deleteMember(memberId: Long): Result<Unit> = runCatching {
        runInTransaction {
            val payerRefs = groupDao.countSplitsPaidByMember(memberId)
            if (payerRefs > 0) {
                throw IllegalStateException(
                    "Cannot delete this member while they are the payer on $payerRefs split row(s). Delete or settle/remove those bills first.",
                )
            }
            groupDao.deleteMemberById(memberId)
        }
    }

    suspend fun logSharedBill(
        groupId: Long,
        title: String,
        totalAmountMinor: Long,
        paidByMemberId: Long,
        memberSharesMinor: Map<Long, Long>,
        timestampMillis: Long = System.currentTimeMillis(),
        logToMyTransactions: Boolean = false,
        countOnlyMyShareInBudget: Boolean = true,
        accountId: Long? = null,
        categoryId: Long? = null,
        groupName: String = "Group",
        note: String? = null,
    ): Result<Unit> {
        val result = runCatching {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "Bill title cannot be empty" }
            val validatedShares = GroupSettlementCalculator
                .validateCustomShares(totalAmountMinor, memberSharesMinor)
                .getOrThrow()

            val members = groupDao.getMembersForGroupSync(groupId)
            val selfMember = members.firstOrNull { it.isSelf }
            val myShareMinor = selfMember?.let { validatedShares[it.id] } ?: 0L

            var linkedTxId: Long? = null
            val txRepo = transactionRepository
            if (logToMyTransactions && txRepo != null && accountId != null) {
                val txAmountMinor = if (countOnlyMyShareInBudget && myShareMinor > 0L) {
                    myShareMinor
                } else {
                    totalAmountMinor
                }
                val totalFormatted = MoneyFormatter.minorToPlainDecimal(totalAmountMinor)
                val combinedNote = buildString {
                    append("$groupName: $cleanTitle (Total $totalFormatted")
                    if (countOnlyMyShareInBudget && myShareMinor > 0L && myShareMinor != totalAmountMinor) {
                        append(", my share ${MoneyFormatter.minorToPlainDecimal(myShareMinor)}")
                    }
                    append(")")
                    if (!note.isNullOrBlank()) {
                        append(" · ").append(note.trim())
                    }
                }.take(TransactionRepository.MAX_NOTE_LENGTH)

                linkedTxId = txRepo.saveTransaction(
                    type = TransactionType.EXPENSE,
                    amountMinor = txAmountMinor,
                    accountId = accountId,
                    categoryId = categoryId,
                    subCategoryId = null,
                    refundForCategoryId = null,
                    payeeName = cleanTitle,
                    note = combinedNote,
                    timestampMillis = timestampMillis,
                    hasTime = false,
                    isSplit = false,
                    splits = emptyList(),
                    tagIds = emptyList(),
                ).getOrThrow()
            }

            runInTransaction {
                val splitRows = validatedShares.map { (memberId, shareMinor) ->
                    GroupExpenseSplitEntity(
                        groupId = groupId,
                        title = cleanTitle,
                        totalAmountMinor = totalAmountMinor,
                        paidByMemberId = paidByMemberId,
                        memberId = memberId,
                        shareMinor = shareMinor,
                        isSettled = memberId == paidByMemberId,
                        transactionId = if (memberId == selfMember?.id) linkedTxId else null,
                        countOnlyMyShareInBudget = countOnlyMyShareInBudget,
                        timestampMillis = timestampMillis,
                    )
                }
                groupDao.insertAllSplitsReplace(splitRows)
            }
        }
        if (result.isSuccess && logToMyTransactions) {
            onWidgetRefresh()
        }
        return result
    }

    suspend fun markBillSettled(splitIds: List<Long>) {
        if (splitIds.isEmpty()) return
        groupDao.markSplitIdsSettled(splitIds)
    }

    suspend fun markTransferSettled(
        groupId: Long,
        fromMember: GroupMemberEntity,
        toMember: GroupMemberEntity,
        amountMinor: Long,
    ): Result<Unit> = runCatching {
        require(amountMinor > 0L) { "Settlement amount must be greater than zero" }
        runInTransaction {
            groupDao.insertSplit(
                GroupExpenseSplitEntity(
                    groupId = groupId,
                    title = "Settlement: ${fromMember.name} → ${toMember.name}",
                    totalAmountMinor = amountMinor,
                    paidByMemberId = fromMember.id,
                    memberId = toMember.id,
                    shareMinor = amountMinor,
                    isSettled = false,
                    timestampMillis = System.currentTimeMillis(),
                ),
            )
            // If all member net balances are now zero, close out all unsettled rows cleanly.
            val members = groupDao.getMembersForGroupSync(groupId)
            val splits = groupDao.getSplitsForGroupSync(groupId)
            val summary = GroupSettlementCalculator.summarizeGroup(
                GroupWithDetails(
                    group = GroupEntity(id = groupId, name = ""),
                    members = members,
                    splits = splits,
                ),
            )
            if (summary.balances.all { it.netBalanceMinor == 0L }) {
                groupDao.markAllUnsettledInGroupSettled(groupId)
            }
        }
    }

    suspend fun deleteBill(splitIds: List<Long>) {
        if (splitIds.isEmpty()) return
        runInTransaction {
            groupDao.deleteSplitsByIds(splitIds)
        }
    }
}
