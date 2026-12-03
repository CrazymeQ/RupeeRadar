package com.expensetracker.data.recurring

import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.recurring.R.date
import com.expensetracker.data.recurring.R.tx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringDetectorTest {

    private val now = date(2026, 7, 20)
    private fun detect(rows: List<com.expensetracker.data.db.TransactionEntity>, existing: List<com.expensetracker.data.db.RecurringEntity> = emptyList(),
                       p2p: Set<String> = emptySet()) = RecurringDetector.detect(rows, existing, now) { it in p2p }

    @Test fun keywordSipIn2Of3MonthsIsSuggestedAsSip() {
        val body = R.sipBody("ICCL Mutual Fun", 2000)
        val s = detect(listOf(tx("iccl", 200_000, date(2026, 6, 3), body, TxnType.INVESTMENT),
                              tx("iccl", 200_000, date(2026, 7, 3), body, TxnType.INVESTMENT))).single()
        assertEquals(RecurringKind.SIP, s.kind); assertEquals(0, s.tolerancePct); assertEquals(3, s.dayOfMonth)
    }

    @Test fun sameMerchantDifferentSipAmountsAndDaysAreSeparateItems() {
        fun sip(p: Long, m: Int, d: Int) = tx("iccl", p, date(2026, m, d), R.sipBody("ICCL Mutual Fun", (p / 100).toInt()), TxnType.INVESTMENT)
        val rows = listOf(sip(100_000, 5, 7), sip(100_000, 6, 7), sip(100_000, 7, 7),
                          sip(200_000, 5, 26), sip(200_000, 6, 26), sip(400_000, 5, 23), sip(400_000, 6, 23))
        val got = detect(rows).map { it.expectedPaise to it.dayOfMonth }.toSet()
        assertEquals(setOf(100_000L to 7, 200_000L to 26, 400_000L to 23), got)
    }

    @Test fun noKeywordNeeds3Of4Months() {
        val two = listOf(tx("gym", 150_000, date(2026, 6, 10)), tx("gym", 150_000, date(2026, 7, 11)))
        assertTrue(detect(two).isEmpty())
        val three = two + tx("gym", 155_000, date(2026, 5, 9))
        assertEquals(1, detect(three).size)
    }

    @Test fun dailyMerchantOnRandomDaysIsNotRecurring() {
        val rows = (4..7).flatMap { m -> listOf(3, 9, 15, 22, 28).map { d -> tx("hungerbox", 9_000, date(2026, m, d)) } }
        assertTrue(detect(rows).isEmpty())
    }

    @Test fun oneFixedChargeAtAFrequentMerchantIsNotRecurring() {
        // Canteen: one ₹51 charge around the 4th each month among many others.
        val rows = (5..7).flatMap { m -> listOf(tx("hungerbox", 5_100, date(2026, m, 4))) +
            listOf(8, 12, 16, 20, 24).map { d -> tx("hungerbox", 3_000L + d * 500, date(2026, m, d)) } }
        assertTrue(detect(rows).isEmpty())
    }

    @Test fun frequentMerchantWithMandateKeywordIsStillSuggested() {
        val rows = (5..7).flatMap { m -> listOf(tx("airtel", 59_900, date(2026, m, 4), "AutoPay debit towards Airtel")) +
            listOf(8, 12, 16, 20, 24).map { d -> tx("airtel", 1_000L + d, date(2026, m, d)) } }
        assertEquals(59_900L, detect(rows).single().expectedPaise)
    }

    @Test fun fundPlatformWithManySipsIsSuggestedEvenIfSeenAsPerson() {
        // ICCL: 4–5 SIP debits a month on different days; normaliser flags it P2P.
        fun sip(p: Long, m: Int, d: Int) = tx("iccl", p, date(2026, m, d), R.sipBody("ICCL Mutual Fun", (p / 100).toInt()), TxnType.INVESTMENT)
        val rows = (5..7).flatMap { m -> listOf(sip(100_000, m, 7), sip(100_000, m, 15), sip(200_000, m, 3), sip(200_000, m, 26), sip(400_000, m, 23)) }
        assertEquals(5, detect(rows, p2p = setOf("iccl")).size)
    }

    @Test fun amountOutside10PercentIsNotTheSameItem() {
        val rows = listOf(tx("x", 100_000, date(2026, 5, 5)), tx("x", 130_000, date(2026, 6, 5)), tx("x", 100_000, date(2026, 7, 5)))
        assertTrue(detect(rows).isEmpty())
    }

    @Test fun dayWindowWrapsAroundMonthEnd() {
        val rows = listOf(tx("rent", 2_000_000, date(2026, 4, 30)), tx("rent", 2_000_000, date(2026, 6, 1)), tx("rent", 2_000_000, date(2026, 7, 2)))
        assertEquals(1, detect(rows).size)
    }

    @Test fun personNeeds3MonthsEvenWithKeyword() {
        val b = "NACH debit to Lakshmi"
        val two = listOf(tx("lakshmi", 1_200_000, date(2026, 6, 5), b), tx("lakshmi", 1_200_000, date(2026, 7, 5), b))
        assertTrue(detect(two, p2p = setOf("lakshmi")).isEmpty())
        assertEquals(1, detect(two + tx("lakshmi", 1_200_000, date(2026, 5, 4), b), p2p = setOf("lakshmi")).size)
    }

    @Test fun dismissedOrExistingItemsAreNotSuggestedAgain() {
        val rows = listOf(tx("netflix", 64_900, date(2026, 5, 5)), tx("netflix", 64_900, date(2026, 6, 5)), tx("netflix", 64_900, date(2026, 7, 5)))
        assertEquals(RecurringKind.SUBSCRIPTION, detect(rows).single().kind)
        assertTrue(detect(rows, listOf(R.item("netflix", 64_900, 6, status = RecurringStatus.DISMISSED))).isEmpty())
    }

    @Test fun stoppedPaymentsAreNotSuggested() {
        val rows = listOf(tx("old", 50_000, date(2026, 3, 5)), tx("old", 50_000, date(2026, 4, 5)), tx("old", 50_000, date(2026, 5, 5)))
        assertTrue(detect(rows).isEmpty())
    }

    @Test fun ownAccountTransfersAreIgnored() {
        val rows = (5..7).map { tx("self", 500_000, date(2026, it, 1), type = TxnType.TRANSFER) }
        assertTrue(detect(rows).isEmpty())
    }
}
