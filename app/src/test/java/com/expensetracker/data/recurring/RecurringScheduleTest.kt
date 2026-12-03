package com.expensetracker.data.recurring

import com.expensetracker.data.db.CardStatementEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.recurring.R.date
import com.expensetracker.data.recurring.R.item
import com.expensetracker.data.recurring.R.tx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringScheduleTest {

    @Test fun paidWhenMatchingPaymentNearDueDate() {
        val c = RecurringSchedule.forItem(item("netflix", 64_900, 5), listOf(tx("netflix", 64_900, date(2026, 7, 4))), date(2026, 7, 10))
        assertTrue(c.paid)
    }

    @Test fun dueInDaysWhenNotYetPaid() {
        val c = RecurringSchedule.forItem(item("netflix", 64_900, 15), emptyList(), date(2026, 7, 12))
        assertFalse(c.paid); assertEquals(3, c.daysUntilDue)
    }

    @Test fun moreThanAWeekLateRollsToNextMonth() {
        val c = RecurringSchedule.forItem(item("gym", 150_000, 2), emptyList(), date(2026, 7, 20))
        assertEquals(date(2026, 8, 2) - 12 * 3_600_000L, c.dueDate); assertFalse(c.paid)
    }

    @Test fun day31ClampsInShortMonth() {
        val c = RecurringSchedule.forItem(item("x", 1_000, 31), emptyList(), date(2026, 6, 10))
        assertEquals(MonthMath.startOfDay(date(2026, 6, 30)), c.dueDate)
    }

    @Test fun sipNeedsExactAmount() {
        val sip = item("groww", 100_000, 1, tol = 0, kind = RecurringKind.SIP)
        assertFalse(RecurringSchedule.forItem(sip, listOf(tx("groww", 100_500, date(2026, 7, 1))), date(2026, 7, 3)).paid)
        assertTrue(RecurringSchedule.forItem(sip, listOf(tx("groww", 100_000, date(2026, 7, 1))), date(2026, 7, 3)).isInvestment)
    }

    @Test fun emiMonthsRemainingCountsDownOncePerMonth() {
        val emi = item("bajaj", 500_000, 5, kind = RecurringKind.EMI, months = 10, createdAt = date(2026, 4, 1))
        val rows = listOf(tx("bajaj", 500_000, date(2026, 3, 5)), tx("bajaj", 500_000, date(2026, 4, 5)),
                          tx("bajaj", 500_000, date(2026, 5, 5)), tx("bajaj", 500_000, date(2026, 5, 6)))
        assertEquals(8, RecurringSchedule.monthsRemaining(emi, rows))
    }

    @Test fun cardDueIsStatementMinusPaymentsSince() {
        val st = CardStatementEntity(accountId = 7, cardTail = "8800", totalDuePaise = 1_000_000, minDuePaise = null,
            dueDate = MonthMath.startOfDay(date(2026, 7, 21)), receivedAt = date(2026, 7, 10), messageHash = "m")
        val pay = tx(null, 400_000, date(2026, 7, 15), type = TxnType.CC_BILL_PAYMENT, dir = Direction.CREDIT)
        val c = RecurringSchedule.forCard(7, "ICICI ••8800", 21, listOf(st), listOf(pay), date(2026, 7, 18))!!
        assertEquals(600_000L, c.amountPaise); assertFalse(c.paid); assertEquals(3, c.daysUntilDue)
        val full = tx(null, 600_000, date(2026, 7, 19), type = TxnType.CC_BILL_PAYMENT, dir = Direction.CREDIT)
        assertTrue(RecurringSchedule.forCard(7, "c", 21, listOf(st), listOf(pay, full), date(2026, 7, 20))!!.paid)
    }

    @Test fun oldStatementGivesNoCardDue() {
        val st = CardStatementEntity(accountId = 7, cardTail = "8800", totalDuePaise = 1_000, minDuePaise = null,
            dueDate = null, receivedAt = date(2026, 5, 10), messageHash = "m")
        assertNull(RecurringSchedule.forCard(7, "c", 21, listOf(st), emptyList(), date(2026, 7, 18)))
    }

    @Test fun monthlyTotalsSplitBillsAndInvestments() {
        val (bills, inv) = RecurringSchedule.monthlyTotals(listOf(item("n", 64_900, 5), item("g", 100_000, 1, kind = RecurringKind.SIP),
            item("e", 500_000, 5, kind = RecurringKind.EMI)))
        assertEquals(564_900L, bills); assertEquals(100_000L, inv)
    }
}
