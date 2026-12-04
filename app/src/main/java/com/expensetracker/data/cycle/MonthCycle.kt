package com.expensetracker.data.cycle

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The user's chosen month start ("usual salary day", Settings). Every
 * "this month" view reads [current] (via Timeframe.ThisMonth) and screens
 * combine [startDay] so they refresh when it changes. 1 = calendar month.
 */
object MonthCycle {
    private const val PREFS = "month_cycle"
    private const val KEY_DAY = "start_day"
    private const val KEY_OFFER_DISMISSED = "salary_offer_dismissed"

    private val _startDay = MutableStateFlow(1)
    val startDay: StateFlow<Int> = _startDay

    fun init(context: Context) { _startDay.value = prefs(context).getInt(KEY_DAY, 1).coerceIn(1, 31) }

    fun set(context: Context, day: Int) {
        val d = day.coerceIn(1, 31)
        prefs(context).edit().putInt(KEY_DAY, d).putBoolean(KEY_OFFER_DISMISSED, true).apply()
        _startDay.value = d
    }

    /** Tests only: changes the in-memory value without touching the app's prefs. */
    @androidx.annotation.VisibleForTesting
    fun overrideForTest(day: Int) { _startDay.value = day.coerceIn(1, 31) }

    fun current(now: Long = System.currentTimeMillis()): PayCycle = PayCycle.of(now, _startDay.value)

    fun offerDismissed(context: Context) = prefs(context).getBoolean(KEY_OFFER_DISMISSED, false)
    fun dismissOffer(context: Context) = prefs(context).edit().putBoolean(KEY_OFFER_DISMISSED, true).apply()

    /** "1st (calendar month)" / "28th". */
    fun dayLabel(day: Int): String = when {
        day == 1 -> "1st (calendar month)"
        day in 11..13 -> "${day}th"
        day % 10 == 1 -> "${day}st"; day % 10 == 2 -> "${day}nd"; day % 10 == 3 -> "${day}rd"
        else -> "${day}th"
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
