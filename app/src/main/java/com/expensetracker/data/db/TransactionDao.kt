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

    /**
     * The user picked a category for this row (review screen / detail sheet).
     * Marks it user-edited so rules and re-sync never overwrite it.
     */
    @Query("""
        UPDATE transactions
        SET    category_id    = :categoryId,
               confidence     = :confidence,
               needs_review   = :needsReview,
               categorized_by = 'USER_MANUAL',
               is_user_edited = 1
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
        SET    category_id    = :categoryId,
               confidence     = 1.0,
               needs_review   = 0,
               categorized_by = 'USER_RULE'
        WHERE  category_id IS NULL
          AND  is_user_edited = 0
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
        SET    category_id    = :categoryId,
               confidence     = 1.0,
               needs_review   = 0,
               categorized_by = 'USER_RULE'
        WHERE  merchant IS NOT NULL
          AND  is_user_edited = 0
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

    // Spend / income totals live in SpendDao (spend_view) — never sum this table.

    /** Row count — used for the "seed if empty" first-launch check. */
    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    /**
     * Find the closest transaction to [amountPaise] (within ±50 paise) on a given calendar day.
     * Used by [CsvImporter] to match imported rows to existing SMS transactions.
     */
    @Query("""
        SELECT * FROM transactions
        WHERE  ABS(amount_paise - :amountPaise) <= 50
          AND  occurred_at BETWEEN :dayStart AND :dayEnd
        ORDER  BY ABS(amount_paise - :amountPaise) ASC
        LIMIT  1
    """)
    suspend fun findByAmountAndDay(amountPaise: Long, dayStart: Long, dayEnd: Long): TransactionEntity?

    /**
     * Fuzzy near-duplicate check: same amount, same direction,
     * compatible account tail, within the given time window — AND reported by a
     * different source/sender (e.g. bank SMS + UPI app notification for one
     * payment), or at the exact same instant (the same message read twice).
     *
     * Two alerts from the SAME sender minutes apart are two real payments
     * (e.g. two ₹20 chai payments) and are NOT treated as duplicates.
     */
    @Query("""
        SELECT COUNT(*) FROM transactions
        WHERE  amount_paise = :amountPaise
          AND  direction = :direction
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
        amountPaise: Long,
        direction: Direction,
        occurredAt: Long,
        fromMs: Long,
        toMs: Long,
        accountTail: String?,
        source: String,
        sender: String?
    ): Int
}
