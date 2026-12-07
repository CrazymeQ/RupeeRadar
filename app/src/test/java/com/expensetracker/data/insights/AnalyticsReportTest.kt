package com.expensetracker.data.insights

import com.expensetracker.data.db.SpendView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class AnalyticsReportTest {

    private fun at(month: Int, day: Int, year: Int = 2026) = Calendar.getInstance().apply {
        clear(); set(year, month - 1, day, 12, 0)
    }.timeInMillis

    private fun row(id: Long, month: Int, day: Int, paise: Long, cat: Long? = null, kind: String = SpendView.KIND_SPEND) =
        SpendView(id, at(month, day), cat, null, null, kind, paise)

    private val now = at(12, 10)
    private val rows = listOf(
        row(1, 12, 2, 1_000, cat = 11),
        row(2, 12, 9, 500, cat = 1),
        row(3, 11, 3, 400, cat = 1),
        row(4, 11, 25, 2_000, cat = 2),
        row(5, 12, 1, 9_000, kind = SpendView.KIND_INCOME),
    )

    private fun report(offset: Int = 0) = AnalyticsReport.build(
        ReportWindow.of(ReportUnit.MONTH, offset, now, 1), rows, now,
        parentOf = mapOf(11L to 1L),
        merchantOf = mapOf(1L to "Swiggy", 2L to "swiggy ", 4L to "Landlord"),
        billIds = setOf(1L),
    )

    @Test fun `compares with the previous month up to the same day`() {
        val r = report()
        assertEquals(1_500L, r.spend)
        assertEquals(400L, r.previousSpend)
        assertEquals(9_000L, r.income)
        assertEquals(1_000L, r.bills)
    }

    @Test fun `forecast adds what the previous month spent after this day`() {
        assertEquals(3_500L, report().forecast)
        assertNull(report(offset = -1).forecast)
    }

    @Test fun `running total stops today and the previous line covers its whole month`() {
        val r = report()
        assertEquals(10, r.running.size)
        assertEquals(1_500L, r.running.last())
        assertEquals(30, r.previousRunning.size)
        assertEquals(2_400L, r.previousRunning.last())
    }

    @Test fun `sub categories roll up and merchants ignore case`() {
        val r = report()
        assertEquals(listOf(CategoryLine(1, 1_500, 400)), r.categories)
        assertEquals(1, r.merchants.size)
        assertEquals(setOf(1L, 2L), r.merchants.single().rowIds)
    }

    @Test fun `trend has six months, a year view has twelve`() {
        assertEquals(6, report().trend.size)
        assertEquals(2_400L, report().trend[4].spend)
        val year = ReportWindow.of(ReportUnit.YEAR, 0, now, 1)
        assertEquals(12, year.current.size)
        assertEquals(12, year.previous.size)
        assertEquals(year.current.first().start - 1, year.previous.last().end)
    }
}
