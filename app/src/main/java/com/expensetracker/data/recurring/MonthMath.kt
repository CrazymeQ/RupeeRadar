package com.expensetracker.data.recurring

import java.util.Calendar

/** Small calendar helpers shared by the recurring logic. Local time zone. */
internal object MonthMath {
    const val DAY = 24 * 60 * 60 * 1000L

    /** Months since year 0, so consecutive months differ by 1. */
    fun monthIndex(t: Long): Int = Calendar.getInstance().apply { timeInMillis = t }
        .let { it.get(Calendar.YEAR) * 12 + it.get(Calendar.MONTH) }

    fun dayOfMonth(t: Long): Int = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.DAY_OF_MONTH)

    fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Start of [day] (clamped to the month's length) in the month [monthOffset] from [t]'s month. */
    fun dayInMonth(t: Long, day: Int, monthOffset: Int = 0): Long = Calendar.getInstance().apply {
        timeInMillis = startOfDay(t); set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, monthOffset)
        set(Calendar.DAY_OF_MONTH, day.coerceIn(1, getActualMaximum(Calendar.DAY_OF_MONTH)))
    }.timeInMillis

    /** Distance between two days of the month, wrapping around month ends (30 and 2 are 3 apart). */
    fun dayDistance(a: Int, b: Int): Int { val d = kotlin.math.abs(a - b); return minOf(d, 31 - d) }

    fun daysBetween(fromDayStart: Long, toDayStart: Long): Int =
        Math.round((toDayStart - fromDayStart).toDouble() / DAY).toInt()
}
