package com.expensetracker.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle

/** Pure spoken text for screen readers (Phase 7). */
object A11yText {
    /** "Swiggy, spent ₹450, Food Delivery, 1:05 PM, transfer" — one sentence per transaction row. */
    fun row(merchant: String?, isDebit: Boolean, amount: String, category: String?, time: String?, badge: String? = null, extra: String? = null): String =
        listOfNotNull(
            merchant?.takeIf { it.isNotBlank() } ?: "Unknown merchant",
            (if (isDebit) "spent " else "received ") + amount,
            category, time, badge?.lowercase(), extra?.takeIf { it.isNotBlank() }
        ).joinToString(", ")
}

/**
 * Headline numbers (already very large) scale with the system font size only
 * up to [max]×, so "₹1,23,456" doesn't break across lines at 200%.
 * Everything else in the app keeps full scaling.
 */
@Composable
fun TextStyle.capFontScale(max: Float = 1.3f): TextStyle {
    val fs = LocalDensity.current.fontScale
    return if (fs <= max || !fontSize.isSp) this else copy(fontSize = fontSize * (max / fs))
}
