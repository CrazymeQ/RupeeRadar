package com.expensetracker.data.recurring

import com.expensetracker.data.db.TxnType
import com.expensetracker.data.recurring.R.date
import com.expensetracker.data.recurring.R.item
import com.expensetracker.data.recurring.R.tx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendAndSipTest {

    // ── Trend reminders ──────────────────────────────────────────────────────

    @Test fun lastMonthsNotablePaymentNotYetPaidIsNudged3DaysBefore() {
        val rows = listOf(tx("landlord", 1_500_000, date(2026, 6, 15)))
        val nudges = TrendReminders.candidates(rows, emptyList(), date(2026, 7, 12))
        assertEquals(listOf("landlord"), nudges.map { it.merchantKey })
        assertEquals(1, TrendReminders.dueForReminder(nudges, date(2026, 7, 12)).size)
        assertTrue(TrendReminders.dueForReminder(nudges, date(2026, 7, 8)).isEmpty())
    }

    @Test fun alreadyPaidThisMonthOrSmallOrFrequentIsNotNudged() {
        val now = date(2026, 7, 12)
        assertTrue(TrendReminders.candidates(listOf(tx("a", 1_500_000, date(2026, 6, 15)), tx("a", 1_400_000, date(2026, 7, 2))), emptyList(), now).isEmpty())
        assertTrue(TrendReminders.candidates(listOf(tx("b", 50_000, date(2026, 6, 15))), emptyList(), now).isEmpty())
        assertTrue(TrendReminders.candidates((10..14).map { tx("c", 200_000, date(2026, 6, it)) }, emptyList(), now).isEmpty())
    }

    @Test fun recurringItemsAndPastDatesAreNotNudged() {
        val now = date(2026, 7, 20)
        assertTrue(TrendReminders.candidates(listOf(tx("a", 1_500_000, date(2026, 6, 25))), listOf(item("a", 1, 1)), now).isEmpty())
        assertTrue(TrendReminders.candidates(listOf(tx("b", 1_500_000, date(2026, 6, 10))), emptyList(), now).isEmpty())
    }

    // ── One-time SIP reclassification ────────────────────────────────────────

    @Test fun userEditedSipDebitsMatchingSipAmountBecomeInvestment() {
        val b = R.sipBody("Groww", 550)
        val rows = listOf(
            tx("groww", 55_000, date(2026, 6, 1), b, TxnType.INVESTMENT),
            tx("groww", 55_000, date(2026, 6, 8), b, TxnType.EXPENSE, edited = true),
            tx("groww", 99_900, date(2026, 6, 9), R.sipBody("Groww", 999), TxnType.EXPENSE, edited = true),   // one-off amount
            tx("groww", 55_000, date(2026, 6, 10), "UPI to Groww", TxnType.EXPENSE, edited = true)              // not a mandate
        )
        val changed = SipReclassify.changes(rows)
        assertEquals(listOf(rows[1].id), changed.map { it.id })
        assertEquals(TxnType.INVESTMENT, changed.single().type); assertTrue(changed.single().isUserEdited)
    }
}
