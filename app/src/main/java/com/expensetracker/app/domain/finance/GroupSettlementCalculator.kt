package com.expensetracker.app.domain.finance

import com.expensetracker.app.data.local.entity.GroupExpenseSplitEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.GroupWithDetails
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

data class MemberBalance(
    val member: GroupMemberEntity,
    val paidMinor: Long,
    val owedMinor: Long,
    val netBalanceMinor: Long,
)

data class SettlementTransfer(
    val fromMember: GroupMemberEntity,
    val toMember: GroupMemberEntity,
    val amountMinor: Long,
)

data class SharedBillSummary(
    val billKey: String,
    val title: String,
    val totalAmountMinor: Long,
    val paidByMemberId: Long,
    val paidByName: String,
    val timestampMillis: Long,
    val isSettled: Boolean,
    val transactionId: Long?,
    val countOnlyMyShareInBudget: Boolean,
    val splitRows: List<GroupExpenseSplitEntity>,
)

data class GroupSummary(
    val groupWithDetails: GroupWithDetails,
    val balances: List<MemberBalance>,
    val settlements: List<SettlementTransfer>,
    val bills: List<SharedBillSummary>,
    val totalUnsettledMinor: Long,
    val myNetBalanceMinor: Long,
)

/**
 * Pure BigDecimal / Long-minor-unit offline group bill splitter and settlement simplifier.
 * Uses index pointers for older Android API compatibility.
 */
object GroupSettlementCalculator {

    /**
     * Splits `totalAmountMinor` evenly across `memberIds` using BigDecimal.divideAndRemainder,
     * assigning any 1-satang remainder starting with `remainderRecipientId` (usually payer or self).
     */
    fun computeEqualShares(
        totalAmountMinor: Long,
        memberIds: List<Long>,
        remainderRecipientId: Long? = null,
    ): Map<Long, Long> {
        require(totalAmountMinor > 0L) { "Total amount must be greater than zero" }
        require(memberIds.isNotEmpty()) { "Select at least one member" }
        val distinctIds = memberIds.distinct()
        val (quotient, remainder) = BigDecimal.valueOf(totalAmountMinor)
            .divideAndRemainder(BigDecimal.valueOf(distinctIds.size.toLong()))
        val baseShare = quotient.longValueExact()
        val extraCount = remainder.intValueExact()

        val orderedIds = if (remainderRecipientId != null && remainderRecipientId in distinctIds) {
            listOf(remainderRecipientId) + distinctIds.filter { it != remainderRecipientId }
        } else {
            distinctIds
        }

        val result = linkedMapOf<Long, Long>()
        orderedIds.forEachIndexed { idx, memberId ->
            result[memberId] = baseShare + if (idx < extraCount) 1L else 0L
        }
        return result
    }

    /**
     * Validates that custom exact shares are non-negative and sum exactly to `totalAmountMinor`.
     */
    fun validateCustomShares(
        totalAmountMinor: Long,
        sharesByMemberId: Map<Long, Long>,
    ): Result<Map<Long, Long>> = runCatching {
        require(totalAmountMinor > 0L) { "Total amount must be greater than zero" }
        require(sharesByMemberId.isNotEmpty()) { "Add at least one member share" }
        sharesByMemberId.forEach { (_, amount) ->
            require(amount >= 0L) { "Member shares cannot be negative" }
        }
        val total = sharesByMemberId.values.fold(BigDecimal.ZERO) { acc, v ->
            acc.add(BigDecimal.valueOf(v))
        }
        val expected = BigDecimal.valueOf(totalAmountMinor)
        val diff = expected.subtract(total)
        require(diff.compareTo(BigDecimal.ZERO) == 0) {
            val formattedDiff = diff.abs().movePointLeft(2).setScale(2, RoundingMode.HALF_UP).toPlainString()
            if (diff > BigDecimal.ZERO) {
                "Shares are short by $formattedDiff"
            } else {
                "Shares exceed total by $formattedDiff"
            }
        }
        sharesByMemberId
    }

