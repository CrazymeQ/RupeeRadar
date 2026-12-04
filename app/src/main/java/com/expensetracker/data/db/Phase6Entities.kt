package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class LedgerDirection { LENT, BORROWED }

/**
 * Lend / borrow ledger (v6). LENT = they owe me; BORROWED = I owe them.
 * [sourceTxnId]: the split part ("owed to me") it came from, if any.
 * [settleTxnId]: the repayment transaction, if the user linked one.
 */
@Entity(tableName = "ledger_entries", indices = [Index("person"), Index("settled_at")])
data class LedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val direction: LedgerDirection,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    val note: String? = null,
    @ColumnInfo(name = "source_txn_id") val sourceTxnId: Long? = null,
    @ColumnInfo(name = "settled_at") val settledAt: Long? = null,
    @ColumnInfo(name = "settle_txn_id") val settleTxnId: Long? = null
)

/** Savings goal (v6): manual contributions only. */
@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "target_paise") val targetPaise: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val archived: Boolean = false
)

@Entity(
    tableName = "goal_contributions",
    foreignKeys = [ForeignKey(entity = SavingsGoalEntity::class, parentColumns = ["id"], childColumns = ["goal_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("goal_id")]
)
data class GoalContributionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "goal_id") val goalId: Long,
    @ColumnInfo(name = "amount_paise") val amountPaise: Long,
    val at: Long,
    val note: String? = null
)
