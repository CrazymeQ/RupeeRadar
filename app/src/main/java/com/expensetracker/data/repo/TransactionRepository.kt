package com.expensetracker.data.repo

import com.expensetracker.data.db.CategorySum
import com.expensetracker.data.db.CategoryWeekSpend
import com.expensetracker.data.db.DailySpend
import com.expensetracker.data.db.TransactionDao
import com.expensetracker.data.db.TransactionEntity
import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for transaction data.
 *
 * All callers (ViewModels, SmsBackfill, RuleEngine) go through here — never
 * directly through the DAO.
 */
class TransactionRepository(private val dao: TransactionDao) {

    // ── Writes ───────────────────────────────────────────────────────────────

    /**
     * Insert one transaction.
     * @return new row ID, or -1 if the hash already exists (silent dedup).
     */
    suspend fun insert(transaction: TransactionEntity): Long =
        dao.insert(transaction)

    /**
     * Bulk insert (SMS backfill). Returns list of IDs; -1 for each duplicate.
     */
    suspend fun insertAll(transactions: List<TransactionEntity>): List<Long> =
        dao.insertAll(transactions)

    suspend fun update(transaction: TransactionEntity) =
        dao.update(transaction)

    /**
     * Update category after the user picks one on the review screen (§7).
     * Sets confidence = 1.0 and needsReview = false.
     */
    suspend fun confirmCategory(id: Long, categoryId: Long) =
        dao.updateCategory(id, categoryId, confidence = 1.0f, needsReview = false)

    /**
     * Apply a newly learned merchant rule to all still-uncategorised
     * transactions. Returns the number of rows updated.
     */
    suspend fun applyRuleToUncategorised(merchantPattern: String, categoryId: Long): Int =
        dao.applyRuleToUncategorised(merchantPattern, categoryId)

    /** Apply a user-taught rule to all matching transactions (overwrites auto categories). */
    suspend fun applyUserRule(merchantPattern: String, categoryId: Long): Int =
        dao.applyUserRule(merchantPattern, categoryId)

    /** Clears needsReview without changing categoryId ("Skip" on review screen). */
    suspend fun skipReview(id: Long) = dao.skipReview(id)

    suspend fun deleteById(id: Long) =
        dao.deleteById(id)

    // ── Dedup ─────────────────────────────────────────────────────────────────

    /** Returns null if no transaction with that hash exists yet. */
    suspend fun getByHash(hash: String): TransactionEntity? =
        dao.getByHash(hash)

    /**
     * Find the best-matching transaction (closest amount within ±₹0.5) on a
     * calendar day. Returns null if no match. Used by CsvImporter.
     */
    suspend fun findByAmountAndDay(amount: Double, dayStart: Long, dayEnd: Long): TransactionEntity? =
        dao.findByAmountAndDay(amount, dayStart, dayEnd)

    suspend fun getById(id: Long): TransactionEntity? =
        dao.getById(id)

    // ── Reactive observations ────────────────────────────────────────────────

    fun observeAll(): Flow<List<TransactionEntity>> = dao.observeAll()

    fun observeByDateRange(from: Long, to: Long): Flow<List<TransactionEntity>> =
        dao.observeByDateRange(from, to)

    fun observeByCategory(categoryId: Long): Flow<List<TransactionEntity>> =
        dao.observeByCategory(categoryId)

    fun observeNeedingReview(): Flow<List<TransactionEntity>> =
        dao.observeNeedingReview()

    fun observeReviewCount(): Flow<Int> = dao.observeReviewCount()

    /**
     * Returns true if a near-duplicate exists within ±[windowMs] of [occurredAt].
     * Used by [TransactionIngestionPipeline] to deduplicate notification + SMS pairs.
     */
    suspend fun hasFuzzyDuplicate(
        amount: Double,
        occurredAt: Long,
        isExpense: Boolean,
        accountTail: String?,
        source: String,
        sender: String?,
        windowMs: Long = 5 * 60 * 1000L   // ±5 minutes
    ): Boolean = dao.countFuzzyDuplicates(
        amount      = amount,
        isExpense   = isExpense,
        occurredAt  = occurredAt,
        fromMs      = occurredAt - windowMs,
        toMs        = occurredAt + windowMs,
        accountTail = accountTail,
        source      = source,
        sender      = sender
    ) > 0

    // ── Analytics aggregates ─────────────────────────────────────────────────

    suspend fun getTotalSpend(from: Long, to: Long): Double =
        dao.getTotalSpend(from, to)

    suspend fun getSpendByCategory(from: Long, to: Long): List<CategorySum> =
        dao.getSpendByCategory(from, to)

    suspend fun getDailySpend(from: Long, to: Long): List<DailySpend> =
        dao.getDailySpend(from, to)

    suspend fun getCategoryWeeklySpend(from: Long, to: Long): List<CategoryWeekSpend> =
        dao.getCategoryWeeklySpend(from, to)
}
