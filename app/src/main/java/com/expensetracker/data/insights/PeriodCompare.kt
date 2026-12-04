package com.expensetracker.data.insights

/** Two periods side by side, per category (spec Phase 6). Pure; paise only. */
object PeriodCompare {

    data class Row(val categoryId: Long?, val aPaise: Long, val bPaise: Long) {
        val deltaPaise: Long get() = aPaise - bPaise
        /** Whole percent change from B to A; null when B is 0. */
        val pct: Int? get() = if (bPaise <= 0) null else ((aPaise - bPaise) * 100 / bPaise).toInt()
    }

    /** A = the period of interest (e.g. this month), B = the one compared with. Biggest changes first. */
    fun compare(a: Map<Long?, Long>, b: Map<Long?, Long>): List<Row> =
        (a.keys + b.keys).map { Row(it, a[it] ?: 0L, b[it] ?: 0L) }
            .filter { it.aPaise != 0L || it.bPaise != 0L }
            .sortedByDescending { kotlin.math.abs(it.deltaPaise) }
}
