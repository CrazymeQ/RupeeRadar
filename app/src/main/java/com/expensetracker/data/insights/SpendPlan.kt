package com.expensetracker.data.insights

/**
 * Safe-to-spend and month-end forecast (spec Phase 6). Pure; paise only.
 *
 * safe today = (budget − bills still due this cycle − spent this cycle) ÷ days left (incl. today).
 * Without a budget, the budget is the average spend of the last complete cycles ("trend").
 */
object SpendPlan {

    enum class BudgetSource { BUDGET, TREND, NONE }

    data class Plan(
        val budgetPaise: Long?,
        val source: BudgetSource,
        val spentPaise: Long,
        val remainingBillsPaise: Long,
        val safeTodayPaise: Long?,
        val forecastPaise: Long,
        val daysLeft: Int
    ) {
        val overBy: Long? get() = budgetPaise?.let { (forecastPaise - it).takeIf { d -> d > 0 } }
    }

    /** Average of past cycles that had any spend (at most the last 3). Null when there are none. */
    fun trendBudget(pastCycleSpends: List<Long>): Long? {
        val used = pastCycleSpends.take(3).filter { it > 0 }
        return if (used.isEmpty()) null else used.sum() / used.size
    }

    /**
     * Daily run rate. For the first [warmupDays] the usual daily rate fills the
     * missing days, so one big purchase on day 2 doesn't predict a huge month.
     */
    fun runRate(spent: Long, dayIndex: Int, usualDailyPaise: Long?, warmupDays: Int = 7): Long {
        val d = dayIndex.coerceAtLeast(1)
        if (d >= warmupDays || usualDailyPaise == null) return spent / d
        return (spent + usualDailyPaise * (warmupDays - d)) / warmupDays
    }

    fun plan(
        explicitBudget: Long?, pastCycleSpends: List<Long>, spent: Long, remainingBills: Long,
        dayIndex: Int, daysLeft: Int, cycleLengthDays: Int
    ): Plan {
        val trend = trendBudget(pastCycleSpends)
        val (budget, source) = when {
            explicitBudget != null && explicitBudget > 0 -> explicitBudget to BudgetSource.BUDGET
            trend != null -> trend to BudgetSource.TREND
            else -> null to BudgetSource.NONE
        }
        val safe = budget?.let { ((it - remainingBills - spent).coerceAtLeast(0)) / daysLeft.coerceAtLeast(1) }
        val usualDaily = trend?.let { it / cycleLengthDays.coerceAtLeast(1) }
        val rate = runRate(spent, dayIndex, usualDaily)
        val forecast = spent + rate * (daysLeft - 1).coerceAtLeast(0) + remainingBills
        return Plan(budget, source, spent, remainingBills, safe, forecast, daysLeft)
    }
}
