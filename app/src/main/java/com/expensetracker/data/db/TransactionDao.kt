package com.expensetracker.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    // ── Writes ───────────────────────────────────────────────────────────────

    /**
     * Insert a single transaction.
     * Returns the new row ID, or **-1** if [hash] already exists (IGNORE).
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(transaction: TransactionEntity): Long

    /**
     * Bulk insert for SMS backfill.
     * Returns a list of row IDs; duplicates (by hash) get -1 in the list.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(transactions: List<TransactionEntity>): List<Long>

    @Update
    suspend fun update(transaction: TransactionEntity)

    /** Called from the review screen when a user picks a category (§7). */
    @Query("""
        UPDATE transactions
        SET    category_id  = :categoryId,
               confidence   = :confidence,
               needs_review = :needsReview
        WHERE  id = :id
    """)
    suspend fun updateCategory(
        id: Long,
        categoryId: Long,
        confidence: Float,
        needsReview: Boolean
    )

    /**
     * "Skip" action on the review screen: clears [needsReview] without
     * changing [categoryId]. The transaction stays uncategorised but won't
     * re-appear in the review list.
     */
    @Query("UPDATE transactions SET needs_review = 0 WHERE id = :id")
    suspend fun skipReview(id: Long)

    /**
     * Background pass: apply a newly learned MERCHANT_CONTAINS rule to all
     * uncategorised transactions whose merchant matches [merchantPattern].
     * Only touches rows where category_id IS NULL (never overwrites existing
     * user or rule-assigned categories).
     */
    @Query("""
        UPDATE transactions
        SET    category_id  = :categoryId,
               confidence   = 1.0,
               needs_review = 0
        WHERE  category_id IS NULL
          AND  merchant     IS NOT NULL
          AND  lower(merchant) LIKE '%' || lower(:merchantPattern) || '%'
    """)
    suspend fun applyRuleToUncategorised(merchantPattern: String, categoryId: Long): Int

    /**
     * User-taught rule ("Always categorise X as Y"): re-categorise EVERY
     * transaction whose merchant matches, including ones the automatic
     * categoriser already put in a (wrong) category.
     */
    @Query("""
        UPDATE transactions
        SET    category_id  = :categoryId,
               confidence   = 1.0,
               needs_review = 0
        WHERE  merchant IS NOT NULL
          AND  lower(merchant) LIKE '%' || lower(:merchantPattern) || '%'
          AND  (category_id IS NULL OR category_id != :categoryId OR needs_review = 1)
    """)
    suspend fun applyUserRule(merchantPattern: String, categoryId: Long): Int

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Delete
    suspend fun delete(transaction: TransactionEntity)

    // ── Point lookups ────────────────────────────────────────────────────────

    @Query("SELECT * FROM transactions WHERE hash = :hash LIMIT 1")
    suspend fun getByHash(hash: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TransactionEntity?

    // ── Reactive streams (Flow) ───────────────────────────────────────────────

    @Query("SELECT * FROM transactions ORDER BY occurred_at DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE  occurred_at >= :from
          AND  occurred_at <= :to
        ORDER BY occurred_at DESC
    """)
    fun observeByDateRange(from: Long, to: Long): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE  category_id = :categoryId
        ORDER BY occurred_at DESC
    """)
    fun observeByCategory(categoryId: Long): Flow<List<TransactionEntity>>

    @Query("""
        SELECT * FROM transactions
        WHERE  needs_review = 1
        ORDER BY occurred_at DESC
    """)
    fun observeNeedingReview(): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE needs_review = 1")
    fun observeReviewCount(): Flow<Int>

    // ── Aggregates (suspend, not Flow — used for one-shot analytics) ─────────

    /** Total debit spend for a date window (used by hero card and budgets). */
    @Query("""
        SELECT COALESCE(SUM(amount), 0.0)
        FROM   transactions
        WHERE  occurred_at >= :from
          AND  occurred_at <= :to
          AND  is_expense   = 1
    """)
    suspend fun getTotalSpend(from: Long, to: Long): Double

    /** Per-category spend totals for a date window (budget bars, pie chart). */
    @Query("""
        SELECT category_id,
               SUM(amount) AS total
        FROM   transactions
        WHERE  occurred_at >= :from
          AND  occurred_at <= :to
          AND  is_expense   = 1
        GROUP  BY category_id
    """)
    suspend fun getSpendByCategory(from: Long, to: Long): List<CategorySum>

    /** Daily spend buckets for the trend line chart. */
    @Query("""
        SELECT strftime('%Y-%m-%d', occurred_at / 1000, 'unixepoch', 'localtime') AS day,
               SUM(amount) AS total
        FROM   transactions
        WHERE  occurred_at >= :from
          AND  occurred_at <= :to
          AND  is_expense   = 1
        GROUP  BY day
        ORDER  BY day ASC
    """)
    suspend fun getDailySpend(from: Long, to: Long): List<DailySpend>

    /** Weekly spend per category — powers surge detection (§8.4). */
    @Query("""
        SELECT category_id,
               strftime('%Y-%W', occurred_at / 1000, 'unixepoch', 'localtime') AS week,
               SUM(amount) AS total
        FROM   transactions
        WHERE  occurred_at >= :from
          AND  occurred_at <= :to
          AND  is_expense   = 1
        GROUP  BY category_id, week
        ORDER  BY week ASC
    """)
    suspend fun getCategoryWeeklySpend(from: Long, to: Long): List<CategoryWeekSpend>

    /** Row count — used for the "seed if empty" first-launch check. */
    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    /**
     * Find the closest transaction to [amount] (within ±₹0.5) on a given calendar day.
     * Used by [CsvImporter] to match imported rows to existing SMS transactions.
     */
    @Query("""
        SELECT * FROM transactions
        WHERE  ABS(amount - :amount) < 0.5
          AND  occurred_at BETWEEN :dayStart AND :dayEnd
        ORDER  BY ABS(amount - :amount) ASC
        LIMIT  1
    """)
    suspend fun findByAmountAndDay(amount: Double, dayStart: Long, dayEnd: Long): TransactionEntity?

    /**
     * Fuzzy near-duplicate check: same amount ± 0.01, same expense direction,
     * compatible account tail, within the given time window — AND reported by a
     * different source/sender (e.g. bank SMS + UPI app notification for one
     * payment), or at the exact same instant (the same message read twice).
     *
     * Two alerts from the SAME sender minutes apart are two real payments
     * (e.g. two ₹20 chai payments) and are NOT treated as duplicates.
     */
    @Query("""
        SELECT COUNT(*) FROM transactions
        WHERE  ABS(amount - :amount) < 0.01
          AND  is_expense = :isExpense
          AND  occurred_at BETWEEN :fromMs AND :toMs
          AND  (
               :accountTail IS NULL
               OR account_tail IS NULL
               OR account_tail = :accountTail
          )
          AND  (
               occurred_at = :occurredAt
               OR raw_source != :source
               OR IFNULL(raw_sender, '') != IFNULL(:sender, '')
          )
    """)
    suspend fun countFuzzyDuplicates(
        amount: Double,
        isExpense: Boolean,
        occurredAt: Long,
        fromMs: Long,
        toMs: Long,
        accountTail: String?,
        source: String,
        sender: String?
    ): Int
}
