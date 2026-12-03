package com.expensetracker.data.recurring

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import java.util.Calendar

/** Builders shared by the recurring tests. Dates are local, noon. */
internal object R {
    fun date(y: Int, m: Int, d: Int): Long = Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0) }.timeInMillis

    private var nextId = 1L
    fun tx(
        key: String?, paise: Long, at: Long, body: String = "Rs debited towards $key",
        type: TxnType = TxnType.EXPENSE, dir: Direction = Direction.DEBIT, edited: Boolean = false,
        status: TxnStatus = TxnStatus.POSTED, recurringId: Long? = null
    ) = TransactionEntity(
        id = nextId++, rawSource = "SMS", rawSender = "X", rawBody = body, amountPaise = paise, occurredAt = at,
        merchant = key?.replaceFirstChar { it.uppercase() }, merchantKey = key, accountTail = "701", accountId = 1,
        categoryId = null, confidence = 1f, needsReview = false, direction = dir, type = type, hash = "h$nextId",
        isUserEdited = edited, status = status, recurringId = recurringId
    )

    fun item(
        key: String, paise: Long, day: Int, id: Long = 1, tol: Int = 10, kind: RecurringKind = RecurringKind.OTHER,
        status: RecurringStatus = RecurringStatus.CONFIRMED, months: Int? = null, createdAt: Long = 0
    ) = RecurringEntity(id = id, merchantKey = key, label = key, expectedPaise = paise, tolerancePct = tol, dayOfMonth = day,
        status = status, kind = kind, monthsRemaining = months, createdAt = createdAt)

    fun sipBody(name: String, rupees: Int) =
        "Rs $rupees.00 debited from ICICI Bank Savings Account XX701 towards $name for Mandate Created AutoPay Retrieval Ref No.4012"
}
