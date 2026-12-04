package com.expensetracker.ui

import com.expensetracker.ui.dashboard.RingMath
import com.expensetracker.ui.dashboard.RingMath.Hit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class RingMathTest {
    private fun step(distance: Float, velocity: Float = 0f, next: Boolean = true) =
        RingMath.swipeStep(distance, velocity, far = 100f, fast = 1000f, canGoNext = next)

    @Test fun `right is previous and left is next`() {
        assertEquals(-1, step(150f))
        assertEquals(1, step(-150f))
        assertEquals(-1, step(30f, 2000f))
        assertEquals(1, step(-30f, -2000f))
    }

    @Test fun `small, reversed or impossible drags do nothing`() {
        assertEquals(0, step(-40f))
        assertEquals(0, step(150f, -2000f))
        assertEquals(0, step(-150f, next = false))
        assertEquals(-1, step(150f, next = false))
    }

    @Test fun `arcs fill exactly 270 degrees and tiny ones stay touchable`() {
        val arcs = RingMath.arcs(listOf(1_000_000L, 500_000L, 100L, 50L))
        val end = arcs.last().let { it.start + it.sweep }
        assertEquals(RingMath.START + RingMath.SWEEP, end, 0.01f)
        assertTrue(arcs.all { it.sweep >= 7.99f })
        assertTrue(arcs[0].sweep > arcs[1].sweep)
        assertEquals(RingMath.SWEEP, RingMath.arcs(listOf(5L)).single().sweep, 0.01f)
        assertTrue(RingMath.arcs(emptyList()).isEmpty())
    }

    @Test fun `small categories merge into Other and uncategorised is its own slice`() {
        val cats = (1L..9L).map { it to (100L - it) }
        val slices = RingMath.slices(cats, uncategorised = 500L)
        assertEquals(7, slices.size)
        assertEquals(RingMath.KEY_UNCATEGORISED, slices.first().first)
        assertEquals(RingMath.KEY_OTHER, slices.last().first)
        assertEquals(cats.sumOf { it.second } + 500L, slices.sumOf { it.second })
        assertEquals(listOf(1L to 10L), RingMath.slices(listOf(1L to 10L, 2L to -5L), 0L))
    }

    @Test fun `taps find the segment under the finger`() {
        val arcs = RingMath.arcs(listOf(100L, 100L, 100L))
        fun tap(deg: Float, r: Float = 100f): Hit {
            val a = Math.toRadians(deg.toDouble())
            return RingMath.hit((r * cos(a)).toFloat(), (r * sin(a)).toFloat(), 100f, 20f, 10f, arcs)
        }
        assertEquals(Hit.Segment(0), tap(160f))
        assertEquals(Hit.Segment(1), tap(270f))   // top
        assertEquals(Hit.Segment(2), tap(20f))
        assertEquals(Hit.Nothing, tap(90f))       // the open bottom
        assertEquals(Hit.Centre, tap(270f, 20f))
        assertEquals(Hit.Nothing, tap(270f, 160f))
    }
}
