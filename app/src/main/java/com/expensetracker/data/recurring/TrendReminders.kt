package com.expensetracker.data.recurring

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType

/**
 * "Based on last month" reminders (user request, Phase 4): a notable payment
 * made last month that has not happened yet this month, around the same date.
 * Not a recurring item — just a nudge. Pure Kotlin.
 *
 * A candidate is last month's debit that is
 *  - an expense (or a payment to a person), ≥ [MIN_PAISE];
 *  - to a merchant paid at most twice last month (not a daily spend);
 *  - not already a recurring item (any status, incl. dismissed);
 *  - not yet paid this month (no payment ≥ 80% of it to the same merchant).
 */
object TrendReminders {

    const val MIN_PAISE = 1_000_00L
    const val LEAD_DAYS = 3

    data class Nudge(val merchantKey: String, val label: String, val amountPaise: Long, val expectedDate: Long) {
        /** Once per merchant per month. */
        val id: String get() = "$merchantKey|${MonthMath.monthIndex(expectedDate)}"
    }

    fun candidates(rows: List<TransactionEntity>, recurring: List<RecurringEntity>, now: Long): List<Nudge> {
        val thisMonth = MonthMath.monthIndex(now)
        val debits = rows.filter {
            it.direction == Direction.DEBIT && it.status == TxnStatus.POSTED && it.parentId == null && it.merchantKey != null &&
            (it.type == TxnType.EXPENSE || it.type == TxnType.TRANSFER)
        }
        val lastMonth = debits.filter { MonthMath.monthIndex(it.occurredAt) == thisMonth - 1 }
        val thisMonthRows = debits.filter { MonthMath.monthIndex(it.occurredAt) == thisMonth && it.occurredAt <= now }
        val covered = recurring.map { it.merchantKey }.toSet()
        return lastMonth.groupBy { it.merchantKey!! }
            .filter { (key, list) -> list.size <= 2 && key !in covered }
            .flatMap { (key, list) -> list.filter { it.amountPaise >= MIN_PAISE }.map { key to it } }
            .filter { (key, tx) -> thisMonthRows.none { it.merchantKey == key && it.amountPaise * 100 >= tx.amountPaise * 80 } }
            .map { (key, tx) -> Nudge(key, tx.merchant ?: key, tx.amountPaise, MonthMath.dayInMonth(now, MonthMath.dayOfMonth(tx.occurredAt))) }
            .filter { it.expectedDate >= MonthMath.startOfDay(now) }
            .distinctBy { it.merchantKey }
    }

    /** Nudges whose expected date is 0..[LEAD_DAYS] days away. */
    fun dueForReminder(nudges: List<Nudge>, now: Long): List<Nudge> =
        nudges.filter { MonthMath.daysBetween(MonthMath.startOfDay(now), it.expectedDate) in 0..LEAD_DAYS }
}
