package com.expensetracker.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class SafeToSpendTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m, d, h, 0) }.timeInMillis

    @Test fun daysLeftIncludesToday() {
        val end = at(2026, Calendar.DECEMBER, 31, 23)
        assertEquals(29, SafeToSpend.daysLeft(at(2026, Calendar.DECEMBER, 3), end))
        assertEquals(1, SafeToSpend.daysLeft(at(2026, Calendar.DECEMBER, 31), end))
    }

    @Test fun perDay() {
        assertEquals(1_000_00L, SafeToSpend.perDay(30_000_00, 20_000_00, 10))
        assertEquals(0L, SafeToSpend.perDay(10_000_00, 12_000_00, 5))        // over budget
        assertEquals(33_33L, SafeToSpend.perDay(1_00_00, 0, 3))               // rounds down
        assertNull(SafeToSpend.perDay(null, 5_00, 3)); assertNull(SafeToSpend.perDay(0, 5_00, 3))
    }
}
