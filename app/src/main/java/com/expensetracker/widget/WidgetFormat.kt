package com.expensetracker.widget

/** Text shown by the home widget. Pure; paise only. */
object WidgetFormat {

    enum class Period(val label: String) { TODAY("Today"), WEEK("This week"), MONTH("This month") }

    fun next(p: Period): Period = Period.entries[(p.ordinal + 1) % Period.entries.size]

    /** Whole percent of the budget used (can pass 100). */
    fun percentUsed(spent: Long, budget: Long): Int =
        if (budget <= 0) 0 else ((spent * 100) / budget).toInt().coerceAtLeast(0)

    /** Whole rupees, Indian grouping, rounded half up: 3413580 → "₹34,136". */
    fun rupees(paise: Long): String {
        val r = (kotlin.math.abs(paise) + 50) / 100
        return (if (paise < 0) "-" else "") + "₹" + com.expensetracker.money.Money.groupIndian(r)
    }

    /** "2m ago", "3h ago", "yesterday", "4d ago". */
    fun ago(now: Long, at: Long): String {
        val min = ((now - at).coerceAtLeast(0)) / 60_000
        return when {
            min < 1 -> "just now"
            min < 60 -> "${min}m ago"
            min < 24 * 60 -> "${min / 60}h ago"
            min < 48 * 60 -> "yesterday"
            else -> "${min / (24 * 60)}d ago"
        }
    }

    /** "Food & Dining" → "Food"; keeps chips short. */
    fun chipName(category: String): String =
        category.split(' ', '&', '/', ',').firstOrNull { it.isNotBlank() }?.take(12) ?: category.take(12)

    /**
     * Second line. With a budget: "₹1,250/day safe · 28d left" (or "Over budget by ₹X");
     * without: "This month ₹X" (or "Today ₹X" when the big number already is the month).
     */
    fun caption(safePerDay: Long?, daysLeft: Int, monthSpent: Long, budget: Long?, inr: (Long) -> String,
                period: Period = Period.TODAY, todaySpent: Long = 0): String = when {
        (budget == null || safePerDay == null) && period == Period.MONTH -> "Today ${inr(todaySpent)}"
        budget == null || safePerDay == null -> "This month ${inr(monthSpent)}"
        monthSpent > budget -> "Over budget by ${inr(monthSpent - budget)}"
        else -> "${inr(safePerDay)}/day safe · ${daysLeft}d left"
    }
}
