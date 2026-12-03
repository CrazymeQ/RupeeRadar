package com.expensetracker.data.importer

import com.expensetracker.data.db.TransactionEntity
import java.util.Calendar

/**
 * Which imported rows are already in the app (spec Phase 5): same reference
 * number, or same day + amount + direction (+ same account when both are
 * known). Each existing transaction can absorb only one imported row, so two
 * genuine identical payments on one day both survive. Pure.
 */
object ImportDedup {

    fun newRows(rows: List<ImportRow>, existing: List<TransactionEntity>, accountId: Long?): List<ImportRow> {
        val pool = existing.filter { it.parentId == null }.toMutableList()
        return rows.filter { r ->
            val match = pool.firstOrNull { e -> r.refNo != null && e.refNo != null && refEq(r.refNo, e.refNo) }
                ?: pool.firstOrNull { e ->
                    e.amountPaise == r.amountPaise && e.direction == r.direction && sameDay(e.occurredAt, r.occurredAt) &&
                    (accountId == null || e.accountId == null || e.accountId == accountId)
                }
            if (match != null) { pool.remove(match); false } else true
        }
    }

    private fun refEq(a: String, b: String) = a.filter(Char::isLetterOrDigit).equals(b.filter(Char::isLetterOrDigit), true)

    private fun sameDay(a: Long, b: Long): Boolean {
        val x = Calendar.getInstance().apply { timeInMillis = a }; val y = Calendar.getInstance().apply { timeInMillis = b }
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
    }
}
