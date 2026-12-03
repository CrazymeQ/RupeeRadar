package com.expensetracker.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class StatementParserTest {

    private fun day(y: Int, m: Int, d: Int) = Calendar.getInstance().apply {
        clear(); set(y, m - 1, d, 0, 0, 0)
    }.timeInMillis

    @Test fun iciciStatementSent() {
        val s = StatementParser.parse(
            "ICICI Bank Credit Card XX8800 Statement is sent to ab*****cd@example.com. " +
            "Total of Rs 7,315.40 or minimum of Rs 420.00 is due by 21-JUN-26."
        )
        assertNotNull(s)
        assertEquals("8800", s!!.cardTail)
        assertEquals(731_540L, s.totalDuePaise)
        assertEquals(42_000L, s.minDuePaise)
        assertEquals(day(2026, 6, 21), s.dueDate)
    }

    @Test fun hdfcStatementGenerated() {
        val s = StatementParser.parse(
            "Your HDFC Bank Credit Card XX3344 statement has been generated. Total amount due: Rs.12,500.00, " +
            "Minimum amount due: Rs.630.00. Due date: 05/08/2026."
        )
        assertNotNull(s)
        assertEquals("3344", s!!.cardTail)
        assertEquals(1_250_000L, s.totalDuePaise)
        assertEquals(63_000L, s.minDuePaise)
        assertEquals(day(2026, 8, 5), s.dueDate)
    }

    @Test fun ordinaryCardSpendIsNotAStatement() =
        assertNull(StatementParser.parse("INR 2,496.00 spent using ICICI Bank Card XX8800 on 28-Jun-26 on AMAZON. Avl Limit: INR 1,20,000.00"))

    @Test fun paymentReceivedIsNotAStatement() =
        assertNull(StatementParser.parse("Payment of Rs 7,315.40 has been received on your ICICI Bank Credit Card XX8800 on 13-JUN-26."))
}
