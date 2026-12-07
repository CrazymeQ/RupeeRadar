package com.expensetracker.data.filter

import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType

/**
 * Transactions search + filters (spec Phase 5). Text is matched by [TxSearch].
 * Empty sets / nulls mean "any".
 * A category includes its sub-categories. Pure Kotlin.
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
    val toMs: Long? = null,
    val sort: SortOrder = SortOrder.NEWEST
) {
    val isEmpty: Boolean get() = this == TxFilter()
    val hasDateRange: Boolean get() = fromMs != null || toMs != null

    /** Number of active conditions other than the text, for the "Filters (3)" button. */
    val activeCount: Int get() = listOf(minPaise != null || maxPaise != null, accountIds.isNotEmpty(), methods.isNotEmpty(),
        types.isNotEmpty(), categoryId != null, hasDateRange, sort != SortOrder.NEWEST).count { it }

    fun matches(
        t: TransactionEntity, categoryName: String? = null, parentOf: Map<Long, Long?> = emptyMap(),
        /** Other names the row can be searched by (payment method, account, bank, type). */
        words: List<String> = emptyList(),
        digits: List<String> = emptyList(),
    ): Boolean {
        if (!TxSearch.matches(text, t, words + listOfNotNull(categoryName), digits)) return false
        if (minPaise != null && t.amountPaise < minPaise) return false
        if (maxPaise != null && t.amountPaise > maxPaise) return false
        if (accountIds.isNotEmpty() && t.accountId !in accountIds) return false
        if (methods.isNotEmpty() && t.method !in methods) return false
        if (types.isNotEmpty() && t.type !in types) return false
        if (categoryId == UNCATEGORISED && t.categoryId != null) return false
        if (categoryId != null && categoryId != UNCATEGORISED && t.categoryId != categoryId && parentOf[t.categoryId] != categoryId) return false
        if (fromMs != null && t.occurredAt < fromMs) return false
        if (toMs != null && t.occurredAt > toMs) return false
        return true
    }

    companion object {
        /** [categoryId] value for "no category". */
        const val UNCATEGORISED = -1L
        private const val SEP = '\u001F'
        private const val LIST = ','

        /** Compact text form for saved filters (no JSON library needed). */
        fun encode(f: TxFilter): String = listOf(
            f.text.replace(SEP, ' '), f.minPaise ?: "", f.maxPaise ?: "", f.accountIds.joinToString(LIST.toString()),
            f.methods.joinToString(LIST.toString()) { it.name }, f.types.joinToString(LIST.toString()) { it.name },
            f.categoryId ?: "", f.fromMs ?: "", f.toMs ?: "", f.sort.name
        ).joinToString(SEP.toString())

        fun decode(s: String): TxFilter? = runCatching {
            val p = s.split(SEP)
            fun <T> list(i: Int, f: (String) -> T?) = p[i].split(LIST).filter { it.isNotBlank() }.mapNotNull(f).toSet()
            TxFilter(
                text = p[0], minPaise = p[1].toLongOrNull(), maxPaise = p[2].toLongOrNull(),
                accountIds = list(3) { it.toLongOrNull() },
                methods = list(4) { n -> PaymentMethod.entries.firstOrNull { it.name == n } },
                types = list(5) { n -> TxnType.entries.firstOrNull { it.name == n } },
                categoryId = p[6].toLongOrNull(), fromMs = p[7].toLongOrNull(), toMs = p[8].toLongOrNull(),
                // Filters saved before sorting existed have no tenth field.
                sort = SortOrder.entries.firstOrNull { it.name == p.getOrNull(9) } ?: SortOrder.NEWEST
            )
        }.getOrNull()
    }
}

/** The three kinds of money movement people filter by. */
enum class TypeGroup(val label: String, val types: Set<TxnType>) {
    SPENT("Spent", setOf(TxnType.EXPENSE)),
    RECEIVED("Received", setOf(TxnType.INCOME, TxnType.REFUND)),
    MOVED("Transfers, bills, investments", setOf(TxnType.TRANSFER, TxnType.CC_BILL_PAYMENT, TxnType.INVESTMENT));

    companion object { fun of(types: Set<TxnType>) = entries.firstOrNull { it.types == types } }
}

enum class SortOrder(val label: String) {
    NEWEST("Newest first"),
    HIGHEST("Amount: high to low"),
    LOWEST("Amount: low to high"),
}
