package com.expensetracker.widget

import android.content.Context
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.EntrySuggestions
import com.expensetracker.ui.util.MonthRange
import com.expensetracker.ui.util.Timeframe
import kotlinx.coroutines.flow.first

/** What the home widget shows. Totals come from spend_view via SpendRepository. */
data class WidgetData(
    val periodPaise: Long,
    val todayPaise: Long,
    val monthPaise: Long,
    val budgetPaise: Long?,
    val safePerDayPaise: Long?,
    val daysLeft: Int,
    val last: Last?,
    /** Recent categories for quick-add chips: id to name. */
    val chips: List<Pair<Long, String>>
) {
    data class Last(val merchant: String, val amountPaise: Long, val at: Long)

    companion object {
        suspend fun load(context: Context, period: WidgetFormat.Period, now: Long = System.currentTimeMillis()): WidgetData {
            val c = (context.applicationContext as ExpenseApp).container
            val (from, to) = when (period) {
                WidgetFormat.Period.TODAY -> Timeframe.Today.toRange()
                WidgetFormat.Period.WEEK -> Timeframe.ThisWeek.toRange()
                WidgetFormat.Period.MONTH -> Timeframe.ThisMonth.toRange()
            }
            val month = MonthRange.of(now)
            val spent = c.spendRepository.totalSpend(month.start, month.end)
            val periodSpend = if (period == WidgetFormat.Period.MONTH) spent else c.spendRepository.totalSpend(from, to)
            val today = if (period == WidgetFormat.Period.TODAY) periodSpend
                        else Timeframe.Today.toRange().let { (a, b) -> c.spendRepository.totalSpend(a, b) }
            // Total budget if set, else the sum of category budgets.
            val budget = c.budgetRepository.getTotalBudget()?.monthlyLimitPaise
                ?: c.budgetRepository.observeAll().first().filter { it.categoryId != null }.sumOf { it.monthlyLimitPaise }.takeIf { it > 0 }
            val days = SafeToSpend.daysLeft(now, month.end)

            val recent = c.transactionRepository.inWindow(now - 90L * 86_400_000, now + 3_600_000)
            val last = recent.filter { it.parentId == null && it.direction == Direction.DEBIT && it.type == TxnType.EXPENSE && !it.excludeFromStats }
                .maxByOrNull { it.occurredAt }
                ?.let { Last(it.merchant ?: "Spend", it.amountPaise, it.occurredAt) }
            val names = c.categoryRepository.getAllSync().associate { it.id to it.name }
            val chips = EntrySuggestions.recentCategories(recent, 3).mapNotNull { id -> names[id]?.let { id to it } }
            return WidgetData(periodSpend, today, spent, budget, SafeToSpend.perDay(budget, spent, days), days, last, chips)
        }
    }
}
