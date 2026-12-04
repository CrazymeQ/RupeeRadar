package com.expensetracker.data.organize

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.LedgerDao
import com.expensetracker.data.db.LedgerDirection
import com.expensetracker.data.db.LedgerEntryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.TransactionRepository

/** Lend / borrow ledger (spec Phase 6). */
class LedgerService(private val dao: LedgerDao, private val txRepo: TransactionRepository) {

    fun observeAll() = dao.observeAll()

    suspend fun add(person: String, direction: LedgerDirection, paise: Long, at: Long, note: String?) =
        dao.insert(LedgerEntryEntity(person = person.trim(), direction = direction, amountPaise = paise, occurredAt = at, note = note?.trim()?.ifEmpty { null }))

    suspend fun delete(e: LedgerEntryEntity) = dao.deleteById(e.id)

    /**
     * Repayment candidates: money in for LENT (or out for BORROWED), on or after
     * the entry, same amount first, then the rest of the next 90 days.
     */
    suspend fun repaymentCandidates(e: LedgerEntryEntity): List<TransactionEntity> {
        val dir = if (e.direction == LedgerDirection.LENT) Direction.CREDIT else Direction.DEBIT
        return txRepo.inWindow(e.occurredAt - 86_400_000, e.occurredAt + 90L * 86_400_000)
            .filter { it.parentId == null && it.direction == dir && it.id != e.sourceTxnId }
            .sortedWith(compareByDescending<TransactionEntity> { it.amountPaise == e.amountPaise }.thenBy { it.occurredAt })
            .take(30)
    }

    /**
     * Marks settled. A linked repayment becomes a transfer (it's money coming
     * back, not income / not spend) and user-edited, so re-sync leaves it.
     */
    suspend fun settle(e: LedgerEntryEntity, repayment: TransactionEntity?, now: Long = System.currentTimeMillis()) {
        repayment?.let { txRepo.update(it.copy(type = TxnType.TRANSFER, isUserEdited = true)) }
        dao.update(e.copy(settledAt = now, settleTxnId = repayment?.id))
    }

    suspend fun reopen(e: LedgerEntryEntity) = dao.update(e.copy(settledAt = null, settleTxnId = null))
}
