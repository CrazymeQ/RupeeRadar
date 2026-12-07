package com.expensetracker.ui.analytics

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.insights.AnalyticsReport
import com.expensetracker.data.insights.ReportUnit
import com.expensetracker.data.insights.ReportWindow
import com.expensetracker.data.organize.CategoryTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

data class AnalyticsUiState(
    val unit: ReportUnit = ReportUnit.MONTH,
    val offset: Int = 0,
    val monthStartDay: Int = 1,
    val window: ReportWindow? = null,
    val report: AnalyticsReport? = null,
    val categories: List<CategoryEntity> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as ExpenseApp).container
    private val period = MutableStateFlow(ReportUnit.MONTH to 0)

    val uiState: StateFlow<AnalyticsUiState> = combine(period, MonthCycle.startDay) { p, day -> p to day }
        .flatMapLatest { (p, startDay) ->
            val (unit, offset) = p
            val now = System.currentTimeMillis()
            val window = ReportWindow.of(unit, offset, now, startDay)
            combine(
                container.spendRepository.observeRows(window.loadFrom, window.to),
                container.transactionRepository.observeByDateRange(window.loadFrom, window.to),
                container.categoryRepository.observeAll()
            ) { rows, txs, cats ->
                val bills = txs.filter { it.recurringId != null }.map { it.id }.toSet()
                val report = AnalyticsReport.build(
                    window, rows, now, CategoryTree.parentMap(cats),
                    merchantOf = txs.mapNotNull { t -> t.merchant?.let { t.id to it } }.toMap(),
                    // A split bill counts through its parts.
                    billIds = bills + txs.filter { it.parentId in bills }.map { it.id },
                )
                AnalyticsUiState(unit, offset, startDay, window, report, cats)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalyticsUiState())

    fun setUnit(unit: ReportUnit) { if (unit != period.value.first) period.value = unit to 0 }

    fun shift(delta: Int) { period.update { (unit, offset) -> unit to (offset + delta).coerceAtMost(0) } }
}
