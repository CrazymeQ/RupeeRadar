package com.expensetracker.data.usecase

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.TransactionEntity

/** Pure split logic: children must be positive and sum exactly to the parent. */
object SplitRules {

    /** [owedBy]: someone owes me this part (Phase 6) → a lend entry; the part becomes a transfer, not my spend. */
    data class Part(val amountPaise: Long, val categoryId: Long?, val note: String? = null, val owedBy: String? = null)

    /** Null when valid, else a user-facing reason. */
    fun validate(parentPaise: Long, parts: List<Part>): String? = when {
        parts.size < 2                      -> "Split into at least two parts"
        parts.any { it.amountPaise <= 0L }  -> "Every part needs an amount"
        parts.sumOf { it.amountPaise } != parentPaise ->
            "Parts must add up to the total (${remainder(parentPaise, parts)} paise left)"
        else -> null
    }

    fun remainder(parentPaise: Long, parts: List<Part>): Long = parentPaise - parts.sumOf { it.amountPaise }

    /** Child rows for [parent] (which must already have an id). */
    fun buildChildren(parent: TransactionEntity, parts: List<Part>): List<TransactionEntity> {
        require(parent.id > 0) { "parent must be saved" }
        require(validate(parent.amountPaise, parts) == null) { "invalid split" }
        return parts.mapIndexed { i, p ->
            parent.copy(
                id            = 0,
                amountPaise   = p.amountPaise,
                categoryId    = p.categoryId,
                parentId      = parent.id,
                hash          = "split:${parent.id}:$i:${parent.hash}",
                note          = p.note?.ifBlank { null },
                categorizedBy = CategorizedBy.USER_MANUAL,
                confidence    = 1f,
                needsReview   = false,
                isUserEdited  = true,
                linkedTxnId   = null,
                recurringId   = null
            )
        }
    }
}
