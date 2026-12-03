package com.expensetracker.data.usecase

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.LinkRules.DAY
import com.expensetracker.data.usecase.LinkRules.MINUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkPassTest {

    private val t0 = 1_700_000_000_000L

    private fun tx(
        id: Long, body: String, paise: Long = 50_000, dir: Direction = Direction.DEBIT, at: Long = t0,
        acc: Long? = 1, key: String? = null, edited: Boolean = false, category: Long? = null,
        type: TxnType = if (dir == Direction.DEBIT) TxnType.EXPENSE else TxnType.INCOME, review: Boolean = true
    ) = TransactionEntity(
        id = id, rawSource = "SMS", rawSender = "AX-ICICIT-S", rawBody = body, amountPaise = paise,
        occurredAt = at, merchant = key, merchantKey = key, accountTail = null, accountId = acc,
        categoryId = category, confidence = 1f, needsReview = review, direction = dir, type = type,
        hash = "h$id", isUserEdited = edited
    )

    private fun pass(vararg rows: TransactionEntity, owned: Set<Long> = setOf(1, 2, 9), tails: List<String> = listOf("701", "123"),
                     p2p: Set<String> = emptySet()) =
        LinkPass(rows.toList(), owned, tails) { it.merchantKey in p2p }.apply { processAll() }

    @Test fun cardBillDebitAndCardCreditLink() {
        val p = pass(
            tx(1, "Acct XX701 debited for Rs 6420.50 on 13-Jun-26; CRED Club credited. UPI:401234567890.", 642_050),
            tx(2, "Payment of Rs 6,420.50 has been received on your ICICI Bank Credit Card XX8800 on 14-JUN-26.", 642_050,
               Direction.CREDIT, at = t0 + DAY, acc = 9)
        )
        assertEquals(TxnType.CC_BILL_PAYMENT, p.row(1)!!.type); assertEquals(TxnType.CC_BILL_PAYMENT, p.row(2)!!.type)
        assertEquals(2L, p.row(1)!!.linkedTxnId); assertEquals(1L, p.row(2)!!.linkedTxnId)
        assertFalse(p.row(1)!!.needsReview)
    }

    @Test fun selfTransferPairBecomesTransfer() {
        val p = pass(
            tx(1, "Rs 10,000 debited from A/c XX701 via IMPS", 1_000_000, acc = 1),
            tx(2, "Rs 10,000 credited to A/c XX6060 via IMPS", 1_000_000, Direction.CREDIT, at = t0 + 3 * MINUTE, acc = 2)
        )
        assertEquals(TxnType.TRANSFER, p.row(1)!!.type); assertEquals(TxnType.TRANSFER, p.row(2)!!.type)
        assertEquals(2L, p.row(1)!!.linkedTxnId)
    }

    @Test fun singleSmsTransferToOwnedAccountIsTransfer() {
        val p = pass(tx(1, "ICICI Bank Acct XX701 debited with Rs 500.00 on 27-Apr-26 & Acct XX123 credited.IMPS:612345678901."))
        assertEquals(TxnType.TRANSFER, p.row(1)!!.type); assertFalse(p.row(1)!!.needsReview)
    }

    @Test fun singleSmsTransferToUnknownAccountGoesToReview() {
        val p = pass(tx(1, "ICICI Bank Acct XX701 debited with Rs 500.00 on 27-Apr-26 & Acct XX777 credited.IMPS:612345678901.", review = false))
        assertEquals(TxnType.EXPENSE, p.row(1)!!.type); assertTrue(p.row(1)!!.needsReview)
    }

    @Test fun iwishIsInvestment() {
        val p = pass(tx(1, "Expense of ₹10000.0 paid to Iwish Icici", 1_000_000))
        assertEquals(TxnType.INVESTMENT, p.row(1)!!.type); assertFalse(p.row(1)!!.needsReview)
    }

    @Test fun refundNoticeIsNeverCounted() {
        val p = pass(tx(1, "Dear user, refund of Rs 298.00 for your Zepto order X1 has been initiated. It should reflect within 5-7 days", 29_800, Direction.CREDIT))
        assertEquals(TxnType.REFUND, p.row(1)!!.type); assertNull(p.row(1)!!.linkedTxnId)
    }

    @Test fun creditFromShopYouBoughtFromIsRefund() {
        val p = pass(
            tx(1, "Rs 298 paid to Zepto", 29_800, key = "zepto", category = 7, at = t0 - 5 * DAY),
            tx(2, "Acct XX701 is credited with Rs 298.00 from ZEPTO. UPI:401234567810", 29_800, Direction.CREDIT, key = "zepto")
        )
        assertEquals(TxnType.REFUND, p.row(2)!!.type); assertEquals(1L, p.row(2)!!.linkedTxnId); assertEquals(7L, p.row(2)!!.categoryId)
    }

    @Test fun creditFromPersonIsNotRefund() {
        val p = pass(
            tx(1, "Rs 500 paid to Ravi", 50_000, key = "ravi kumar", at = t0 - DAY),
            tx(2, "Acct XX701 is credited with Rs 500.00 from RAVI KUMAR.", 50_000, Direction.CREDIT, key = "ravi kumar"),
            p2p = setOf("ravi kumar")
        )
        assertEquals(TxnType.INCOME, p.row(2)!!.type)
    }

    @Test fun reversalMarksOriginalReversed() {
        val p = pass(
            tx(1, "Rs.450.00 debited from A/c XX4321 to swiggy", 45_000, at = t0 - DAY),
            tx(2, "Rs.450.00 credited to A/c XX4321. Reversal of UPI txn Ref No 401234567897", 45_000, Direction.CREDIT)
        )
        assertEquals(TxnStatus.REVERSED, p.row(1)!!.status)
        assertEquals(TxnType.REFUND, p.row(2)!!.type); assertEquals(1L, p.row(2)!!.linkedTxnId)
    }

    @Test fun failedDebitIsFailed() {
        val p = pass(tx(1, "Your UPI transaction of Rs.300.00 from A/c XX4321 to swiggy has failed.", 30_000))
        assertEquals(TxnStatus.FAILED, p.row(1)!!.status)
    }

    @Test fun userEditedRowsAreNeverChanged() {
        val edited = tx(1, "Expense of ₹10000.0 paid to Iwish Icici", 1_000_000, edited = true)
        val p = pass(edited)
        assertEquals(edited, p.row(1)); assertTrue(p.changed.isEmpty())
    }

    @Test fun runningTwiceChangesNothingMore() {
        val rows = listOf(
            tx(1, "Acct XX701 debited for Rs 100; CRED Club credited.", 10_000),
            tx(2, "Payment of Rs 100.00 has been received on your ICICI Bank Credit Card XX8800", 10_000, Direction.CREDIT, at = t0 + DAY, acc = 9)
        )
        val first = LinkPass(rows, setOf(1, 9), emptyList()) { false }.apply { processAll() }
        val second = LinkPass(rows.map { first.row(it.id)!! }, setOf(1, 9), emptyList()) { false }.apply { processAll() }
        assertTrue(second.changed.isEmpty())
    }
}
