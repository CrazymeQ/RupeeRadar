package com.expensetracker.data.recurring

import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.CardStatementEntity
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType

/**
 * Paid / due state of commitments for the Home section and reminders. Computed
 * from transactions every time — nothing is written to transaction rows. Pure.
 */
object RecurringSchedule {

    /** A payment within ±7 days of the due date counts for that cycle. */
    private const val MATCH_WINDOW_DAYS = 7

    data class Commitment(
        val key: String,                 // "r:<id>" or "card:<accountId>"
        val label: String,
        val amountPaise: Long,
        val dueDate: Long,               // start of day
        val paid: Boolean,
        val daysUntilDue: Int,           // negative = late
        val isInvestment: Boolean,
        val monthsRemaining: Int? = null,
        val recurringId: Long? = null
    )

    /** This month's due date for a monthly item (day clamped to the month's length). */
    fun dueDateFor(item: RecurringEntity, now: Long): Long = MonthMath.dayInMonth(now, item.dayOfMonth)

    fun matches(item: RecurringEntity, tx: TransactionEntity): Boolean =
        tx.direction == Direction.DEBIT && tx.status == TxnStatus.POSTED && tx.parentId == null &&
        (tx.recurringId == item.id || (tx.merchantKey == item.merchantKey &&
            RecurringDetector.amountMatches(item.expectedPaise, item.tolerancePct, tx.amountPaise)))

    fun isPaid(item: RecurringEntity, dueDate: Long, rows: List<TransactionEntity>): Boolean =
        rows.any { matches(item, it) && kotlin.math.abs(MonthMath.startOfDay(it.occurredAt) - dueDate) <= MATCH_WINDOW_DAYS * MonthMath.DAY }

    /**
     * EMIs: months left now = [RecurringEntity.monthsRemaining] (as of creation)
     * minus matched payments since then. Null for other kinds.
     */
    fun monthsRemaining(item: RecurringEntity, rows: List<TransactionEntity>): Int? {
        val start = item.monthsRemaining ?: return null
        val paidMonths = rows.filter { matches(item, it) && it.occurredAt >= item.createdAt }
            .map { MonthMath.monthIndex(it.occurredAt) }.toSet().size
        return (start - paidMonths).coerceAtLeast(0)
    }

    fun forItem(item: RecurringEntity, rows: List<TransactionEntity>, now: Long): Commitment {
        val due = dueDateFor(item, now)
        val paid = isPaid(item, due, rows)
        // Unpaid and more than a week late: assume skipped this month, show next month's date.
        val today = MonthMath.startOfDay(now)
        val effectiveDue = if (!paid && MonthMath.daysBetween(due, today) > MATCH_WINDOW_DAYS)
            MonthMath.dayInMonth(now, item.dayOfMonth, 1) else due
        return Commitment(
            key = "r:${item.id}", label = item.label, amountPaise = item.expectedPaise, dueDate = effectiveDue,
            paid = paid && effectiveDue == due, daysUntilDue = MonthMath.daysBetween(today, effectiveDue),
            isInvestment = item.kind == RecurringKind.SIP, monthsRemaining = monthsRemaining(item, rows), recurringId = item.id
        )
    }

    /**
     * Credit-card due from the latest statement SMS (≤ 40 days old): amount =
     * statement total − bill payments received since; paid when nothing is left.
     */
    fun forCard(
        accountId: Long, label: String, dueDay: Int?, statements: List<CardStatementEntity>,
        cardRows: List<TransactionEntity>, now: Long
    ): Commitment? {
        val s = statements.filter { now - it.receivedAt <= 40 * MonthMath.DAY && it.receivedAt <= now }.maxByOrNull { it.receivedAt } ?: return null
        val due = s.dueDate ?: dueDay?.let {
            val d = MonthMath.dayInMonth(s.receivedAt, it)
            if (d <= MonthMath.startOfDay(s.receivedAt)) MonthMath.dayInMonth(s.receivedAt, it, 1) else d
        } ?: return null
        val paidSince = cardRows.filter {
            it.direction == Direction.CREDIT && it.type == TxnType.CC_BILL_PAYMENT && it.status == TxnStatus.POSTED && it.occurredAt >= s.receivedAt
        }.sumOf { it.amountPaise }
        val left = s.totalDuePaise - paidSince
        if (s.totalDuePaise <= 0) return null
        return Commitment(
            key = "card:$accountId", label = label, amountPaise = maxOf(left, 0), dueDate = due,
            paid = left <= 0, daysUntilDue = MonthMath.daysBetween(MonthMath.startOfDay(now), due), isInvestment = false
        )
    }

    /**
     * Home "Monthly commitments": confirmed items (EMIs with months left only)
     * plus each card's due. Unpaid first, soonest first; then paid.
     */
    fun commitments(
        items: List<RecurringEntity>, cards: List<AccountEntity>, statements: List<CardStatementEntity>,
        rows: List<TransactionEntity>, now: Long, cardLabel: (AccountEntity) -> String
    ): List<Commitment> {
        val fromItems = items.filter { it.status == RecurringStatus.CONFIRMED }
            .map { forItem(it, rows, now) }
            .filter { it.monthsRemaining == null || it.monthsRemaining > 0 }
        val fromCards = cards.mapNotNull { card ->
            forCard(card.id, cardLabel(card), card.dueDay, statements.filter { it.accountId == card.id },
                rows.filter { it.accountId == card.id }, now)
        }
        return (fromItems + fromCards).sortedWith(compareBy<Commitment> { it.paid }.thenBy { it.daysUntilDue })
    }

    /** Unpaid commitments due in 0..[leadDays] days. */
    fun dueSoon(list: List<Commitment>, leadDays: Int = 3): List<Commitment> =
        list.filter { !it.paid && it.amountPaise > 0 && it.daysUntilDue in 0..leadDays }

    /** Monthly totals of confirmed items: bills (incl. EMIs) vs investments (SIPs). */
    fun monthlyTotals(items: List<RecurringEntity>): Pair<Long, Long> {
        val (inv, bills) = items.partition { it.kind == RecurringKind.SIP }
        return bills.sumOf { it.expectedPaise } to inv.sumOf { it.expectedPaise }
    }
}
