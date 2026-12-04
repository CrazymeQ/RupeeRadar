package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * The only way to compute spend / income totals. Everything reads [SpendView].
 * `kind` is 'SPEND' or 'INCOME'; amounts are signed paise.
 */
@Dao
interface SpendDao {

    /** All countable rows in a range, newest first — for screens that bucket in memory. */
    @Query("SELECT * FROM spend_view WHERE occurred_at BETWEEN :from AND :to ORDER BY occurred_at DESC")
    fun observeRows(from: Long, to: Long): Flow<List<SpendView>>

    /** One-shot version of [observeRows] (insights, widget, report card). */
    @Query("SELECT * FROM spend_view WHERE occurred_at BETWEEN :from AND :to ORDER BY occurred_at DESC")
    suspend fun rows(from: Long, to: Long): List<SpendView>

    @Query("""
        SELECT COALESCE(SUM(amount_paise), 0) FROM spend_view
        WHERE kind = :kind AND occurred_at BETWEEN :from AND :to
    """)
    suspend fun total(kind: String, from: Long, to: Long): Long

    @Query("""
        SELECT category_id, SUM(amount_paise) AS total
        FROM   spend_view
        WHERE  kind = 'SPEND' AND occurred_at BETWEEN :from AND :to
        GROUP  BY category_id
        ORDER  BY total DESC
    """)
    suspend fun spendByCategory(from: Long, to: Long): List<CategorySum>

    @Query("""
        SELECT strftime('%Y-%m-%d', occurred_at / 1000, 'unixepoch', 'localtime') AS day,
               SUM(amount_paise) AS total
        FROM   spend_view
        WHERE  kind = 'SPEND' AND occurred_at BETWEEN :from AND :to
        GROUP  BY day
        ORDER  BY day ASC
    """)
    suspend fun dailySpend(from: Long, to: Long): List<DailySpend>

    @Query("""
        SELECT category_id,
               strftime('%Y-%W', occurred_at / 1000, 'unixepoch', 'localtime') AS week,
               SUM(amount_paise) AS total
        FROM   spend_view
        WHERE  kind = 'SPEND' AND occurred_at BETWEEN :from AND :to
        GROUP  BY category_id, week
        ORDER  BY week ASC
    """)
    suspend fun categoryWeeklySpend(from: Long, to: Long): List<CategoryWeekSpend>
}
