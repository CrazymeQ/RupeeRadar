package com.expensetracker.data.usecase

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import kotlin.math.abs

/**
 * Pure decisions behind dedup and linking (spec Phase 3). No database: the
 * [Linker] loads nearby rows and applies what these functions return.
 * Every rule is unit-tested in `LinkRulesTest`.
 */
object LinkRules {

    const val MINUTE = 60_000L
    const val DAY = 24 * 60 * MINUTE

    const val DEDUP_WINDOW         = 2 * MINUTE
    const val SELF_TRANSFER_WINDOW = 10 * MINUTE
    const val CARD_PAYMENT_WINDOW  = 3 * DAY
    const val REFUND_WINDOW        = 60 * DAY
    const val REVERSAL_WINDOW      = 7 * DAY

    /** What the pipeline knows about a message before it becomes a row. */
    data class Incoming(
        val amountPaise: Long,
        val direction: Direction,
        val occurredAt: Long,
        val accountTail: String?,
        val source: String,
        val refNo: String?
    )

    /**
     * The stored row [incoming] duplicates, or null.
     *  1. Same reference number and amount → duplicate.
     *  2. Otherwise: same amount + direction + compatible account, within ±2 min,
     *     from a DIFFERENT source (SMS vs notification), and exactly one such row.
     * Two SMS are never merged with each other (rule 2 needs different sources).
     */
    fun duplicateOf(incoming: Incoming, nearby: List<TransactionEntity>): TransactionEntity? {
        if (incoming.refNo != null) {
            nearby.firstOrNull { it.refNo == incoming.refNo && it.amountPaise == incoming.amountPaise }
                ?.let { return it }
        }
        val matches = nearby.filter {
            it.parentId == null &&
            it.amountPaise == incoming.amountPaise &&
            it.direction == incoming.direction &&
            abs(it.occurredAt - incoming.occurredAt) <= DEDUP_WINDOW &&
            it.rawSource != incoming.source &&
            tailsCompatible(it.accountTail, incoming.accountTail) &&
            // Two different references mean two different payments.
            (it.refNo == null || incoming.refNo == null || it.refNo == incoming.refNo)
        }
        return matches.singleOrNull()
    }

    /**
     * The other half of a transfer between two of the user's own accounts:
     * opposite direction, same amount, ±10 min, a different OWNED account,
     * not yet linked, not edited by hand. Exactly one candidate, else null.
     */
    fun selfTransferPartner(tx: TransactionEntity, nearby: List<TransactionEntity>, owned: Set<Long>): TransactionEntity? {
        val acc = tx.accountId ?: return null
        if (acc !in owned || !linkable(tx)) return null
        return nearby.filter {
            it.id != tx.id && linkable(it) &&
            it.direction != tx.direction &&
            it.amountPaise == tx.amountPaise &&
            abs(it.occurredAt - tx.occurredAt) <= SELF_TRANSFER_WINDOW &&
            it.accountId != null && it.accountId != acc && it.accountId in owned &&
            it.type in PAIRABLE
        }.singleOrNull()
    }

    /**
     * Bank-side debit ↔ card-side "payment received" credit, both already
     * CC_BILL_PAYMENT: same amount, ±3 days, opposite direction. Exactly one.
     */
    fun cardPaymentPartner(tx: TransactionEntity, nearby: List<TransactionEntity>): TransactionEntity? {
        if (tx.type != TxnType.CC_BILL_PAYMENT || !linkable(tx)) return null
        return nearby.filter {
            it.id != tx.id && linkable(it) &&
            it.type == TxnType.CC_BILL_PAYMENT &&
            it.direction != tx.direction &&
            it.amountPaise == tx.amountPaise &&
            abs(it.occurredAt - tx.occurredAt) <= CARD_PAYMENT_WINDOW
        }.singleOrNull()
    }

    /**
     * Most likely purchase a refund credit belongs to: a posted EXPENSE with the
     * same merchant key, amount ≥ the refund, up to 60 days before it.
     * Exact amount wins, then the most recent. A refund without a usable merchant
     * links only to the ONE expense of exactly the same amount in that window.
     */
    fun refundOriginal(refund: TransactionEntity, earlier: List<TransactionEntity>): TransactionEntity? {
        val key = refund.merchantKey
        if (key != null) return refundByKey(refund, key, earlier)
        if (refund.type != TxnType.REFUND) return null
        return earlier.filter {
            it.id != refund.id && it.direction == Direction.DEBIT &&
            it.type == TxnType.EXPENSE && it.status == TxnStatus.POSTED &&
            it.amountPaise == refund.amountPaise &&
            it.occurredAt <= refund.occurredAt && refund.occurredAt - it.occurredAt <= REFUND_WINDOW
        }.singleOrNull()
    }

    private fun refundByKey(refund: TransactionEntity, key: String, earlier: List<TransactionEntity>): TransactionEntity? {
        return earlier.filter {
            it.id != refund.id &&
            it.direction == Direction.DEBIT &&
            it.type == TxnType.EXPENSE && it.status == TxnStatus.POSTED &&
            it.merchantKey == key &&
            it.amountPaise >= refund.amountPaise &&
            it.occurredAt <= refund.occurredAt &&
            refund.occurredAt - it.occurredAt <= REFUND_WINDOW
        }.sortedWith(compareByDescending<TransactionEntity> { it.amountPaise == refund.amountPaise }
            .thenByDescending { it.occurredAt })
            .firstOrNull()
    }

    /**
     * The debit a "reversed / credited back" credit undoes: same amount, a debit
     * up to 7 days before, same account when both are known. Most recent wins.
     */
    fun reversalOriginal(credit: TransactionEntity, earlier: List<TransactionEntity>): TransactionEntity? =
        earlier.filter {
            it.id != credit.id &&
            it.direction == Direction.DEBIT &&
            it.status == TxnStatus.POSTED &&
            it.amountPaise == credit.amountPaise &&
            it.occurredAt <= credit.occurredAt &&
            credit.occurredAt - it.occurredAt <= REVERSAL_WINDOW &&
            (it.accountId == null || credit.accountId == null || it.accountId == credit.accountId)
        }.maxByOrNull { it.occurredAt }

    /**
     * Is "& Acct XX123 credited" one of the user's own accounts? Banks mask to 3
     * or 4 digits, so compare the shorter suffix.
     */
    fun isOwnedTail(tail: String, ownedTails: Collection<String>): Boolean =
        ownedTails.any { o -> o.length >= 3 && (o.endsWith(tail) || tail.endsWith(o)) }

    private val PAIRABLE = setOf(TxnType.EXPENSE, TxnType.INCOME, TxnType.TRANSFER)

    private fun linkable(t: TransactionEntity) =
        !t.isUserEdited && t.linkedTxnId == null && t.parentId == null && t.status == TxnStatus.POSTED

    private fun tailsCompatible(a: String?, b: String?) =
        a.isNullOrBlank() || b.isNullOrBlank() || a.endsWith(b) || b.endsWith(a)
}
