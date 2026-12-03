package com.expensetracker.data.card

import java.util.Calendar

/**
 * A credit-card billing cycle: the statement is generated on [billingDay];
 * the cycle runs from the day after the previous statement to the statement
 * day, inclusive (e.g. billing day 15 → 16 Nov – 15 Dec). Days past the end of
 * a short month clamp to its last day. Pure Kotlin.
 */
data class BillingCycle(val start: Long, val endInclusive: Long) {

    operator fun contains(t: Long) = t in start..endInclusive

    fun previous(billingDay: Int) = containing(billingDay, start - 1)
    fun next(billingDay: Int) = containing(billingDay, endInclusive + 1)

    companion object {
        /** The cycle that contains [at]. */
        fun containing(billingDay: Int, at: Long): BillingCycle {
            val cal = Calendar.getInstance().apply { timeInMillis = at }
            // Statement day of this month; if we're past it, the cycle ends next month.
            var end = statementDay(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), billingDay)
            if (at > endOfDay(end)) {
                val n = Calendar.getInstance().apply { timeInMillis = end; add(Calendar.MONTH, 1) }
                end = statementDay(n.get(Calendar.YEAR), n.get(Calendar.MONTH), billingDay)
            }
            val p = Calendar.getInstance().apply { timeInMillis = end; set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, -1) }
            val prevEnd = statementDay(p.get(Calendar.YEAR), p.get(Calendar.MONTH), billingDay)
            return BillingCycle(endOfDay(prevEnd) + 1, endOfDay(end))
        }

        /** Calendar month as a cycle, for cards without a billing day. */
        fun calendarMonth(at: Long): BillingCycle {
            val c = Calendar.getInstance().apply { timeInMillis = at }
            val last = c.getActualMaximum(Calendar.DAY_OF_MONTH)
            return BillingCycle(
                startOfDay(c.get(Calendar.YEAR), c.get(Calendar.MONTH), 1),
                endOfDay(startOfDay(c.get(Calendar.YEAR), c.get(Calendar.MONTH), last))
            )
        }

        private fun statementDay(year: Int, month: Int, billingDay: Int): Long {
            val c = Calendar.getInstance().apply { clear(); set(year, month, 1) }
            return startOfDay(year, month, billingDay.coerceIn(1, c.getActualMaximum(Calendar.DAY_OF_MONTH)))
        }

        private fun startOfDay(year: Int, month: Int, day: Int): Long =
            Calendar.getInstance().apply { clear(); set(year, month, day, 0, 0, 0) }.timeInMillis

        private fun endOfDay(dayStart: Long): Long =
            Calendar.getInstance().apply { timeInMillis = dayStart; add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis - 1
    }
}
