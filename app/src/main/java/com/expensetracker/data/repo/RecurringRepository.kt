package com.expensetracker.data.repo

import com.expensetracker.data.db.RecurringDao
import com.expensetracker.data.db.RecurringEntity

/** Recurring payments. Phase 2 only creates them from "Mark as recurring"; detection + reminders are Phase 4. */
class RecurringRepository(private val dao: RecurringDao) {
    suspend fun insert(recurring: RecurringEntity): Long = dao.insert(recurring)
    suspend fun getById(id: Long): RecurringEntity? = dao.getById(id)
    /** Deletes [id] if no transaction references it any more. */
    suspend fun deleteIfUnused(id: Long) { if (dao.usageCount(id) == 0) dao.deleteById(id) }
}
