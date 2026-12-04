package com.expensetracker.data.organize

import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.LedgerDirection
import com.expensetracker.data.db.LedgerEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OrganizeTest {
    private fun cat(id: Long, name: String, parent: Long? = null) = CategoryEntity(id, name, "#000", "other", false, parent)
    private val cats = listOf(cat(1, "Food"), cat(2, "Swiggy", 1), cat(3, "Zomato", 1), cat(4, "Fuel"))

    @Test fun rollUpAndDrillDown() {
        val totals = mapOf<Long?, Long>(1L to 100, 2L to 300, 3L to 200, 4L to 50, null to 7)
        val p = CategoryTree.parentMap(cats)
        assertEquals(mapOf<Long?, Long>(1L to 600, 4L to 50, null to 7), CategoryTree.rollUp(totals, p))
        assertEquals(listOf(2L to 300L, 3L to 200L, 1L to 100L), CategoryTree.drillDown(1, totals, p))
    }

    @Test fun moveRules() {
        assertNull(CategoryTree.moveError(4, 1, cats))
        assertNotNull(CategoryTree.moveError(4, 2, cats))         // under a child
        assertNotNull(CategoryTree.moveError(1, 4, cats))         // has children
        assertNotNull(CategoryTree.moveError(4, 4, cats))
        assertNull(CategoryTree.moveError(2, null, cats))
        assertEquals("Food › Swiggy", CategoryTree.displayName(cats[1], cats))
        assertEquals(listOf("Food", "Swiggy", "Zomato", "Fuel"), CategoryTree.ordered(cats).map { it.name })
    }

    @Test fun tagTotals() {
        val t = TagTotals.compute(listOf(Triple("goa,trip", 1_000L, 1L), Triple("#Goa", 500L, 3L), Triple(null, 9L, 2L), Triple("trip", 100L, 2L)))
        assertEquals(listOf("goa" to 1_500L, "trip" to 1_100L), t.map { it.name.lowercase() to it.totalPaise })
        assertEquals(2, t[0].count); assertEquals(3L, t[0].lastAt)
    }

    @Test fun ledgerAndGoals() {
        fun e(p: String, d: LedgerDirection, a: Long, settled: Long? = null) = LedgerEntryEntity(person = p, direction = d, amountPaise = a, occurredAt = 1, settledAt = settled)
        val list = listOf(e("Rahul", LedgerDirection.LENT, 500_00), e("rahul ", LedgerDirection.BORROWED, 200_00),
            e("Rahul", LedgerDirection.LENT, 900_00, settled = 5), e("Asha", LedgerDirection.BORROWED, 1_000_00))
        val people = LedgerMath.people(list)
        assertEquals(listOf("Asha" to -1_000_00L, "Rahul" to 300_00L), people.map { it.name to it.netPaise })
        assertEquals(500_00L to 1_200_00L, LedgerMath.totals(list))
        assertEquals(40, GoalMath.percent(GoalMath.saved(listOf(1_000_00, 200_000)), 7_500_00))
        assertEquals(100, GoalMath.percent(10, 5)); assertEquals(0L, GoalMath.remaining(10, 5))
    }
}
