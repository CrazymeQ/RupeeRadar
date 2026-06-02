package com.expensetracker.ui.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {

    private val inrFormatter: NumberFormat = NumberFormat.getCurrencyInstance(Locale("en", "IN"))

    /** Format as "₹1,23,456" (Indian number format, no decimal for whole numbers). */
    fun formatInr(amount: Double): String {
        return if (amount % 1.0 == 0.0) {
            inrFormatter.format(amount).replace(".00", "")
        } else {
            inrFormatter.format(amount)
        }
    }

    /** Format as "₹1.2K", "₹45.6K", "₹1.2L" for compact display on charts. */
    fun formatInrCompact(amount: Double): String = when {
        amount >= 100_000 -> "₹${"%.1f".format(amount / 100_000)}L"
        amount >= 1_000   -> "₹${"%.1f".format(amount / 1_000)}K"
        else              -> "₹${amount.toInt()}"
    }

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
    fun formatDayHeader(epochMs: Long): String = dayDateFmt.format(Date(epochMs))

    /** "3 Nov 2023, 4:30 PM" */
    fun formatFullDate(epochMs: Long): String = fullDateFmt.format(Date(epochMs))

    /** "2023-11-03" — same key used in SQL strftime */
    fun toDayKey(epochMs: Long): String = dayKeyFmt.format(Date(epochMs))
}
