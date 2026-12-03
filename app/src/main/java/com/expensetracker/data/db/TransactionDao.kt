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
     * Rows a merchant rule for [merchantKey] → [categoryId] would change:
     * same key, NOT user-edited, not a split child, and not already in that
     * category (or still awaiting review). Never returns user-edited rows.
     */
    @Query("""
        SELECT * FROM transactions
        WHERE  merchant_key = :merchantKey
          AND  is_user_edited = 0
          AND  parent_id IS NULL
          AND  id NOT IN (:excludeIds)
          AND  (category_id IS NULL OR category_id != :categoryId OR needs_review = 1)
    """)
    suspend fun ruleMatches(merchantKey: String, categoryId: Long, excludeIds: List<Long>): List<TransactionEntity>

    @Update
    suspend fun updateAll(transactions: List<TransactionEntity>)

    @Query("SELECT * FROM transactions WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE merchant_key IS NULL")
    suspend fun getWithoutMerchantKey(): List<TransactionEntity>

    @Query("UPDATE transactions SET merchant_key = :merchantKey WHERE id = :id")
    suspend fun setMerchantKey(id: Long, merchantKey: String?)

    @Query("SELECT * FROM transactions WHERE parent_id = :parentId ORDER BY id")
    suspend fun getChildren(parentId: Long): List<TransactionEntity>

    @Query("DELETE FROM transactions WHERE parent_id = :parentId")
    suspend fun deleteChildren(parentId: Long)

    /** Candidates for "Link to transaction": top-level rows in [from, to], excluding [excludeId]. */
    @Query("""
        SELECT * FROM transactions
        WHERE  occurred_at BETWEEN :from AND :to AND id != :excludeId AND parent_id IS NULL
        ORDER  BY ABS(amount_paise - :amountPaise) ASC, ABS(occurred_at - :at) ASC
        LIMIT  :limit
    """)
    suspend fun linkCandidates(excludeId: Long, amountPaise: Long, at: Long, from: Long, to: Long, limit: Int): List<TransactionEntity>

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

    // ── Same-message dedup (independent of how the merchant was parsed) ──────

    /** Rows holding this exact message text within the window. */
    @Query("""
        SELECT COUNT(*) FROM transactions
        WHERE  raw_body = :body AND raw_source = :source
          AND  occurred_at BETWEEN :fromMs AND :toMs AND parent_id IS NULL
    """)
    suspend fun countSameMessage(body: String, source: String, fromMs: Long, toMs: Long): Int

    /** Pairs (older a, newer b) of SMS/notification rows with identical text, ≤2 min apart. */
    @Query("""
        SELECT a.id AS olderId, b.id AS newerId,
               a.is_user_edited AS olderEdited, b.is_user_edited AS newerEdited
        FROM   transactions a JOIN transactions b
               ON a.id < b.id AND a.raw_body = b.raw_body AND a.raw_source = b.raw_source
              AND abs(a.occurred_at - b.occurred_at) <= 120000
        WHERE  a.parent_id IS NULL AND b.parent_id IS NULL
          AND  a.raw_source IN ('SMS', 'NOTIFICATION')
    """)
    suspend fun sameMessagePairs(): List<SameMessagePair>

    @Query("UPDATE transactions SET linked_txn_id = :to WHERE linked_txn_id = :from")
    suspend fun repointLinks(from: Long, to: Long)
}

data class SameMessagePair(
    val olderId: Long,
    val newerId: Long,
    val olderEdited: Boolean,
    val newerEdited: Boolean
)
