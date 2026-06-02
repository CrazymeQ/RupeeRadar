package com.expensetracker.ui.util

import java.util.Calendar

/**
 * Represents the start and end epoch-millisecond timestamps for a calendar month.
 * Used by all screens that need to scope queries to a single month.
 */
data class MonthRange(val start: Long, val end: Long) {

    val label: String
        get() {
            val cal = Calendar.getInstance().apply { timeInMillis = start }
            val months = arrayOf("Jan","Feb","Mar","Apr","May","Jun",
                                 "Jul","Aug","Sep","Oct","Nov","Dec")
            return "${months[cal.get(Calendar.MONTH)]} ${cal.get(Calendar.YEAR)}"
        }

    companion object {
        /** Returns [MonthRange] for the month that contains [referenceMs]. */
        fun of(referenceMs: Long = System.currentTimeMillis()): MonthRange {
            val cal = Calendar.getInstance().apply { timeInMillis = referenceMs }
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val start = cal.timeInMillis
            cal.add(Calendar.MONTH, 1)
            val end = cal.timeInMillis - 1
            return MonthRange(start, end)
        }

        /** Move one month earlier or later. */
        fun MonthRange.shift(months: Int): MonthRange {
            val cal = Calendar.getInstance().apply { timeInMillis = start }
            cal.add(Calendar.MONTH, months)
            return of(cal.timeInMillis)
        }
    }
}
