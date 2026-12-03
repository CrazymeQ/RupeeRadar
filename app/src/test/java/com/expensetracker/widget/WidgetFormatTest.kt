package com.expensetracker.widget

import com.expensetracker.widget.WidgetFormat.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetFormatTest {
    private val inr: (Long) -> String = { "₹${it / 100}" }

    @Test fun periodCycles() {
        assertEquals(Period.WEEK, WidgetFormat.next(Period.TODAY))
        assertEquals(Period.TODAY, WidgetFormat.next(Period.MONTH))
    }

    @Test fun captionCases() {
        assertEquals("This month ₹500", WidgetFormat.caption(null, 10, 500_00, null, inr))
        assertEquals("Today ₹40", WidgetFormat.caption(null, 10, 500_00, null, inr, Period.MONTH, 40_00))
        assertEquals("₹100/day safe · 10d left", WidgetFormat.caption(100_00, 10, 500_00, 1_500_00, inr))
        assertEquals("Over budget by ₹200", WidgetFormat.caption(0, 10, 1_700_00, 1_500_00, inr))
    }

    @Test fun percentAndAgo() {
        assertEquals(42, WidgetFormat.percentUsed(42_00, 100_00)); assertEquals(130, WidgetFormat.percentUsed(130, 100))
        assertEquals(0, WidgetFormat.percentUsed(5, 0))
        val now = 10L * 86_400_000
        assertEquals("just now", WidgetFormat.ago(now, now - 10_000)); assertEquals("5m ago", WidgetFormat.ago(now, now - 300_000))
        assertEquals("3h ago", WidgetFormat.ago(now, now - 3 * 3_600_000)); assertEquals("yesterday", WidgetFormat.ago(now, now - 30 * 3_600_000))
        assertEquals("4d ago", WidgetFormat.ago(now, now - 4 * 86_400_000))
    }

    @Test fun chipNamesAndOpenExtra() {
        assertEquals("Food", WidgetFormat.chipName("Food & Dining")); assertEquals("Groceries", WidgetFormat.chipName("Groceries"))
        assertEquals(12L, CashEntry.categoryOf("add_cash:12")); assertNull(CashEntry.categoryOf("add_cash")); assertNull(CashEntry.categoryOf(null))
    }

    @Test fun wholeRupees() {
        assertEquals("₹34,136", WidgetFormat.rupees(3_413_580)); assertEquals("₹1,00,000", WidgetFormat.rupees(1_00_000_00))
        assertEquals("₹0", WidgetFormat.rupees(49))
    }
}
