package com.expensetracker.ui.dashboard

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Geometry and gesture rules for Home's spend ring. Pure; angles are degrees, clockwise from 3 o'clock. */
object RingMath {
    const val START = 135f
    const val SWEEP = 270f
    const val GAP = 1.5f
    private const val MIN_ARC = 8f

    const val KEY_UNCATEGORISED = -1L
    const val KEY_OTHER = -2L

    data class Arc(val start: Float, val sweep: Float)

    /**
     * One entry per ring segment, biggest first. Past [max] entries the smallest
     * are merged into [KEY_OTHER] so every segment stays big enough to touch.
     */
    fun slices(byCategory: List<Pair<Long, Long>>, uncategorised: Long, max: Int = 7): List<Pair<Long, Long>> {
        val all = (byCategory + (KEY_UNCATEGORISED to uncategorised)).filter { it.second > 0 }.sortedByDescending { it.second }
        if (all.size <= max) return all
        return all.take(max - 1) + (KEY_OTHER to all.drop(max - 1).sumOf { it.second })
    }

    /** Lays [values] (paise) along the ring, giving tiny ones a minimum visible length. */
    fun arcs(values: List<Long>): List<Arc> {
        if (values.isEmpty()) return emptyList()
        val room = SWEEP - GAP * (values.size - 1)
        val min = minOf(MIN_ARC, room / values.size)
        val small = BooleanArray(values.size)
        var sweeps: List<Float>
        while (true) {
            val rest = values.indices.filter { !small[it] }.sumOf { values[it] }
            val free = room - min * small.count { it }
            sweeps = values.indices.map { if (small[it]) min else (values[it].toDouble() / rest * free).toFloat() }
            val tooSmall = values.indices.filter { !small[it] && sweeps[it] < min }
            if (tooSmall.isEmpty()) break
            tooSmall.forEach { small[it] = true }
        }
        var at = START
        return sweeps.map { s -> Arc(at, s).also { at += s + GAP } }
    }

    sealed interface Hit {
        data class Segment(val index: Int) : Hit
        object Centre : Hit
        object Nothing : Hit
    }

    /** What a tap at ([dx], [dy]) from the ring's centre landed on. [slack] widens the ring for fingers. */
    fun hit(dx: Float, dy: Float, radius: Float, stroke: Float, slack: Float, arcs: List<Arc>): Hit {
        val distance = hypot(dx, dy)
        if (distance < radius - stroke / 2 - slack) return Hit.Centre
        if (distance > radius + stroke / 2 + slack) return Hit.Nothing
        val angle = ((Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() - START) % 360f + 360f) % 360f
        val i = arcs.indexOfFirst { angle >= it.start - START - GAP / 2 && angle <= it.start - START + it.sweep + GAP / 2 }
        return if (i >= 0) Hit.Segment(i) else Hit.Nothing
    }

    /**
     * Periods to move after a horizontal drag of [distance] released at [velocity]:
     * right = -1 (previous, like ‹), left = +1 (next, like ›, if there is one), else 0.
     * Only this drag counts, never where a running animation happens to be.
     */
    fun swipeStep(distance: Float, velocity: Float, far: Float, fast: Float, canGoNext: Boolean): Int {
        val flung = abs(velocity) >= fast
        val direction = when {
            flung && velocity * distance >= 0 -> if (velocity > 0) -1 else 1
            !flung && abs(distance) >= far -> if (distance > 0) -1 else 1
            else -> 0
        }
        return if (direction == 1 && !canGoNext) 0 else direction
    }
}
