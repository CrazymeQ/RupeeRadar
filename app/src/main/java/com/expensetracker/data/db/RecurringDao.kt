package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RecurringDao {
    @Insert
    suspend fun insert(recurring: RecurringEntity): Long

    @Insert
    suspend fun insertAll(rows: List<RecurringEntity>)

    @Update
    suspend fun update(recurring: RecurringEntity)

    @Query("SELECT * FROM recurring WHERE id = :id")
    suspend fun getById(id: Long): RecurringEntity?

    /** Everything, including dismissed items (the detector must not re-suggest those). */
    @Query("SELECT * FROM recurring")
    suspend fun getAll(): List<RecurringEntity>

    @Query("SELECT * FROM recurring WHERE status != 'DISMISSED' ORDER BY day_of_month")
    fun observeActive(): Flow<List<RecurringEntity>>

    @Query("UPDATE recurring SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: RecurringStatus)

    @Query("UPDATE recurring SET last_reminded_for = :dueDate WHERE id = :id")
    suspend fun setLastReminded(id: Long, dueDate: Long)

    @Query("DELETE FROM recurring WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Number of transactions still pointing at [id]. */
    @Query("SELECT COUNT(*) FROM transactions WHERE recurring_id = :id")
    suspend fun usageCount(id: Long): Int
}
