package com.expensetracker.widget

import java.util.Calendar

/** Widget numbers (spec Phase 5). Pure; paise only. */
object SafeToSpend {

    /** Days left in the month, today included (≥ 1). */
    fun daysLeft(now: Long, monthEnd: Long): Int {
        val a = Calendar.getInstance().apply { timeInMillis = now }
        val b = Calendar.getInstance().apply { timeInMillis = monthEnd }
        return (b.get(Calendar.DAY_OF_YEAR) - a.get(Calendar.DAY_OF_YEAR) +
            (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * a.getActualMaximum(Calendar.DAY_OF_YEAR) + 1).coerceAtLeast(1)
    }

    /** (budget − spent) / days left, rounded down; 0 once over budget. Null without a budget. */
    fun perDay(budgetPaise: Long?, spentPaise: Long, daysLeft: Int): Long? {
        if (budgetPaise == null || budgetPaise <= 0) return null
        return ((budgetPaise - spentPaise).coerceAtLeast(0)) / daysLeft.coerceAtLeast(1)
    }
}
