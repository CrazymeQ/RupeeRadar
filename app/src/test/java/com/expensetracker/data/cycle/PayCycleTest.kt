package com.expensetracker.data.cycle

import com.expensetracker.data.cycle.SalaryDetector.Credit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class PayCycleTest {
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis
    private fun day(y: Int, m: Int, d: Int) = at(y, m, d, 0)

    @Test fun calendarMonthWhenStartIsFirst() {
        val c = PayCycle.of(at(2026, 12, 3), 1)
        assertEquals(day(2026, 12, 1), c.start); assertEquals(day(2027, 1, 1) - 1, c.end); assertEquals(31, c.lengthDays)
    }

    @Test fun startsOn28th() {
        assertEquals(day(2026, 11, 28), PayCycle.of(at(2026, 12, 3), 28).start)
        assertEquals(day(2026, 12, 28), PayCycle.of(at(2026, 12, 28), 28).start)
        val c = PayCycle.of(at(2026, 12, 3), 28)
        assertEquals(6, c.dayIndex(at(2026, 12, 3))); assertEquals(25, c.daysLeft(at(2026, 12, 3)))
    }

    @Test fun day31ClampsInShortMonths() {
        val c = PayCycle.of(at(2027, 3, 5), 31)            // Feb has 28 days in 2027
        assertEquals(day(2027, 2, 28), c.start); assertEquals(day(2027, 3, 31) - 1, c.end)
    }

    @Test fun previousCycles() {
        assertEquals(day(2026, 10, 28), PayCycle.previous(at(2026, 12, 3), 28).start)
        assertEquals(day(2026, 9, 28), PayCycle.previous(at(2026, 12, 3), 28, 2).start)
    }

    @Test fun salaryFromRealPattern() {
        val days = listOf(2026 to 6 to 30, 2026 to 7 to 30, 2026 to 8 to 30, 2026 to 9 to 30, 2026 to 10 to 31, 2026 to 11 to 28)
        val credits = days.map { (ym, d) -> Credit(if (d == 28) 11_400_000 else 12_500_000, at(ym.first, ym.second, d), false) } +
            Credit(3_100_000, at(2026, 6, 1), false) + Credit(11_750_000, at(2026, 7, 9), false)
        val s = SalaryDetector.detect(credits, at(2026, 12, 3))!!
        assertEquals(28, s.suggestedStartDay); assertEquals(12_500_000, s.typicalPaise); assertEquals(6, s.months)
    }

    @Test fun noSalaryWithoutThreeMonths() =
        assertNull(SalaryDetector.detect(listOf(Credit(5_000_00, at(2026, 11, 1), true), Credit(5_000_00, at(2026, 10, 1), true)), at(2026, 12, 3)))
}
