package com.expensetracker.data.insights

import java.util.Calendar

/** Calendar heatmap of daily spend (spec Phase 6). Pure; paise only. */
object Heatmap {

    /** [dayStart] null = padding before the first day / after the last. Level 0 = no spend, 1–4 = quartiles. */
    data class Cell(val dayStart: Long?, val paise: Long, val level: Int)

    /** Weeks (Mon–Sun rows) covering [start]..[end]; [daily] maps a day start to its spend. */
    fun build(start: Long, end: Long, daily: Map<Long, Long>): List<List<Cell>> {
        val days = mutableListOf<Long>()
        val cal = Calendar.getInstance().apply { timeInMillis = start }
        while (cal.timeInMillis <= end) { days += cal.timeInMillis; cal.add(Calendar.DAY_OF_YEAR, 1) }
        val thresholds = quartiles(days.mapNotNull { daily[it]?.takeIf { v -> v > 0 } })
        val cells = days.map { d -> val v = daily[d] ?: 0L; Cell(d, v, level(v, thresholds)) }
        val lead = (Calendar.getInstance().apply { timeInMillis = start }.get(Calendar.DAY_OF_WEEK) + 5) % 7  // Monday = 0
        val padded = List(lead) { Cell(null, 0, 0) } + cells
        return padded.chunked(7).map { it + List(7 - it.size) { Cell(null, 0, 0) } }
    }

    /** Upper bounds of levels 1–3 (25th / 50th / 75th percentile of spending days). */
    fun quartiles(values: List<Long>): List<Long> {
        if (values.isEmpty()) return emptyList()
        val s = values.sorted()
        return listOf(25, 50, 75).map { p -> s[((s.size - 1) * p) / 100] }
    }

    fun level(v: Long, q: List<Long>): Int = when {
        v <= 0 || q.isEmpty() -> 0
        v <= q[0] -> 1
        v <= q[1] -> 2
        v <= q[2] -> 3
        else -> 4
    }
}
