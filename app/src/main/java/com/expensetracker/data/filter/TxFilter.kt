package com.expensetracker.data.filter

import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType

/**
 * Transactions search + filters (spec Phase 5). Text matches merchant, note
 * and tags. Empty sets / nulls mean "any". Pure Kotlin.
 */
data class TxFilter(
    val text: String = "",
    val minPaise: Long? = null,
    val maxPaise: Long? = null,
    val accountIds: Set<Long> = emptySet(),
    val methods: Set<PaymentMethod> = emptySet(),
    val types: Set<TxnType> = emptySet(),
    val categoryId: Long? = null,
    val fromMs: Long? = null,
    val toMs: Long? = null
) {
    val isEmpty: Boolean get() = this == TxFilter()
    val hasDateRange: Boolean get() = fromMs != null || toMs != null

    /** Number of active conditions other than the text, for the "Filters (3)" button. */
    val activeCount: Int get() = listOf(minPaise != null || maxPaise != null, accountIds.isNotEmpty(), methods.isNotEmpty(),
        types.isNotEmpty(), categoryId != null, hasDateRange).count { it }

    fun matches(t: TransactionEntity): Boolean {
        val q = text.trim().lowercase()
        if (q.isNotEmpty() && listOfNotNull(t.merchant, t.note, t.tags).none { it.lowercase().contains(q) }) return false
        if (minPaise != null && t.amountPaise < minPaise) return false
        if (maxPaise != null && t.amountPaise > maxPaise) return false
        if (accountIds.isNotEmpty() && t.accountId !in accountIds) return false
        if (methods.isNotEmpty() && t.method !in methods) return false
        if (types.isNotEmpty() && t.type !in types) return false
        if (categoryId != null && t.categoryId != categoryId) return false
        if (fromMs != null && t.occurredAt < fromMs) return false
        if (toMs != null && t.occurredAt > toMs) return false
        return true
    }

    companion object {
        private const val SEP = '\u001F'
        private const val LIST = ','

        /** Compact text form for saved filters (no JSON library needed). */
        fun encode(f: TxFilter): String = listOf(
            f.text.replace(SEP, ' '), f.minPaise ?: "", f.maxPaise ?: "", f.accountIds.joinToString(LIST.toString()),
            f.methods.joinToString(LIST.toString()) { it.name }, f.types.joinToString(LIST.toString()) { it.name },
            f.categoryId ?: "", f.fromMs ?: "", f.toMs ?: ""
        ).joinToString(SEP.toString())

        fun decode(s: String): TxFilter? = runCatching {
            val p = s.split(SEP)
            fun <T> list(i: Int, f: (String) -> T?) = p[i].split(LIST).filter { it.isNotBlank() }.mapNotNull(f).toSet()
            TxFilter(
                text = p[0], minPaise = p[1].toLongOrNull(), maxPaise = p[2].toLongOrNull(),
                accountIds = list(3) { it.toLongOrNull() },
                methods = list(4) { n -> PaymentMethod.entries.firstOrNull { it.name == n } },
                types = list(5) { n -> TxnType.entries.firstOrNull { it.name == n } },
                categoryId = p[6].toLongOrNull(), fromMs = p[7].toLongOrNull(), toMs = p[8].toLongOrNull()
            )
        }.getOrNull()
    }
}
