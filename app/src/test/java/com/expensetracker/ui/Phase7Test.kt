package com.expensetracker.ui

import com.expensetracker.money.Money
import com.expensetracker.ui.charts.ChartMath
import com.expensetracker.ui.common.A11yText
import com.expensetracker.ui.common.AvatarMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase7Test {

    @Test fun niceCeilingRoundsUpToFriendlySteps() {
        assertEquals(100_00L, ChartMath.niceCeiling(0))
        assertEquals(100_00L, ChartMath.niceCeiling(87_00))
        assertEquals(2_000_00L, ChartMath.niceCeiling(1_234_00))
        assertEquals(2_500_00L, ChartMath.niceCeiling(2_100_00))
        assertEquals(25_000_00L, ChartMath.niceCeiling(21_964_00))      // the big 2 Dec day
        assertEquals(10_000_00L, ChartMath.niceCeiling(10_000_00))      // exact stays
        assertEquals(2_00_000_00L, ChartMath.niceCeiling(12_500_000))
    }

    @Test fun ticksAndFractions() {
        assertEquals(listOf(0L, 1_000_00L, 2_000_00L, 3_000_00L), ChartMath.ticks(3_000_00))
        assertEquals(0.5f, ChartMath.fraction(500, 1000), 0.0001f)
        assertEquals(1f, ChartMath.fraction(5000, 1000), 0.0001f)
        assertEquals(0f, ChartMath.fraction(-5, 1000), 0.0001f)
        assertEquals(0f, ChartMath.fraction(5, 0), 0.0001f)
    }

    @Test fun slicesKeepBiggestAndMergeTheRest() {
        val s = ChartMath.slices(listOf(10, 0, 50, 5, 30, 1, 2, 3), max = 4)
        assertEquals(listOf(2, 4, 0), s.take(3).map { it.index })
        assertNull(s[3].index); assertEquals(11L, s[3].value)            // 5+3+2+1, zero dropped
        assertEquals(2, ChartMath.slices(listOf(7, 3)).size)
    }

    @Test fun tapHitTesting() {
        assertEquals(0, ChartMath.nearestIndex(0f, 300f, 4))
        assertEquals(1, ChartMath.nearestIndex(120f, 300f, 4))           // step 100
        assertEquals(3, ChartMath.nearestIndex(999f, 300f, 4))
        assertEquals(0, ChartMath.sliceAt(10f, listOf(1, 1, 2)))          // 0..90°
        assertEquals(1, ChartMath.sliceAt(100f, listOf(1, 1, 2)))
        assertEquals(2, ChartMath.sliceAt(-10f, listOf(1, 1, 2)))         // = 350°
        assertNull(ChartMath.sliceAt(10f, listOf(0, 0)))
        assertEquals(33, ChartMath.percent(1, 3))
    }

    @Test fun avatarInitialsAndStableColour() {
        assertEquals("SW", AvatarMath.initials("Swiggy"))
        assertEquals("BB", AvatarMath.initials("big bazaar"))
        assertEquals("7E", AvatarMath.initials("₹ 7-Eleven"))
        assertEquals("?", AvatarMath.initials(null))
        assertEquals("?", AvatarMath.initials("  -- "))
        val a = AvatarMath.colorIndex("swiggy", 10)
        assertEquals(a, AvatarMath.colorIndex("SWIGGY", 10))
        assertTrue(a in 0..9)
        // Spread: 50 keys shouldn't all land in one or two slots.
        assertTrue((1..50).map { AvatarMath.colorIndex("merchant$it", 10) }.toSet().size >= 6)
    }

    @Test fun lakhFormat() {
        assertEquals("₹1.25L", Money.formatLakh(12_500_000))
        assertEquals("₹2L", Money.formatLakh(2_00_000_00))
        assertEquals("₹1.5L", Money.formatLakh(1_50_000_00))
        assertEquals("₹45,600", Money.formatLakh(45_600_00))
        assertEquals("₹3.4Cr", Money.formatLakh(3_40_00_000_00))
        assertEquals("-₹1.08L", Money.formatLakh(-1_08_000_00))
        assertEquals("₹1", Money.formatLakh(50))                         // rounds half up to whole rupees
    }

    @Test fun rowSpeech() {
        assertEquals("Swiggy, spent ₹450, Food Delivery, 1:05 PM",
            A11yText.row("Swiggy", true, "₹450", "Food Delivery", "1:05 PM"))
        assertEquals("Unknown merchant, received ₹5,817, Refunds, 9:00 AM, refund, excluded from stats",
            A11yText.row(" ", false, "₹5,817", "Refunds", "9:00 AM", "Refund", "excluded from stats"))
    }
}
