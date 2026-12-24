package com.expensetracker.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.expensetracker.app.data.local.entity.GroupEntity
import com.expensetracker.app.data.local.entity.GroupExpenseSplitEntity
import com.expensetracker.app.data.local.entity.GroupMemberEntity
import com.expensetracker.app.data.local.entity.GroupWithDetails
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {
    @Transaction
    @Query("SELECT * FROM expense_groups ORDER BY isArchived ASC, createdAtMillis DESC")
    fun observeAllWithDetails(): Flow<List<GroupWithDetails>>

    @Query("SELECT * FROM expense_groups ORDER BY id ASC")
    suspend fun getAllGroupsSync(): List<GroupEntity>

    @Query("SELECT * FROM group_members ORDER BY id ASC")
    suspend fun getAllMembersSync(): List<GroupMemberEntity>

    @Query("SELECT * FROM group_expense_splits ORDER BY id ASC")
    suspend fun getAllSplitsSync(): List<GroupExpenseSplitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroup(group: GroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllGroupsReplace(groups: List<GroupEntity>)

    @Update
    suspend fun updateGroup(group: GroupEntity)

    @Query("DELETE FROM expense_groups WHERE id = :id")
    suspend fun deleteGroupById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMember(member: GroupMemberEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllMembersReplace(members: List<GroupMemberEntity>)

    @Query("DELETE FROM group_members WHERE id = :id")
    suspend fun deleteMemberById(id: Long)

    @Update
    suspend fun updateMember(member: GroupMemberEntity)

    @Query("SELECT * FROM group_members WHERE groupId = :groupId ORDER BY isSelf DESC, id ASC")
    suspend fun getMembersForGroupSync(groupId: Long): List<GroupMemberEntity>

    @Query("SELECT * FROM group_expense_splits WHERE groupId = :groupId ORDER BY timestampMillis DESC, id DESC")
    suspend fun getSplitsForGroupSync(groupId: Long): List<GroupExpenseSplitEntity>

    @Query("SELECT COUNT(*) FROM group_expense_splits WHERE paidByMemberId = :memberId")
    suspend fun countSplitsPaidByMember(memberId: Long): Int

    @Query("UPDATE group_expense_splits SET isSettled = 1 WHERE groupId = :groupId AND isSettled = 0")
    suspend fun markAllUnsettledInGroupSettled(groupId: Long)

    @Query("UPDATE group_expense_splits SET isSettled = 1 WHERE id IN (:ids)")
    suspend fun markSplitIdsSettled(ids: List<Long>)

    @Query("DELETE FROM group_expense_splits WHERE id IN (:ids)")
    suspend fun deleteSplitsByIds(ids: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSplit(split: GroupExpenseSplitEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSplitsReplace(splits: List<GroupExpenseSplitEntity>)

    @Update
    suspend fun updateSplit(split: GroupExpenseSplitEntity)

    @Query("DELETE FROM group_expense_splits WHERE id = :id")
    suspend fun deleteSplitById(id: Long)

    @Query("DELETE FROM group_expense_splits")
    suspend fun deleteAllSplits()

    @Query("DELETE FROM group_members")
    suspend fun deleteAllMembers()

    @Query("DELETE FROM expense_groups")
    suspend fun deleteAllGroups()
}
