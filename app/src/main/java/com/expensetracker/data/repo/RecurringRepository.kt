package com.expensetracker.data.repo

import com.expensetracker.data.db.RecurringDao
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringStatus
import kotlinx.coroutines.flow.Flow

/** Recurring payments: detected suggestions, confirmed items, dismissed ones (kept so they are never re-suggested). */
class RecurringRepository(private val dao: RecurringDao) {
    suspend fun insert(recurring: RecurringEntity): Long = dao.insert(recurring)
    suspend fun insertAll(rows: List<RecurringEntity>) = dao.insertAll(rows)
    suspend fun update(recurring: RecurringEntity) = dao.update(recurring)
    suspend fun getById(id: Long): RecurringEntity? = dao.getById(id)
    suspend fun getAll(): List<RecurringEntity> = dao.getAll()
    fun observeActive(): Flow<List<RecurringEntity>> = dao.observeActive()
    suspend fun confirm(id: Long) = dao.setStatus(id, RecurringStatus.CONFIRMED)
    /** Dismiss a suggestion or stop tracking an item; it is never suggested again. */
    suspend fun dismiss(id: Long) = dao.setStatus(id, RecurringStatus.DISMISSED)
    suspend fun setLastReminded(id: Long, dueDate: Long) = dao.setLastReminded(id, dueDate)
    /** Deletes [id] if no transaction references it any more. */
    suspend fun deleteIfUnused(id: Long) { if (dao.usageCount(id) == 0) dao.deleteById(id) }
}
