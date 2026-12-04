package com.expensetracker.ui.settings

import android.content.Context
import android.content.SharedPreferences
import com.expensetracker.money.Money
import com.expensetracker.widget.WidgetFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Display options (Phase 7): pure-black dark theme, compact ₹ L/Cr for big numbers. Prefs "display". */
object DisplayPrefs {
    private const val PREFS = "display"
    private var prefs: SharedPreferences? = null
    private val _pureBlack = MutableStateFlow(false)
    private val _compact = MutableStateFlow(false)
    val pureBlack: StateFlow<Boolean> = _pureBlack
    val compactAmounts: StateFlow<Boolean> = _compact

    fun init(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        _pureBlack.value = p.getBoolean("pure_black", false)
        _compact.value = p.getBoolean("compact_amounts", false)
    }

    fun setPureBlack(on: Boolean) { _pureBlack.value = on; prefs?.edit()?.putBoolean("pure_black", on)?.apply() }
    fun setCompact(on: Boolean) { _compact.value = on; prefs?.edit()?.putBoolean("compact_amounts", on)?.apply() }

    /** Big headline numbers (Home hero, plan card, widget): whole rupees, or ₹1.25L when compact is on. */
    fun headline(paise: Long): String = if (_compact.value) Money.formatLakh(paise) else WidgetFormat.rupees(paise)
}
