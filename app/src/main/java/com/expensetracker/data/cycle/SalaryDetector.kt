package com.expensetracker.data.cycle

import java.util.Calendar

/**
 * Finds the user's salary in income credits (spec Phase 6). Pure.
 * Salary = credits marked as salary (category or "salary" in the text), or
 * otherwise the largest group of similar amounts (±15%) arriving in at least
 * 3 different months of the last 6.
 */
object SalaryDetector {

    data class Credit(val amountPaise: Long, val at: Long, val salaryHint: Boolean)

    data class Salary(
        /** Suggested month start: the earliest day salary arrived on recently (so every salary opens a cycle). */
        val suggestedStartDay: Int,
        val typicalPaise: Long,
        val lastAt: Long,
        val months: Int
    )

    fun detect(credits: List<Credit>, now: Long): Salary? {
        val recent = credits.filter { it.at in (now - 190L * 86_400_000)..now && it.amountPaise > 0 }
        val hinted = recent.filter { it.salaryHint }
        val group = if (months(hinted) >= 3) hinted else largestRecurringGroup(recent) ?: return null
        // One salary a month: the largest credit of each month.
        val perMonth = group.groupBy { monthKey(it.at) }.values.map { m -> m.maxBy { it.amountPaise } }
        if (perMonth.size < 3) return null
        val last = perMonth.takeLast(6)
        val days = last.map { dayOfMonth(it.at) }
        // Near month end (e.g. 28–31): start on the earliest such day. Otherwise the earliest day seen.
        val start = days.min()
        return Salary(start, median(last.map { it.amountPaise }), perMonth.maxOf { it.at }, perMonth.size)
    }

    private fun largestRecurringGroup(credits: List<Credit>): List<Credit>? =
        credits.sortedByDescending { it.amountPaise }.map { anchor ->
            credits.filter { it.amountPaise * 100 in anchor.amountPaise * 85..anchor.amountPaise * 115 }
        }.filter { months(it) >= 3 }.maxWithOrNull(compareBy<List<Credit>>({ months(it) }, { it.maxOf { c -> c.amountPaise } }))
            ?.sortedBy { it.at }

    private fun months(list: List<Credit>) = list.map { monthKey(it.at) }.toSet().size
    private fun monthKey(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { it.get(Calendar.YEAR) * 12 + it.get(Calendar.MONTH) }
    private fun dayOfMonth(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.DAY_OF_MONTH)
    private fun median(v: List<Long>) = v.sorted()[v.size / 2]
}
