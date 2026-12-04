package com.expensetracker.data.usecase

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.IgnoredMessageDao
import com.expensetracker.data.db.IgnoredMessageEntity
import com.expensetracker.parser.HashComputer
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.recurring.RecurringDraft

/**
 * Everything the edit sheet and the Transactions multi-select can do.
 * Every user change sets `isUserEdited`, so rules and re-sync never overwrite it.
 */
class TransactionEditor(
    private val txRepo: TransactionRepository,
    private val recurringRepository: RecurringRepository,
    private val ignoredMessageDao: IgnoredMessageDao,
    private val ledgerDao: com.expensetracker.data.db.LedgerDao? = null
) {

    /** A deleted batch, kept in memory for the Undo snackbar. */
    data class Deleted(val rows: List<TransactionEntity>)

    /**
     * Saves the edit sheet. Category changes go through [LearnCategoryUseCase]
     * (for the "always categorize" prompt); everything else lands here.
     */
    suspend fun save(original: TransactionEntity, edited: TransactionEntity): TransactionEntity {
        val categoryChanged = edited.categoryId != original.categoryId
        val saved = edited.copy(
            isUserEdited  = true,
            needsReview   = if (categoryChanged || edited.categoryId != null) false else edited.needsReview,
            categorizedBy = if (categoryChanged) CategorizedBy.USER_MANUAL else edited.categorizedBy,
            confidence    = if (categoryChanged) 1f else edited.confidence
        )
        txRepo.update(saved)
        // Keep split children consistent with fields they inherit.
        val children = txRepo.getChildren(saved.id)
        if (children.isNotEmpty()) {
            txRepo.updateAll(children.map {
                it.copy(occurredAt = saved.occurredAt, type = saved.type, accountId = saved.accountId,
                        excludeFromStats = saved.excludeFromStats, status = saved.status)
            })
        }
        return saved
    }

    // ── Split ────────────────────────────────────────────────────────────────

    suspend fun children(parentId: Long): List<TransactionEntity> = txRepo.getChildren(parentId)

    /** Replaces any existing split of [parent]. Returns an error message or null. */
    suspend fun split(parent: TransactionEntity, parts: List<SplitRules.Part>): String? {
        SplitRules.validate(parent.amountPaise, parts)?.let { return it }
        clearOwed(parent.id)
        txRepo.deleteChildren(parent.id)
        val ids = txRepo.insertAll(SplitRules.buildChildren(parent, parts))
        // "Owed to me by …" parts: lent money is a transfer, recorded in the ledger.
        parts.forEachIndexed { i, p ->
            val person = p.owedBy?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEachIndexed
            val childId = ids.getOrNull(i)?.takeIf { it > 0 } ?: return@forEachIndexed
            txRepo.getById(childId)?.let { txRepo.update(it.copy(type = TxnType.TRANSFER)) }
            ledgerDao?.insert(com.expensetracker.data.db.LedgerEntryEntity(person = person,
                direction = com.expensetracker.data.db.LedgerDirection.LENT, amountPaise = p.amountPaise,
                occurredAt = parent.occurredAt, note = parent.merchant?.let { "Split of $it" }, sourceTxnId = childId))
        }
        txRepo.update(parent.copy(isUserEdited = true, needsReview = false))
        return null
    }

    suspend fun removeSplit(parent: TransactionEntity) {
        clearOwed(parent.id)
        txRepo.deleteChildren(parent.id)
        txRepo.update(parent.copy(isUserEdited = true))
    }

    /** Unsettled lend entries made from this parent's current split parts go with them. */
    private suspend fun clearOwed(parentId: Long) {
        val ids = txRepo.getChildren(parentId).map { it.id }
        if (ids.isNotEmpty()) ledgerDao?.deleteOpenForSources(ids)
    }

    // ── Bulk / quick actions ─────────────────────────────────────────────────

    suspend fun setExcluded(ids: Collection<Long>, excluded: Boolean) =
        mutate(ids) { it.copy(excludeFromStats = excluded) }

    suspend fun setType(ids: Collection<Long>, type: TxnType) =
        mutate(ids) { it.copy(type = type) }

    private suspend fun mutate(ids: Collection<Long>, change: (TransactionEntity) -> TransactionEntity) {
        val rows = txRepo.getByIds(ids.toList())
        txRepo.updateAll(rows.map { change(it).copy(isUserEdited = true) })
    }

    // ── Recurring ────────────────────────────────────────────────────────────

    /** Creates a confirmed recurring item ([item], pre-filled from [tx] by default) and tags [tx] with it. */
    suspend fun markRecurring(tx: TransactionEntity, item: RecurringEntity = RecurringDraft.from(tx)): TransactionEntity {
        val id = recurringRepository.insert(item.copy(id = 0, status = RecurringStatus.CONFIRMED, createdAt = System.currentTimeMillis()))
        return tx.copy(recurringId = id, isUserEdited = true).also { txRepo.update(it) }
    }

    suspend fun unmarkRecurring(tx: TransactionEntity): TransactionEntity {
        val old = tx.recurringId
        val saved = tx.copy(recurringId = null, isUserEdited = true).also { txRepo.update(it) }
        if (old != null) recurringRepository.deleteIfUnused(old)
        return saved
    }

    // ── Linking ──────────────────────────────────────────────────────────────

    suspend fun linkCandidates(tx: TransactionEntity): List<TransactionEntity> = txRepo.linkCandidates(tx)

    suspend fun link(tx: TransactionEntity, other: TransactionEntity?): TransactionEntity =
        tx.copy(linkedTxnId = other?.id, isUserEdited = true).also { txRepo.update(it) }

    // ── Delete with undo ─────────────────────────────────────────────────────

    /**
     * Deletes [ids] and their split children; keep the result for [restore].
     * Captured messages are remembered so a history re-scan doesn't bring them back.
     */
    suspend fun delete(ids: Collection<Long>): Deleted {
        val rows = txRepo.getByIds(ids.toList())
        val children = rows.flatMap { txRepo.getChildren(it.id) }
        (children + rows).forEach { txRepo.deleteById(it.id) }
        val now = System.currentTimeMillis()
        ignoredMessageDao.insertAll(rows.filter { it.isCaptured }.map { IgnoredMessageEntity(it.messageHash, now) })
        return Deleted(rows + children)
    }

    /** Re-inserts deleted rows with their original ids (parents first). */
    suspend fun restore(deleted: Deleted) {
        val (parents, kids) = deleted.rows.partition { it.parentId == null }
        txRepo.insertAll(parents)
        txRepo.insertAll(kids)
        ignoredMessageDao.deleteAll(parents.filter { it.isCaptured }.map { it.messageHash })
    }

    // ── "These are duplicates" ───────────────────────────────────────────────

    /** Same amount within a day either side of [tx]. */
    suspend fun duplicateCandidates(tx: TransactionEntity): List<TransactionEntity> = txRepo.duplicateCandidates(tx)

    /**
     * Keeps [keep], deletes [duplicate] (remembering its message). Links that
     * pointed at the duplicate move to the kept row. Undo with [restore].
     */
    suspend fun mergeDuplicate(keep: TransactionEntity, duplicate: TransactionEntity): Deleted {
        txRepo.repointLinks(duplicate.id, keep.id)
        return delete(listOf(duplicate.id))
    }

    private val TransactionEntity.isCaptured get() = rawSource == "SMS" || rawSource == "NOTIFICATION"
    private val TransactionEntity.messageHash get() = HashComputer.messageHash(rawSource, rawSender, rawBody)
}
