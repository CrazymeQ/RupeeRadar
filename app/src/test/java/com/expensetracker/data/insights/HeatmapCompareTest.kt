package com.expensetracker.data.insights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class HeatmapCompareTest {
    private fun day(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.timeInMillis

    @Test fun weeksStartOnMondayAndPad() {
        // Dec 2026: the 1st is a Tuesday.
        val weeks = Heatmap.build(day(2026, 12, 1), day(2026, 12, 31) + 86_399_999, mapOf(day(2026, 12, 3) to 500_00L))
        assertEquals(5, weeks.size); assertNull(weeks[0][0].dayStart); assertEquals(day(2026, 12, 1), weeks[0][1].dayStart)
        assertEquals(31, weeks.flatten().count { it.dayStart != null })
        assertEquals(500_00L, weeks[0][3].paise); assertEquals(1, weeks[0][3].level); assertEquals(0, weeks[0][2].level)
    }

    @Test fun quartileLevels() {
        val q = Heatmap.quartiles(listOf(100, 200, 300, 400, 500, 600, 700, 800, 900))
        assertEquals(listOf(300L, 500L, 700L), q)
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0L, 300L, 450L, 700L, 900L).map { Heatmap.level(it, q) })
    }

    @Test fun compareSortsByChange() {
        val rows = PeriodCompare.compare(mapOf(1L to 5_000_00L, 2L to 1_000_00L, null to 300_00L), mapOf(1L to 4_000_00L, 2L to 4_000_00L))
        assertEquals(listOf(2L, 1L, null), rows.map { it.categoryId })
        assertEquals(-75, rows[0].pct); assertEquals(25, rows[1].pct); assertNull(rows[2].pct)
    }
}
