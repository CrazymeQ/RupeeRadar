package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface RecurringDao {
    @Insert
    suspend fun insert(recurring: RecurringEntity): Long

    @Query("SELECT * FROM recurring WHERE id = :id")
    suspend fun getById(id: Long): RecurringEntity?

    @Query("DELETE FROM recurring WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Number of transactions still pointing at [id]. */
    @Query("SELECT COUNT(*) FROM transactions WHERE recurring_id = :id")
    suspend fun usageCount(id: Long): Int
}
