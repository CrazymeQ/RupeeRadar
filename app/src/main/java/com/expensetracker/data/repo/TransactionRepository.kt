package com.expensetracker.data.repo

import com.expensetracker.data.db.Direction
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

    suspend fun ruleMatches(merchantKey: String, categoryId: Long, excludeIds: List<Long>) =
        dao.ruleMatches(merchantKey, categoryId, excludeIds.ifEmpty { listOf(-1L) })

    suspend fun updateAll(transactions: List<TransactionEntity>) = dao.updateAll(transactions)

    suspend fun getByIds(ids: List<Long>): List<TransactionEntity> = dao.getByIds(ids)

    suspend fun getWithoutMerchantKey(): List<TransactionEntity> = dao.getWithoutMerchantKey()

    suspend fun setMerchantKey(id: Long, merchantKey: String?) = dao.setMerchantKey(id, merchantKey)

    suspend fun getChildren(parentId: Long): List<TransactionEntity> = dao.getChildren(parentId)

    suspend fun deleteChildren(parentId: Long) = dao.deleteChildren(parentId)

    suspend fun linkCandidates(tx: TransactionEntity, windowMs: Long = 45L * 86_400_000L, limit: Int = 30) =
        dao.linkCandidates(tx.id, tx.amountPaise, tx.occurredAt, tx.occurredAt - windowMs, tx.occurredAt + windowMs, limit)

    /** Clears needsReview without changing categoryId ("Skip" on review screen). */
    suspend fun skipReview(id: Long) = dao.skipReview(id)

    suspend fun deleteById(id: Long) =
        dao.deleteById(id)

    // ── Dedup ─────────────────────────────────────────────────────────────────

    /** Returns null if no transaction with that hash exists yet. */
    suspend fun getByHash(hash: String): TransactionEntity? =
        dao.getByHash(hash)

    /**
     * Find the best-matching transaction (closest amount within ±50 paise) on a
     * calendar day. Returns null if no match. Used by CsvImporter.
     */
    suspend fun findByAmountAndDay(amountPaise: Long, dayStart: Long, dayEnd: Long): TransactionEntity? =
        dao.findByAmountAndDay(amountPaise, dayStart, dayEnd)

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

    /** True if this exact message text is already stored within ±[windowMs]. */
    suspend fun hasSameMessage(body: String, source: String, occurredAt: Long, windowMs: Long = 2 * 60 * 1000L): Boolean =
        dao.countSameMessage(body, source, occurredAt - windowMs, occurredAt + windowMs) > 0

    suspend fun sameMessagePairs() = dao.sameMessagePairs()

    // ── Phase 3 ──────────────────────────────────────────────────────────────
    suspend fun inWindow(fromMs: Long, toMs: Long) = dao.inWindow(fromMs, toMs)
    suspend fun findByRefNo(refNo: String) = dao.findByRefNo(refNo)
    suspend fun getAllTopLevel() = dao.getAllTopLevel()
    suspend fun getCapturedWithoutAccount() = dao.getCapturedWithoutAccount()
    suspend fun setAccount(id: Long, tail: String, accountId: Long) = dao.setAccount(id, tail, accountId)
    suspend fun getCapturedWithoutRefNo() = dao.getCapturedWithoutRefNo()
    suspend fun setRefNo(id: Long, refNo: String) = dao.setRefNo(id, refNo)
    fun observeAccountLedger(accountId: Long, fromMs: Long, toMs: Long) = dao.observeAccountLedger(accountId, fromMs, toMs)
    suspend fun duplicateCandidates(tx: TransactionEntity): List<TransactionEntity> =
        dao.duplicateCandidates(tx.id, tx.amountPaise, tx.occurredAt, tx.occurredAt - 86_400_000L, tx.occurredAt + 86_400_000L)
    suspend fun repointLinks(from: Long, to: Long) = dao.repointLinks(from, to)
}
