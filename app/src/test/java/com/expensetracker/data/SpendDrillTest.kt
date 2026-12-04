package com.expensetracker.data

import com.expensetracker.data.db.SpendView
import com.expensetracker.data.filter.SpendDrill
import org.junit.Assert.assertEquals
import org.junit.Test

class SpendDrillTest {
    private fun row(id: Long, at: Long, cat: Long?, paise: Long = 100, kind: String = SpendView.KIND_SPEND) =
        SpendView(id, at, cat, null, null, kind, paise)

    private val rows = listOf(
        row(1, 10, 1), row(2, 20, 11), row(3, 30, 2), row(4, 40, null),
        row(5, 50, 1, -40), row(6, 20, 1, kind = SpendView.KIND_INCOME), row(7, 500, 1),
    )
    private val parents = mapOf(1L to null, 11L to 1L, 2L to null)

    private fun ids(categories: Set<Long>?) = SpendDrill(0, 100, "t", categories).rows(rows, parents).map { it.id }

    @Test fun `a category includes its sub-categories and refunds, within the period only`() {
        assertEquals(listOf(1L, 2L, 5L), ids(setOf(1L)))
    }

    @Test fun `uncategorised and grouped selections`() {
        assertEquals(listOf(4L), ids(setOf(SpendDrill.UNCATEGORISED)))
        assertEquals(listOf(3L, 4L), ids(setOf(2L, SpendDrill.UNCATEGORISED)))
    }

    @Test fun `no category means all spend, never income`() {
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(null))
    }
}
