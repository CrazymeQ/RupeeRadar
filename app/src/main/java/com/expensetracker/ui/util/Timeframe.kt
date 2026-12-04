package com.expensetracker.ui.util

import java.text.SimpleDateFormat
import java.util.*

/**
 * Represents a named time window that can be converted to an epoch-millis range.
 * Used by Dashboard, Transactions, and Analytics screens.
 */
sealed class Timeframe {
    object Today      : Timeframe()
    object Yesterday  : Timeframe()
    object ThisWeek   : Timeframe()
    object ThisMonth  : Timeframe()
    object ThisYear   : Timeframe()
    data class Custom(val startMs: Long, val endMs: Long) : Timeframe()

    /** Returns the (inclusive-start, inclusive-end) epoch-millis range. */
    fun toRange(): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        return when (this) {
            is Today -> {
                cal.startOfDay(); val from = cal.timeInMillis
                cal.endOfDay();   from to cal.timeInMillis
            }
            is Yesterday -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                cal.startOfDay(); val from = cal.timeInMillis
                cal.endOfDay();   from to cal.timeInMillis
            }
            is ThisWeek -> {
                // Week starts Monday
                val dow = cal.get(Calendar.DAY_OF_WEEK)
                val offset = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
                cal.add(Calendar.DAY_OF_YEAR, -offset)
                cal.startOfDay(); val from = cal.timeInMillis
                Calendar.getInstance().apply { endOfDay() }.let { from to it.timeInMillis }
            }
            // The user's month (starts on their salary day; 1 = calendar month).
            is ThisMonth -> com.expensetracker.data.cycle.MonthCycle.current().let { it.start to it.end }
            is ThisYear -> {
                cal.set(Calendar.MONTH, Calendar.JANUARY)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.startOfDay(); val from = cal.timeInMillis
                Calendar.getInstance().apply { endOfDay() }.let { from to it.timeInMillis }
            }
            is Custom -> startMs to endMs
        }
    }

    val label: String get() = when (this) {
        is Today      -> "Today"
        is Yesterday  -> "Yesterday"
        is ThisWeek   -> "This Week"
        is ThisMonth  -> "This Month"
        is ThisYear   -> "This Year"
        is Custom     -> {
            val sdf = SimpleDateFormat("d MMM", Locale.getDefault())
            "${sdf.format(Date(startMs))} – ${sdf.format(Date(endMs))}"
        }
    }

    companion object {
        /** All non-custom entries for display in chip rows. */
        val presets: List<Timeframe> get() = listOf(Today, Yesterday, ThisWeek, ThisMonth, ThisYear)
    }
}

private fun Calendar.startOfDay() {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0);      set(Calendar.MILLISECOND, 0)
}

private fun Calendar.endOfDay() {
    set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
    set(Calendar.SECOND, 59);       set(Calendar.MILLISECOND, 999)
}
