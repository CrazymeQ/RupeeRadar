package com.expensetracker.data.usecase

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.parser.TxnKindDetector

/**
 * Applies Phase 3 detection + linking to rows held in memory. Pure Kotlin:
 * [Linker] loads rows from the database, calls [process], and writes back
 * [changed]. Rows the user edited are never modified.
 *
 * @param owned       ids of the user's accounts (with real digits).
 * @param ownedTails  their last-4 values, for "& Acct XX123 credited".
 * @param isP2p       whether a row's payee is a person (from MerchantNormalizer).
 */
class LinkPass(
    rows: Collection<TransactionEntity>,
    private val owned: Set<Long>,
    private val ownedTails: Collection<String>,
    private val isP2p: (TransactionEntity) -> Boolean
) {
    private val byId = LinkedHashMap<Long, TransactionEntity>().apply { rows.forEach { put(it.id, it) } }
    private val dirty = LinkedHashSet<Long>()

    val changed: List<TransactionEntity> get() = dirty.mapNotNull { byId[it] }

    fun row(id: Long): TransactionEntity? = byId[id]

    /** Processes every row, oldest first (so originals exist before refunds). */
    fun processAll() {
        byId.values.sortedBy { it.occurredAt }.map { it.id }.forEach(::process)
    }

    fun process(id: Long) {
        var tx = byId[id] ?: return
        if (tx.isUserEdited || tx.parentId != null) return
        if (tx.rawSource != "SMS" && tx.rawSource != "NOTIFICATION") return

        // Merchant refund *notices* are not money movement: never counted.
        if (TxnKindDetector.isRefundNotice(tx.rawBody)) {
            if (tx.type != TxnType.REFUND || tx.needsReview) put(tx.copy(type = TxnType.REFUND, needsReview = false, linkedTxnId = null))
            return
        }

        val d = TxnKindDetector.detect(tx.rawBody, tx.direction == Direction.DEBIT)

        // ── 1. Type from the message text ────────────────────────────────────
        var type = d.type ?: tx.type
        var review = tx.needsReview
        if (d.counterpartTail != null && tx.type != TxnType.TRANSFER) {
            if (LinkRules.isOwnedTail(d.counterpartTail, ownedTails)) { type = TxnType.TRANSFER; review = false }
            else review = true                     // Review asks "Is this your own account?"
        }
        if (type in NOT_SPEND && type != TxnType.TRANSFER) review = false
        if (d.type == TxnType.TRANSFER) review = false
        val status = if (d.failure == TxnKindDetector.Failure.FAILED && tx.direction == Direction.DEBIT) TxnStatus.FAILED else tx.status
        if (type != tx.type || review != tx.needsReview || status != tx.status) {
            tx = tx.copy(type = type, needsReview = review, status = status); put(tx)
        }
        if (tx.linkedTxnId != null || tx.status != TxnStatus.POSTED) return

        // ── 2. Links ─────────────────────────────────────────────────────────
        when {
            tx.type == TxnType.CC_BILL_PAYMENT ->
                LinkRules.cardPaymentPartner(tx, window(tx, LinkRules.CARD_PAYMENT_WINDOW))?.let { link(tx, it) }

            tx.direction == Direction.CREDIT && d.failure == TxnKindDetector.Failure.REVERSED ->
                LinkRules.reversalOriginal(tx, window(tx, LinkRules.REVERSAL_WINDOW))?.let { orig ->
                    if (!orig.isUserEdited) put(orig.copy(status = TxnStatus.REVERSED, needsReview = false))
                    put(tx.copy(type = TxnType.REFUND, linkedTxnId = orig.id, needsReview = false))
                }

            tx.type == TxnType.REFUND ->
                LinkRules.refundOriginal(tx, window(tx, LinkRules.REFUND_WINDOW))?.let {
                    put(tx.copy(linkedTxnId = it.id, needsReview = false, categoryId = tx.categoryId ?: it.categoryId))
                }

            else -> {
                val partner = LinkRules.selfTransferPartner(tx, window(tx, LinkRules.SELF_TRANSFER_WINDOW), owned)
                if (partner != null) {
                    put(tx.copy(type = TxnType.TRANSFER, linkedTxnId = partner.id, needsReview = false))
                    put(partner.copy(type = TxnType.TRANSFER, linkedTxnId = tx.id, needsReview = false))
                } else if (tx.direction == Direction.CREDIT && tx.type == TxnType.INCOME && tx.merchantKey != null && !isP2p(tx)) {
                    // A credit from a shop you bought from = refund of that purchase.
                    LinkRules.refundOriginal(tx, window(tx, LinkRules.REFUND_WINDOW))?.let {
                        put(tx.copy(type = TxnType.REFUND, linkedTxnId = it.id, needsReview = false,
                                    categoryId = it.categoryId))
                    }
                }
            }
        }
    }

    private fun link(a: TransactionEntity, b: TransactionEntity) {
        put(a.copy(linkedTxnId = b.id, needsReview = false))
        put(b.copy(linkedTxnId = a.id, needsReview = false))
    }

    private fun window(tx: TransactionEntity, ms: Long) =
        byId.values.filter { it.id != tx.id && kotlin.math.abs(it.occurredAt - tx.occurredAt) <= ms }

    private fun put(t: TransactionEntity) { byId[t.id] = t; dirty += t.id }

    companion object {
        private val NOT_SPEND = setOf(TxnType.TRANSFER, TxnType.CC_BILL_PAYMENT, TxnType.INVESTMENT, TxnType.REFUND)
    }
}
