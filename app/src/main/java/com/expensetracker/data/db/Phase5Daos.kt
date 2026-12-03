package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UnrecognizedDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: UnrecognizedMessageEntity): Long

    @Query("SELECT * FROM unrecognized_messages ORDER BY received_at DESC")
    fun observeAll(): Flow<List<UnrecognizedMessageEntity>>

    @Query("SELECT COUNT(*) FROM unrecognized_messages WHERE body IS NOT NULL")
    fun observeOpenCount(): Flow<Int>

    @Query("SELECT * FROM unrecognized_messages WHERE body IS NOT NULL")
    suspend fun getOpen(): List<UnrecognizedMessageEntity>

    @Query("SELECT * FROM unrecognized_messages")
    suspend fun getAll(): List<UnrecognizedMessageEntity>

    @Query("DELETE FROM unrecognized_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Text-less entries are kept as a record for a while, then dropped. */
    @Query("DELETE FROM unrecognized_messages WHERE body IS NULL AND received_at < :before")
    suspend fun deleteEmptyBefore(before: Long)

    /** Drops the text of messages older than [before]; the entry stays. */
    @Query("UPDATE unrecognized_messages SET body = NULL WHERE body IS NOT NULL AND received_at < :before")
    suspend fun clearBodiesBefore(before: Long): Int
}

@Dao
interface SmsTemplateDao {
    @Insert
    suspend fun insert(t: SmsTemplateEntity): Long

    @Query("SELECT * FROM sms_templates WHERE sender_code = :code ORDER BY hit_count DESC")
    suspend fun forSender(code: String): List<SmsTemplateEntity>

    @Query("SELECT * FROM sms_templates")
    suspend fun getAll(): List<SmsTemplateEntity>

    @Query("SELECT * FROM sms_templates ORDER BY sender_code")
    fun observeAll(): Flow<List<SmsTemplateEntity>>

    @Query("UPDATE sms_templates SET hit_count = hit_count + 1 WHERE id = :id")
    suspend fun recordHit(id: Long)

    @Query("DELETE FROM sms_templates WHERE id = :id")
    suspend fun delete(id: Long)
}
