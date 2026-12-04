package com.expensetracker.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class HomePeriodTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0, 0) }.timeInMillis

    private val friday = at(2026, 12, 4, 15)

    @Test fun `previous day is the whole of yesterday`() {
        val r = HomePeriod(PeriodUnit.DAY, -1).range(friday, 1)
        assertEquals(at(2026, 12, 3) to at(2026, 12, 4) - 1, r)
    }

    @Test fun `weeks run Monday to Sunday`() {
        assertEquals(at(2026, 11, 30) to at(2026, 12, 7) - 1, HomePeriod(PeriodUnit.WEEK).range(friday, 1))
        assertEquals(at(2026, 11, 23) to at(2026, 11, 30) - 1, HomePeriod(PeriodUnit.WEEK, -1).range(friday, 1))
        // Sunday belongs to the week that began the previous Monday.
        assertEquals(at(2026, 11, 30), HomePeriod(PeriodUnit.WEEK).range(at(2026, 12, 6, 23), 1).first)
    }

    @Test fun `months follow the salary day`() {
        assertEquals(at(2026, 11, 1) to at(2026, 12, 1) - 1, HomePeriod(PeriodUnit.MONTH, -1).range(friday, 1))
        assertEquals(at(2026, 11, 25) to at(2026, 12, 25) - 1, HomePeriod(PeriodUnit.MONTH).range(friday, 25))
        assertEquals(at(2026, 10, 25), HomePeriod(PeriodUnit.MONTH, -1).range(friday, 25).first)
    }

    @Test fun `cannot move into the future`() {
        val now = HomePeriod(PeriodUnit.DAY)
        assertFalse(now.canGoNext)
        assertEquals(now, now.shift(+1))
        assertTrue(now.shift(-1).canGoNext)
        assertEquals(now, now.shift(-1).shift(+1))
    }

    @Test fun `labels are dates, with the year only when it differs`() {
        assertEquals("Thu, 3 Dec", HomePeriod(PeriodUnit.DAY, -1).label(friday, 1))
        assertEquals("30 Nov – 6 Dec", HomePeriod(PeriodUnit.WEEK).label(friday, 1))
        assertEquals("December 2026", HomePeriod(PeriodUnit.MONTH).label(friday, 1))
        assertEquals("25 Nov – 24 Dec", HomePeriod(PeriodUnit.MONTH).label(friday, 25))
        assertEquals("Wed, 31 Dec 2025", HomePeriod(PeriodUnit.DAY, -1).label(at(2026, 1, 1, 9), 1))
    }
}
