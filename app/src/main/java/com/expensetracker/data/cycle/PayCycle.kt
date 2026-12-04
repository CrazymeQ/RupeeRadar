package com.expensetracker.data.cycle

import java.util.Calendar

/**
 * The user's month (spec Phase 6): starts on [startDay] of each month
 * (clamped to the month's length, so 31 means the last day in short months).
 * startDay 1 = calendar month. Pure.
 */
data class PayCycle(val start: Long, val end: Long) {

    val lengthDays: Int get() = days(start, end + 1)

    /** Day number within the cycle, 1-based, for [now] inside it. */
    fun dayIndex(now: Long): Int = (days(start, startOfDay(now)) + 1).coerceIn(1, lengthDays)

    /** Days left including today. */
    fun daysLeft(now: Long): Int = (lengthDays - dayIndex(now) + 1).coerceAtLeast(1)

    companion object {
        fun of(now: Long, startDay: Int): PayCycle {
            val day = startDay.coerceIn(1, 31)
            val thisMonth = startIn(now, day, 0)
            val start = if (startOfDay(now) >= thisMonth) thisMonth else startIn(now, day, -1)
            val next = startIn(start, day, 1)
            return PayCycle(start, next - 1)
        }

        /** The cycle [n] cycles before the one containing [now] (n = 1: previous). */
        fun previous(now: Long, startDay: Int, n: Int = 1): PayCycle {
            var c = of(now, startDay)
            repeat(n) { c = of(c.start - 1, startDay) }
            return c
        }

        private fun startIn(ref: Long, day: Int, monthOffset: Int): Long = Calendar.getInstance().apply {
            timeInMillis = ref; set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, monthOffset)
            set(Calendar.DAY_OF_MONTH, minOf(day, getActualMaximum(Calendar.DAY_OF_MONTH)))
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun startOfDay(t: Long): Long = Calendar.getInstance().apply {
            timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        /** Whole calendar days between two day starts (DST-safe rounding). */
        fun days(fromDayStart: Long, toDayStart: Long): Int = Math.round((toDayStart - fromDayStart) / 86_400_000.0).toInt()
    }
}
