package com.expensetracker.data.card

import com.expensetracker.data.db.CardStatementEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.money.Money

/**
 * One card cycle, computed from the card's own ledger (every posted row on the
 * card account). This is the bank's view — what the card was charged — not the
 * spend total (which comes only from spend_view). Pure Kotlin.
 *
 *  billed   = charges in the cycle − refunds / reversals credited to the card
 *  payments = bill payments received from the cycle end up to the next cycle end
 *  bank     = the statement SMS received within 5 days after the cycle end
 */
data class CardSummary(
    val cycle: BillingCycle,
    val items: List<TransactionEntity>,
    val chargesPaise: Long,
    val creditsPaise: Long,
    val paymentsPaise: Long,
    val bankStatement: CardStatementEntity?,
    val limitPaise: Long?
) {
    val billedPaise: Long get() = chargesPaise - creditsPaise

    /** Bank total − app total, or null when there is no statement SMS. */
    val mismatchPaise: Long? get() = bankStatement?.let { it.totalDuePaise - billedPaise }

    /** 0..1 (may exceed 1 when over limit), null without a limit. */
    val utilization: Float? get() = limitPaise?.takeIf { it > 0 }?.let { (billedPaise.coerceAtLeast(0) - paymentsPaise).coerceAtLeast(0).toFloat() / it }

    companion object {
        private const val STATEMENT_GRACE = 5 * 24 * 60 * 60 * 1000L

        fun compute(
            cycle: BillingCycle,
            ledger: List<TransactionEntity>,
            nextCycleEnd: Long,
            statements: List<CardStatementEntity>,
            limitPaise: Long?
        ): CardSummary {
            val posted = ledger.filter { it.status == TxnStatus.POSTED && it.parentId == null }
            val inCycle = posted.filter { it.occurredAt in cycle }
            val charges = inCycle.filter { it.direction == Direction.DEBIT }.sumOf { it.amountPaise }
            val credits = inCycle.filter { it.direction == Direction.CREDIT && it.type != TxnType.CC_BILL_PAYMENT }.sumOf { it.amountPaise }
            val payments = posted.filter {
                it.direction == Direction.CREDIT && it.type == TxnType.CC_BILL_PAYMENT &&
                it.occurredAt > cycle.endInclusive && it.occurredAt <= nextCycleEnd
            }.sumOf { it.amountPaise }
            val bank = statements.filter { it.receivedAt > cycle.endInclusive - STATEMENT_GRACE && it.receivedAt <= cycle.endInclusive + STATEMENT_GRACE }
                .maxByOrNull { it.receivedAt }
            return CardSummary(cycle, inCycle.sortedBy { it.occurredAt }, charges, credits, payments, bank, limitPaise)
        }

        /** CSV of a cycle's items (amounts as plain rupees, debits negative). */
        fun toCsv(summary: CardSummary, fmtDate: (Long) -> String): String = buildString {
            append("Date,Description,Type,Amount (INR)\n")
            for (t in summary.items) {
                val sign = if (t.direction == Direction.DEBIT) "-" else ""
                append(fmtDate(t.occurredAt)).append(',')
                append(csv(t.merchant ?: "Unknown")).append(',')
                append(t.type.name).append(',')
                append(sign).append(Money.toPlainRupees(t.amountPaise)).append('\n')
            }
            append(",Billed (app),,").append(Money.toPlainRupees(summary.billedPaise)).append('\n')
            summary.bankStatement?.let { append(",Statement (bank),,").append(Money.toPlainRupees(it.totalDuePaise)).append('\n') }
        }

        private fun csv(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}
