package com.expensetracker.data.organize

import com.expensetracker.data.db.LedgerDirection
import com.expensetracker.data.db.LedgerEntryEntity

/** Lend/borrow balances (spec Phase 6). Pure; paise only. */
object LedgerMath {
    /** Net per person over open entries: positive = they owe me, negative = I owe them. */
    data class Person(val name: String, val netPaise: Long, val open: Int)

    fun people(entries: List<LedgerEntryEntity>): List<Person> =
        entries.groupBy { it.person.trim().lowercase() }.map { (_, list) ->
            val open = list.filter { it.settledAt == null }
            Person(list.maxBy { it.occurredAt }.person.trim(),
                open.sumOf { if (it.direction == LedgerDirection.LENT) it.amountPaise else -it.amountPaise }, open.size)
        }.sortedWith(compareByDescending<Person> { it.open > 0 }.thenByDescending { kotlin.math.abs(it.netPaise) })

    /** Totals over open entries: (owed to me, I owe). */
    fun totals(entries: List<LedgerEntryEntity>): Pair<Long, Long> {
        val open = entries.filter { it.settledAt == null }
        return open.filter { it.direction == LedgerDirection.LENT }.sumOf { it.amountPaise } to
            open.filter { it.direction == LedgerDirection.BORROWED }.sumOf { it.amountPaise }
    }
}

/** Savings goal progress. Pure. */
object GoalMath {
    fun saved(contributions: List<Long>): Long = contributions.sum()
    /** Whole percent, capped at 100 for the bar. */
    fun percent(saved: Long, target: Long): Int = if (target <= 0) 0 else ((saved * 100) / target).toInt().coerceIn(0, 100)
    fun remaining(saved: Long, target: Long): Long = (target - saved).coerceAtLeast(0)
}
