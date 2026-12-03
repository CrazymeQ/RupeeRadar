package com.expensetracker.data.card

import com.expensetracker.data.db.CardStatementEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CardSummaryTest {

    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0, 0) }.timeInMillis
    private fun dayStart(y: Int, m: Int, d: Int) = at(y, m, d, 0)

    @Test fun cycleRunsFromDayAfterStatementToStatementDay() {
        val c = BillingCycle.containing(15, at(2026, 12, 3))
        assertEquals(dayStart(2026, 11, 16), c.start)
        assertEquals(dayStart(2026, 12, 16) - 1, c.endInclusive)
    }

    @Test fun dayAfterStatementStartsNextCycle() {
        val c = BillingCycle.containing(15, at(2026, 12, 16, 0))
        assertEquals(dayStart(2026, 12, 16), c.start)
        assertEquals(dayStart(2027, 1, 16) - 1, c.endInclusive)
    }

    @Test fun billingDay31ClampsInShortMonths() {
        val c = BillingCycle.containing(31, at(2026, 2, 10))
        assertEquals(dayStart(2026, 2, 1), c.start)            // Jan 31 statement → cycle starts Feb 1
        assertEquals(dayStart(2026, 3, 1) - 1, c.endInclusive) // Feb 28 statement
    }

    @Test fun previousAndNextAreContiguous() {
        val c = BillingCycle.containing(15, at(2026, 12, 3))
        assertEquals(c.start - 1, c.previous(15).endInclusive)
        assertEquals(c.endInclusive + 1, c.next(15).start)
    }

    private var nextId = 1L
    private fun row(paise: Long, t: Long, dir: Direction = Direction.DEBIT, type: TxnType = TxnType.EXPENSE,
                    status: TxnStatus = TxnStatus.POSTED, merchant: String = "Shop") = TransactionEntity(
        id = nextId++, rawSource = "SMS", rawSender = "X", rawBody = "b", amountPaise = paise, occurredAt = t,
        merchant = merchant, accountTail = "8800", accountId = 9, categoryId = null, confidence = 1f,
        needsReview = false, direction = dir, type = type, hash = "h$nextId", status = status
    )

    @Test fun summaryBilledPaymentsAndBankMismatch() {
        val cycle = BillingCycle.containing(15, at(2026, 6, 1))           // 16 May – 15 Jun
        val ledger = listOf(
            row(100_000, at(2026, 5, 20)),                                 // charge
            row(50_050, at(2026, 6, 10)),                                  // charge
            row(10_000, at(2026, 6, 12), Direction.CREDIT, TxnType.REFUND), // refund on card
            row(30_000, at(2026, 6, 11), status = TxnStatus.FAILED),       // failed: ignored
            row(99_999, at(2026, 6, 20)),                                  // next cycle: ignored
            row(140_050, at(2026, 6, 25), Direction.CREDIT, TxnType.CC_BILL_PAYMENT) // payment for this cycle
        )
        val stmt = CardStatementEntity(1, 9, "8800", 150_050, 7_500, null, at(2026, 6, 16), "s")
        val s = CardSummary.compute(cycle, ledger, cycle.next(15).endInclusive, listOf(stmt), 1_000_000)
        assertEquals(150_050L, s.chargesPaise)
        assertEquals(10_000L, s.creditsPaise)
        assertEquals(140_050L, s.billedPaise)
        assertEquals(140_050L, s.paymentsPaise)
        assertEquals(10_000L, s.mismatchPaise)
        assertEquals(3, s.items.size)
        assertEquals(0f, s.utilization!!, 0.0001f)
    }

    @Test fun noStatementMeansNoMismatch() {
        val cycle = BillingCycle.containing(15, at(2026, 6, 1))
        val s = CardSummary.compute(cycle, emptyList(), cycle.next(15).endInclusive, emptyList(), null)
        assertNull(s.mismatchPaise); assertNull(s.utilization)
    }

    @Test fun csvHasRowsAndTotalsAndQuotesCommas() {
        val cycle = BillingCycle.containing(15, at(2026, 6, 1))
        val s = CardSummary.compute(cycle, listOf(row(12_345, at(2026, 6, 1), merchant = "Avenue, Supermart")),
            cycle.next(15).endInclusive, emptyList(), null)
        val csv = CardSummary.toCsv(s) { "2026-06-01" }
        assertTrue(csv.contains("2026-06-01,\"Avenue, Supermart\",EXPENSE,-123.45"))
        assertTrue(csv.contains(",Billed (app),,123.45"))
    }
}
