package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A message the user deleted. A history re-scan skips it, so deleted
 * transactions stay deleted. Key: [com.expensetracker.parser.HashComputer.messageHash].
 */
@Entity(tableName = "ignored_messages")
data class IgnoredMessageEntity(
    @PrimaryKey
    @ColumnInfo(name = "message_hash") val messageHash: String,
    @ColumnInfo(name = "ignored_at")   val ignoredAt: Long
)

/**
 * What the bank's statement SMS said for one card cycle ("Total of Rs X or
 * minimum of Rs Y is due by DATE"). Compared with the app's own total on the
 * card statement screen.
 */
@Entity(
    tableName = "card_statements",
    indices = [Index(value = ["message_hash"], unique = true), Index(value = ["account_id"])]
)
data class CardStatementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "account_id")      val accountId: Long?,
    @ColumnInfo(name = "card_tail")       val cardTail: String?,
    @ColumnInfo(name = "total_due_paise") val totalDuePaise: Long,
    @ColumnInfo(name = "min_due_paise")   val minDuePaise: Long?,
    @ColumnInfo(name = "due_date")        val dueDate: Long?,
    /** When the SMS arrived — the statement (cycle end) date. */
    @ColumnInfo(name = "received_at")     val receivedAt: Long,
    @ColumnInfo(name = "message_hash")    val messageHash: String
)
