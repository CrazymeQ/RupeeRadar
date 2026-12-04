package com.expensetracker.ui.insights

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.cycle.SalaryDetector
import com.expensetracker.data.insights.InsightService
import com.expensetracker.widget.WidgetFormat
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

/** Home + Analytics: safe-to-spend, forecast, insight cards, payday suggestion. */
@OptIn(FlowPreview::class)
class InsightsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as ExpenseApp).container

    private val _snapshot = MutableStateFlow<InsightService.Snapshot?>(null)
    val snapshot: StateFlow<InsightService.Snapshot?> = _snapshot

    /** Shown once while the month still starts on the 1st and a salary pattern exists. */
    private val _salaryOffer = MutableStateFlow<SalaryDetector.Salary?>(null)
    val salaryOffer: StateFlow<SalaryDetector.Salary?> = _salaryOffer

    init {
        viewModelScope.launch {
            // Recompute when transactions change (debounced) or the month start moves.
            combine(c.transactionRepository.observeAll(), MonthCycle.startDay) { _, _ -> }.debounce(300).collect {
                runCatching { _snapshot.value = c.insightService.snapshot(WidgetFormat::rupees) }
                _salaryOffer.value = if (MonthCycle.startDay.value == 1 && !MonthCycle.offerDismissed(getApplication()))
                    runCatching { c.insightService.salary() }.getOrNull()?.takeIf { it.suggestedStartDay != 1 } else null
            }
        }
    }

    fun acceptSalaryDay(day: Int) { MonthCycle.set(getApplication(), day); _salaryOffer.value = null }
    fun dismissSalaryOffer() { MonthCycle.dismissOffer(getApplication()); _salaryOffer.value = null }
}
