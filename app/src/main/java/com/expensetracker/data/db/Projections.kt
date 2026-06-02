package com.expensetracker.data.db

import androidx.room.ColumnInfo

/**
 * Lightweight query projections used by Analytics and Budget screens.
 * Not @Entity — these are read-only result types for aggregate queries.
 */

/** Total spend grouped by category for a date window (Analytics pie, budget bars). */
data class CategorySum(
    @ColumnInfo(name = "category_id") val categoryId: Long?,
    val total: Double
)

/** Total spend grouped by calendar day (Analytics trend chart). */
data class DailySpend(
    /** ISO date string "YYYY-MM-DD" produced by strftime in SQL. */
    val day: String,
    val total: Double
)

/** Total spend grouped by ISO week "YYYY-WW" (for surge detection). */
data class WeeklySpend(
    val week: String,
    val total: Double
)

/** Category + week pair for per-category surge computation. */
data class CategoryWeekSpend(
    @ColumnInfo(name = "category_id") val categoryId: Long?,
    val week: String,
    val total: Double
)
