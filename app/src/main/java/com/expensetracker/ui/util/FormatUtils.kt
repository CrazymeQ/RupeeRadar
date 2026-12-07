package com.expensetracker.ui.util

import com.expensetracker.money.Money
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {

    /** Format paise as "₹1,23,456" / "₹1,23,456.78" (Indian grouping). */
    fun formatInr(paise: Long): String = Money.format(paise)

    /** Compact "₹950", "₹1.2K", "₹1.2L" for charts and small cards. */
    fun formatInrCompact(paise: Long): String = Money.formatCompact(paise)

    private val dayDateFmt   = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
    private val fullDateFmt  = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault())
    private val timeFmt      = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val shortDateFmt = SimpleDateFormat("d MMM", Locale.getDefault())
    private val dayKeyFmt    = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    /** "4:30 PM" */
    fun formatTime(epochMs: Long): String = timeFmt.format(Date(epochMs))

    /** "3 Nov" — for compact date ranges */
    fun formatShortDate(epochMs: Long): String = shortDateFmt.format(Date(epochMs))

    /** "Mon, 3 Nov" */
    fun formatDayHeader(epochMs: Long): String {
        // Search spans years, so older days carry theirs.
        val year = java.util.Calendar.getInstance().apply { timeInMillis = epochMs }.get(java.util.Calendar.YEAR)
        val suffix = if (year != java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) " $year" else ""
        return dayDateFmt.format(Date(epochMs)) + suffix
    }

    /** "3 Nov 2023, 4:30 PM" */
    fun formatFullDate(epochMs: Long): String = fullDateFmt.format(Date(epochMs))

    /** "2023-11-03" — same key used in SQL strftime */
    fun toDayKey(epochMs: Long): String = dayKeyFmt.format(Date(epochMs))
}
