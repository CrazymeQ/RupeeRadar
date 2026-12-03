package com.expensetracker.data.usecase

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.db.SameMessagePair
import com.expensetracker.data.repo.TransactionRepository

/**
 * One-time repair: removes rows that store the same SMS/notification twice.
 *
 * Cause: the dedup hash includes the parsed merchant, so when the merchant
 * parser improved (e.g. "Rs 68" → "FARHAN …") a history re-scan no longer
 * matched rows stored by the old version. The pipeline now also checks the
 * message text ([TransactionRepository.hasSameMessage]); this clears up the
 * copies already made. Never touches MANUAL / IMPORT rows or split parents.
 */
class DuplicateCleanup(
    private val context: Context,
    private val transactionRepository: TransactionRepository
) {
    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun runOnce() {
        if (prefs.getInt(KEY_DONE, 0) >= VERSION) return
        val pairs = transactionRepository.sameMessagePairs()
        val plan = plan(pairs)
        var removed = 0
        for ((drop, keep) in plan) {
            if (transactionRepository.getChildren(drop).isNotEmpty()) continue   // split parent: leave it
            transactionRepository.repointLinks(drop, keep)
            transactionRepository.deleteById(drop)
            removed++
        }
        AppLog.d(TAG, "Removed $removed duplicate rows (${pairs.size} pairs)")
        prefs.edit().putInt(KEY_DONE, VERSION).apply()
    }

    companion object {
        private const val TAG = "DuplicateCleanup"
        private const val PREFS = "duplicate_cleanup"
        private const val KEY_DONE = "done_version"
        private const val VERSION = 1

        /**
         * Pure decision: map of rowToDelete → rowToKeep.
         * Keeps the older row (it carries the user's categories) unless only the
         * newer one was edited by hand. If both were edited, both stay.
         */
        fun plan(pairs: List<SameMessagePair>): Map<Long, Long> {
            val out = LinkedHashMap<Long, Long>()
            for (p in pairs) {
                val (drop, keep) = when {
                    p.olderEdited && p.newerEdited -> continue
                    p.newerEdited                  -> p.olderId to p.newerId
                    else                           -> p.newerId to p.olderId
                }
                if (keep in out) continue          // keeper itself is being dropped by another pair
                out.putIfAbsent(drop, keep)
            }
            return out
        }
    }
}
