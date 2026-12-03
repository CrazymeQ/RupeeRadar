package com.expensetracker.data.recurring

import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType

/** Pre-filled recurring items for the "Mark as recurring" / "Add" forms. Pure. */
object RecurringDraft {

    fun from(tx: TransactionEntity): RecurringEntity {
        val kind = if (tx.type == TxnType.INVESTMENT) RecurringKind.SIP else RecurringKind.OTHER
        return RecurringEntity(
            merchantKey = keyFor(tx.merchantKey ?: tx.merchant),
            label = tx.merchant ?: "Recurring payment",
            expectedPaise = tx.amountPaise,
            tolerancePct = if (kind == RecurringKind.SIP) 0 else 10,
            dayOfMonth = MonthMath.dayOfMonth(tx.occurredAt),
            accountId = tx.accountId,
            status = RecurringStatus.CONFIRMED,
            kind = kind
        )
    }

    fun blank(now: Long) = RecurringEntity(
        merchantKey = "", label = "", expectedPaise = 0, dayOfMonth = MonthMath.dayOfMonth(now),
        status = RecurringStatus.CONFIRMED, kind = RecurringKind.BILL
    )

    /** Manual items without a merchant key match by their name. */
    fun keyFor(name: String?): String = name?.lowercase()?.trim()?.ifEmpty { null } ?: "manual"
}
