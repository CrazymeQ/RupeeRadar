package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface IgnoredMessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<IgnoredMessageEntity>)

    @Query("SELECT EXISTS(SELECT 1 FROM ignored_messages WHERE message_hash = :hash)")
    suspend fun isIgnored(hash: String): Boolean

    @Query("SELECT * FROM ignored_messages")
    suspend fun getAll(): List<IgnoredMessageEntity>

    @Query("DELETE FROM ignored_messages WHERE message_hash IN (:hashes)")
    suspend fun deleteAll(hashes: List<String>)
}

@Dao
interface CardStatementDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: CardStatementEntity): Long

    @Query("SELECT * FROM card_statements WHERE account_id = :accountId ORDER BY received_at DESC")
    fun observeForAccount(accountId: Long): Flow<List<CardStatementEntity>>

    @Query("SELECT * FROM card_statements WHERE account_id IS NOT NULL")
    fun observeAssigned(): Flow<List<CardStatementEntity>>

    @Query("SELECT * FROM card_statements WHERE account_id IS NOT NULL")
    suspend fun getAssigned(): List<CardStatementEntity>

    @Query("SELECT * FROM card_statements WHERE account_id IS NULL AND card_tail IS NOT NULL")
    suspend fun getUnassigned(): List<CardStatementEntity>

    @Query("UPDATE card_statements SET account_id = :accountId WHERE id = :id")
    suspend fun assign(id: Long, accountId: Long)
}
