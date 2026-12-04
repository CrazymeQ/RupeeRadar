package com.expensetracker.ui.charts

/**
 * Pure scaling for the Compose charts. Amounts stay Long paise; only the
 * final 0..1 fraction (a screen position, not money) is a Float.
 */
object ChartMath {

    /** Axis top: the smallest 1/2/2.5/5 × 10ⁿ rupees ≥ [maxPaise]. 0 → ₹100. */
    fun niceCeiling(maxPaise: Long): Long {
        if (maxPaise <= 0) return 100_00
        val rupees = (maxPaise + 99) / 100
        var pow = 1L
        while (pow * 10 <= rupees) pow *= 10
        for (step in longArrayOf(10, 20, 25, 50, 100)) {
            val v = pow * step / 10
            if (v >= rupees) return v * 100
        }
        return pow * 10 * 100
    }

    /** Evenly spaced axis labels from 0 to [top] inclusive. */
    fun ticks(top: Long, count: Int = 3): List<Long> = (0..count).map { top * it / count }

    /** Position of [value] on an axis 0..[top], clamped. */
    fun fraction(value: Long, top: Long): Float =
        if (top <= 0) 0f else (value.coerceIn(0, top).toDouble() / top).toFloat()

    data class Slice(val index: Int?, val value: Long)   // index = position in the input, null = "Other"

    /** Biggest [max] − 1 values keep their slice; the rest merge into one "Other" slice. Zeros dropped. */
    fun slices(values: List<Long>, max: Int = 6): List<Slice> {
        val sorted = values.withIndex().filter { it.value > 0 }.sortedByDescending { it.value }
        if (sorted.size <= max) return sorted.map { Slice(it.index, it.value) }
        val keep = sorted.take(max - 1).map { Slice(it.index, it.value) }
        return keep + Slice(null, sorted.drop(max - 1).sumOf { it.value })
    }

    /** Whole-number percent of [value] in [total] (truncated). */
    fun percent(value: Long, total: Long): Int = if (total <= 0) 0 else (value * 100 / total).toInt()

    /** Which of [count] evenly spaced points is nearest to x (0..width). */
    fun nearestIndex(x: Float, width: Float, count: Int): Int {
        if (count <= 1 || width <= 0f) return 0
        val step = width / (count - 1)
        return (x / step + 0.5f).toInt().coerceIn(0, count - 1)
    }

    /** Which slice angle (degrees clockwise from 12 o'clock) falls in. */
    fun sliceAt(angle: Float, values: List<Long>): Int? {
        val total = values.sum()
        if (total <= 0) return null
        val a = ((angle % 360f) + 360f) % 360f
        var acc = 0L
        values.forEachIndexed { i, v ->
            acc += v
            if (a < acc.toDouble() / total * 360.0) return i
        }
        return values.lastIndex
    }
}
