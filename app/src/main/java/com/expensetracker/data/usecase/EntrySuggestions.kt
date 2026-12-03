package com.expensetracker.data.usecase

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity

/** Cash-entry helpers (spec Phase 5): recent category chips and "same as last time" for a merchant. Pure. */
object EntrySuggestions {

    data class Last(val categoryId: Long?, val amountPaise: Long)

    /** Up to [n] categories most recently used for money out, newest first; manual entries count first. */
    fun recentCategories(rows: List<TransactionEntity>, n: Int = 6): List<Long> {
        val sorted = rows.filter { it.direction == Direction.DEBIT && it.categoryId != null && it.parentId == null }
            .sortedWith(compareByDescending<TransactionEntity> { it.rawSource == "MANUAL" }.thenByDescending { it.occurredAt })
        return sorted.mapNotNull { it.categoryId }.distinct().take(n)
    }

    /** The last transaction with this merchant (by key, else by name, case-insensitive). */
    fun lastFor(merchant: String, merchantKey: String?, rows: List<TransactionEntity>): Last? {
        val name = merchant.trim().lowercase()
        if (name.isEmpty()) return null
        return rows.filter { it.parentId == null && ((merchantKey != null && it.merchantKey == merchantKey) || it.merchant?.trim()?.lowercase() == name) }
            .maxByOrNull { it.occurredAt }?.let { Last(it.categoryId, it.amountPaise) }
    }

    /** Merchants typed by hand before, matching the prefix, most recent first. */
    fun merchantNames(prefix: String, rows: List<TransactionEntity>, n: Int = 5): List<String> {
        val p = prefix.trim().lowercase()
        if (p.length < 2) return emptyList()
        return rows.filter { it.rawSource == "MANUAL" }.sortedByDescending { it.occurredAt }.mapNotNull { it.merchant }
            .filter { it.lowercase().startsWith(p) && !it.equals(prefix.trim(), true) }.distinct().take(n)
    }
}
