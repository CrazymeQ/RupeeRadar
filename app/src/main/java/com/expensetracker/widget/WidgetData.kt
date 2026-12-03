package com.expensetracker.widget

import android.content.Context
import com.expensetracker.ExpenseApp
import com.expensetracker.ui.util.MonthRange
import kotlinx.coroutines.flow.first
import java.util.Calendar

/** What the home widget shows. Totals come from spend_view via SpendRepository. */
data class WidgetData(val todayPaise: Long, val monthPaise: Long, val safePerDayPaise: Long?, val daysLeft: Int) {
    companion object {
        suspend fun load(context: Context, now: Long = System.currentTimeMillis()): WidgetData {
            val c = (context.applicationContext as ExpenseApp).container
            val dayStart = Calendar.getInstance().apply {
                timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val month = MonthRange.of(now)
            val today = c.spendRepository.totalSpend(dayStart, dayStart + 86_400_000L - 1)
            val spent = c.spendRepository.totalSpend(month.start, month.end)
            // Total budget if set, else the sum of category budgets.
            val budget = c.budgetRepository.getTotalBudget()?.monthlyLimitPaise
                ?: c.budgetRepository.observeAll().first().filter { it.categoryId != null }.sumOf { it.monthlyLimitPaise }.takeIf { it > 0 }
            val days = SafeToSpend.daysLeft(now, month.end)
            return WidgetData(today, spent, SafeToSpend.perDay(budget, spent, days), days)
        }
    }
}