    fun summarizeGroup(groupWithDetails: GroupWithDetails): GroupSummary {
        val members = groupWithDetails.members.sortedWith(compareByDescending<GroupMemberEntity> { it.isSelf }.thenBy { it.id })
        val membersById = members.associateBy { it.id }
        val unsettled = groupWithDetails.splits.filter { !it.isSettled }

        val balances = members.map { member ->
            val paid = unsettled
                .filter { it.paidByMemberId == member.id }
                .fold(BigDecimal.ZERO) { acc, s -> acc.add(BigDecimal.valueOf(s.shareMinor)) }
                .longValueExact()
            val owed = unsettled
                .filter { it.memberId == member.id }
                .fold(BigDecimal.ZERO) { acc, s -> acc.add(BigDecimal.valueOf(s.shareMinor)) }
                .longValueExact()
            MemberBalance(
                member = member,
                paidMinor = paid,
                owedMinor = owed,
                netBalanceMinor = paid - owed,
            )
        }

        val settlements = simplifySettlements(balances)
        val bills = groupWithDetails.splits
            .groupBy { "${it.timestampMillis}|${it.title}|${it.paidByMemberId}|${it.totalAmountMinor}" }
            .map { (key, rows) ->
                val first = rows.first()
                SharedBillSummary(
                    billKey = key,
                    title = first.title,
                    totalAmountMinor = first.totalAmountMinor,
                    paidByMemberId = first.paidByMemberId,
                    paidByName = membersById[first.paidByMemberId]?.name ?: "Former Member",
                    timestampMillis = first.timestampMillis,
                    isSettled = rows.all { it.isSettled },
                    transactionId = rows.firstOrNull { it.transactionId != null }?.transactionId,
                    countOnlyMyShareInBudget = rows.any { it.countOnlyMyShareInBudget },
                    splitRows = rows.sortedBy { it.id },
                )
            }
            .sortedWith(compareByDescending<SharedBillSummary> { it.timestampMillis }.thenByDescending { it.splitRows.maxOfOrNull { r -> r.id } ?: 0L })

        val totalUnsettledMinor = unsettled
            .filter { !it.title.startsWith("Settlement:") }
            .groupBy { "${it.timestampMillis}|${it.title}|${it.paidByMemberId}|${it.totalAmountMinor}" }
            .values
            .sumOf { rows -> rows.first().totalAmountMinor }

        val myNet = balances.firstOrNull { it.member.isSelf }?.netBalanceMinor ?: 0L

        return GroupSummary(
            groupWithDetails = groupWithDetails,
            balances = balances,
            settlements = settlements,
            bills = bills,
            totalUnsettledMinor = totalUnsettledMinor,
            myNetBalanceMinor = myNet,
        )
    }

    /**
     * Generates simplified minimum-transfer "Who owes whom" suggestions using greedy two-pointer matching.
     */
    fun simplifySettlements(balances: List<MemberBalance>): List<SettlementTransfer> {
        val debtors = balances
            .filter { it.netBalanceMinor < 0L }
            .sortedByDescending { abs(it.netBalanceMinor) }
        val creditors = balances
            .filter { it.netBalanceMinor > 0L }
            .sortedByDescending { it.netBalanceMinor }

        if (debtors.isEmpty() || creditors.isEmpty()) return emptyList()

        val debtorRem = LongArray(debtors.size) { abs(debtors[it].netBalanceMinor) }
        val creditorRem = LongArray(creditors.size) { creditors[it].netBalanceMinor }

        val transfers = mutableListOf<SettlementTransfer>()
        var dIdx = 0
        var cIdx = 0
        while (dIdx < debtors.size && cIdx < creditors.size) {
            val transferAmount = minOf(debtorRem[dIdx], creditorRem[cIdx])
            if (transferAmount > 0L) {
                transfers.add(
                    SettlementTransfer(
                        fromMember = debtors[dIdx].member,
                        toMember = creditors[cIdx].member,
                        amountMinor = transferAmount,
                    ),
                )
            }
            debtorRem[dIdx] -= transferAmount
            creditorRem[cIdx] -= transferAmount
            if (debtorRem[dIdx] == 0L) dIdx += 1
            if (creditorRem[cIdx] == 0L) cIdx += 1
        }
        return transfers
    }
}
