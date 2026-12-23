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
    tableName = "savings_goals",
    indices = [
        Index(value = ["isArchived"]),
        Index(value = ["linkedAccountId"]),
    ],
)
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val targetMinor: Long,
    val savedMinor: Long = 0L,
    val targetEpochDay: Long? = null,
    val linkedAccountId: Long? = null,
    val colorHex: String,
    val iconName: String,
    val sortOrder: Int = 0,
    val isArchived: Boolean = false,
)

@Serializable
@Entity(
    tableName = "goal_contributions",
    foreignKeys = [
        ForeignKey(
            entity = SavingsGoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["goalId"]),
        Index(value = ["timestampMillis"]),
    ],
)
data class GoalContributionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val goalId: Long,
    val amountMinor: Long,
    val note: String? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class SavingsGoalWithContributions(
    @Embedded val goal: SavingsGoalEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "goalId",
    )
    val contributions: List<GoalContributionEntity> = emptyList(),
)
