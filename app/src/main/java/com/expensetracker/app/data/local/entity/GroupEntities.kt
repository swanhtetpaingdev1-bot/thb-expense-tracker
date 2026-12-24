package com.expensetracker.app.data.local.entity

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "expense_groups",
    indices = [
        Index(value = ["isArchived"]),
    ],
)
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val currencyCode: String = "THB",
    val isArchived: Boolean = false,
    val note: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(
    tableName = "group_members",
    foreignKeys = [
        ForeignKey(
            entity = GroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["groupId"]),
    ],
)
data class GroupMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val groupId: Long,
    val name: String,
    val isSelf: Boolean = false,
)

/**
 * Local offline split row linking a group expense share to a member.
 *
 * TODO(Phase 3B): `paidByMemberId` intentionally has no formal FK in v5; when deleting a
 * `GroupMemberEntity` in Phase 3B, block deletion or cascade/cleanup any splits where
 * `paidByMemberId == deletedMemberId` inside a DB transaction so no orphaned rows remain.
 */
@Serializable
@Entity(
    tableName = "group_expense_splits",
    foreignKeys = [
        ForeignKey(
            entity = GroupEntity::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = GroupMemberEntity::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["groupId"]),
        Index(value = ["paidByMemberId"]),
        Index(value = ["memberId"]),
        Index(value = ["transactionId"]),
        Index(value = ["timestampMillis"]),
    ],
)
data class GroupExpenseSplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val groupId: Long,
    val title: String,
    val totalAmountMinor: Long,
    val paidByMemberId: Long,
    val memberId: Long,
    val shareMinor: Long,
    val isSettled: Boolean = false,
    val transactionId: Long? = null,
    val countOnlyMyShareInBudget: Boolean = false,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class GroupWithDetails(
    @Embedded val group: GroupEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "groupId",
    )
    val members: List<GroupMemberEntity> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "groupId",
    )
    val splits: List<GroupExpenseSplitEntity> = emptyList(),
)
