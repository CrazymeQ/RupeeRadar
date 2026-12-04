package com.expensetracker.ui.util

import com.expensetracker.data.cycle.PayCycle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class PeriodUnit(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month") }

/**
 * The period Home is showing: a unit and how many units back from now
 * (0 = current, -1 = previous). Never in the future. Pure.
 */
data class HomePeriod(val unit: PeriodUnit = PeriodUnit.MONTH, val offset: Int = 0) {

    val canGoNext: Boolean get() = offset < 0

    /** [delta] = -1 for the previous period, +1 for the next. */
    fun shift(delta: Int): HomePeriod = copy(offset = (offset + delta).coerceAtMost(0))

    /** Inclusive start and end in epoch millis. Weeks start Monday; months on [monthStartDay]. */
    fun range(now: Long, monthStartDay: Int): Pair<Long, Long> {
        if (unit == PeriodUnit.MONTH) {
            return PayCycle.previous(now, monthStartDay, -offset).let { it.start to it.end }
        }
        val cal = Calendar.getInstance().apply { timeInMillis = PayCycle.startOfDay(now) }
        val days = if (unit == PeriodUnit.WEEK) 7 else 1
        if (unit == PeriodUnit.WEEK) cal.add(Calendar.DAY_OF_YEAR, -((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7))
        cal.add(Calendar.DAY_OF_YEAR, offset * days)
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, days)
        return start to cal.timeInMillis - 1
    }

    /** Dates, e.g. "Fri, 4 Dec", "30 Nov – 6 Dec", "December 2026". */
    fun label(now: Long, monthStartDay: Int): String {
        val (start, end) = range(now, monthStartDay)
        fun year(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.YEAR)
        fun fmt(pattern: String, t: Long) = SimpleDateFormat(pattern, Locale.ENGLISH).format(Date(t))
        val suffix = if (year(end) != year(now)) " yyyy" else ""
        return when {
            unit == PeriodUnit.DAY -> fmt("EEE, d MMM$suffix", start)
            unit == PeriodUnit.MONTH && monthStartDay == 1 -> fmt("MMMM yyyy", start)
            else -> "${fmt("d MMM", start)} – ${fmt("d MMM$suffix", end)}"
        }
    }
}
