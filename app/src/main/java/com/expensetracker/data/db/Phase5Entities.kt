package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A bank SMS the parser could not read (Unrecognized inbox). [body] is
 * cleared after 30 days; the entry stays so the user still sees that a
 * message from that sender was missed.
 */
@Entity(tableName = "unrecognized_messages", indices = [Index(value = ["message_hash"], unique = true), Index("received_at")])
data class UnrecognizedMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String?,
    val body: String?,
    @ColumnInfo(name = "received_at")  val receivedAt: Long,
    @ColumnInfo(name = "message_hash") val messageHash: String
)

/** A user-made template for one SMS sender (see [com.expensetracker.parser.SmsTemplate]). */
@Entity(tableName = "sms_templates", indices = [Index("sender_code")])
data class SmsTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** [com.expensetracker.parser.AccountIdentity.institution] of the sender, e.g. "HDFCBK". */
    @ColumnInfo(name = "sender_code") val senderCode: String,
    val pattern: String,
    val direction: Direction,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "hit_count")  val hitCount: Int = 0
)
