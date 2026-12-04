package com.expensetracker.ui.analytics

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.cycle.PayCycle
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.insights.Heatmap
import com.expensetracker.data.insights.PeriodCompare
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Analytics (Phase 6): calendar heatmap per month, and period comparison. Totals from spend_view. */
@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsExtrasViewModel(app: Application) : AndroidViewModel(app) {
    private val spend = (app as ExpenseApp).container.spendRepository

    data class HeatmapState(val cycle: PayCycle, val offset: Int, val weeks: List<List<Heatmap.Cell>>, val total: Long)

    /** A = period of interest, B = compared with. */
    data class Ranges(val aFrom: Long, val aTo: Long, val bFrom: Long, val bTo: Long, val custom: Boolean)
    data class CompareState(val ranges: Ranges, val rows: List<PeriodCompare.Row>, val aTotal: Long, val bTotal: Long)

    private val _offset = MutableStateFlow(0)
    private val _custom = MutableStateFlow<Ranges?>(null)

    private fun cycleAt(offset: Int): PayCycle {
        val now = System.currentTimeMillis()
        return if (offset == 0) MonthCycle.current(now) else PayCycle.previous(now, MonthCycle.startDay.value, -offset)
    }

    val heatmap: StateFlow<HeatmapState?> = combine(_offset, MonthCycle.startDay) { o, _ -> o }.flatMapLatest { o ->
        val c = cycleAt(o)
        spend.observeRows(c.start, c.end).map { rows ->
            val daily = rows.filter { it.kind == SpendView.KIND_SPEND }.groupBy { PayCycle.startOfDay(it.occurredAt) }
                .mapValues { (_, r) -> r.sumOf { it.amountPaise } }
            HeatmapState(c, o, Heatmap.build(c.start, c.end, daily), daily.values.sum())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val compare: StateFlow<CompareState?> = combine(_custom, MonthCycle.startDay) { custom, _ ->
        custom ?: cycleAt(0).let { a -> cycleAt(-1).let { b -> Ranges(a.start, a.end, b.start, b.end, false) } }
    }.flatMapLatest { r ->
        combine(spend.observeRows(r.aFrom, r.aTo), spend.observeRows(r.bFrom, r.bTo)) { a, b ->
            val ca = byCat(a); val cb = byCat(b)
            CompareState(r, PeriodCompare.compare(ca, cb), ca.values.sum(), cb.values.sum())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun byCat(rows: List<SpendView>): Map<Long?, Long> =
        rows.filter { it.kind == SpendView.KIND_SPEND }.groupBy { it.categoryId }.mapValues { (_, r) -> r.sumOf { it.amountPaise } }

    fun shiftHeatmap(by: Int) { _offset.value = (_offset.value + by).coerceAtMost(0) }
    fun setCustom(r: Ranges?) { _custom.value = r }
}
