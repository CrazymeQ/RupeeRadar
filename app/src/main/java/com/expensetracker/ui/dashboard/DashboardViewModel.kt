package com.expensetracker.ui.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.BudgetEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategorySum
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.HomePeriod
import com.expensetracker.ui.util.PeriodUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class WeekDay(val label: String, val spendPaise: Long, val isToday: Boolean)

data class DashboardUiState(
    val period: HomePeriod                          = HomePeriod(),
    /** Dates of [period], e.g. "Fri, 4 Dec". */
    val periodLabel: String                         = "",
    /** Spends counted in [totalSpend]. */
    val spendCount: Int                             = 0,
    val hasAnyTransactions: Boolean                 = false,
    val weekDays: List<WeekDay>                     = emptyList(),
    val weekOffset: Int                             = 0,      // 0 = this week, -1 = last week, …
    val weekLabel: String                           = "This Week",
    // Main content (filtered by timeframe)
    val totalSpend: Long                            = 0L,      // paise, net of refunds
    val totalIncome: Long                           = 0L,
    /** Spend in [period] that has no category yet. */
    val uncategorisedSpend: Long                    = 0L,
    val reviewCount: Int                            = 0,
    /** Top categories, rolled up to parents (Phase 6). */
    val categorySpend: List<CategorySum>            = emptyList(),
    /** Spend per category as stored (budgets on a sub-category use this). */
    val rawCategorySpend: Map<Long, Long>           = emptyMap(),
    val categories: List<CategoryEntity>            = emptyList(),
    val budgets: List<BudgetEntity>                 = emptyList(),
    val recentTransactions: List<TransactionEntity> = emptyList(),
    val isLoading: Boolean                          = true
)

/** The controls Home's content depends on. */
private data class FilterParams(
    val period: HomePeriod,
    val weekOffset: Int,
    /** Month start day: only here so ranges recompute when it changes. */
    val cycleDay: Int
)

class DashboardViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as ExpenseApp).container

    private val prefs = app.getSharedPreferences("home_prefs", android.content.Context.MODE_PRIVATE)

    /** The chosen unit is remembered; the position always starts at the current period. */
    private val _period = MutableStateFlow(HomePeriod(
        PeriodUnit.entries.firstOrNull { it.name == prefs.getString("unit", null) } ?: PeriodUnit.MONTH
    ))
    private val _weekOffset  = MutableStateFlow(0)           // chart: 0 = current week

    private val _params: StateFlow<FilterParams> = combine(
        _period, _weekOffset, com.expensetracker.data.cycle.MonthCycle.startDay
    ) { p, wo, cd -> FilterParams(p, wo, cd) }
        .stateIn(viewModelScope, SharingStarted.Eagerly,
            FilterParams(_period.value, 0, com.expensetracker.data.cycle.MonthCycle.startDay.value))

    /** Snapshot of the data flows, before the review count is joined in. */
    private data class Inputs(
        val params: FilterParams,
        val allTxs: List<TransactionEntity>,
        val spendRows: List<SpendView>,
        val categories: List<CategoryEntity>,
        val budgets: List<BudgetEntity>
    )

    val uiState: StateFlow<DashboardUiState> =
        // Totals, charts and budget progress come ONLY from spend_view rows
        // (shared inclusion filter); the transaction list is just for "recent".
        combine(
            _params,
            container.transactionRepository.observeAll(),
            container.spendRepository.observeRows(Long.MIN_VALUE, Long.MAX_VALUE),
            container.categoryRepository.observeAll(),
            container.budgetRepository.observeAll()
        ) { params, allTxs, spendRows, categories, budgets ->
            Inputs(params, allTxs, spendRows, categories, budgets)
        }.combine(container.transactionRepository.observeReviewCount()) { input, reviewCount ->
            val params = input.params

            // ── Date ranges ──────────────────────────────────────────────────
            val now = System.currentTimeMillis()
            val (from, to) = params.period.range(now, params.cycleDay)
            val (chartWeekFrom, chartWeekTo) = weekRangeForOffset(params.weekOffset)

            // ── Countable rows (spend_view) ──────────────────────────────────
            val spendRows = input.spendRows.filter { it.kind == SpendView.KIND_SPEND }
            val inPeriod  = input.spendRows.filter { it.occurredAt in from..to }
            val spent     = inPeriod.filter { it.kind == SpendView.KIND_SPEND }
            val rawCat    = spent
                .filter { it.categoryId != null }
                .groupBy { it.categoryId!! }
                .mapValues { (_, rows) -> rows.sumOf { it.amountPaise } }
            val catSpend  = com.expensetracker.data.organize.CategoryTree.rollUp(rawCat.mapKeys { it.key as Long? }, com.expensetracker.data.organize.CategoryTree.parentMap(input.categories))
                .map { (catId, total) -> CategorySum(catId, total) }
                .filter { it.total > 0 }
                .sortedByDescending { it.total }

            // ── Recent list (ledger rows, not totals) ────────────────────────
            val recent = input.allTxs
                .filter { it.parentId == null && it.occurredAt in from..to }
                .sortedByDescending { it.occurredAt }
                .take(15)

            DashboardUiState(
                period             = params.period,
                periodLabel        = params.period.label(now, params.cycleDay),
                spendCount         = spent.filter { it.amountPaise > 0 }.distinctBy { it.id }.size,
                hasAnyTransactions = input.allTxs.isNotEmpty(),
                weekDays           = buildWeekDays(spendRows, chartWeekFrom),
                weekOffset         = params.weekOffset,
                weekLabel          = weekLabelForOffset(params.weekOffset, chartWeekFrom, chartWeekTo),
                totalSpend         = spent.sumOf { it.amountPaise },
                uncategorisedSpend = spent.filter { it.categoryId == null }.sumOf { it.amountPaise },
                totalIncome        = inPeriod.filter { it.kind == SpendView.KIND_INCOME }.sumOf { it.amountPaise },
                reviewCount        = reviewCount,
                categorySpend      = catSpend,
                rawCategorySpend   = rawCat,
                categories         = input.categories,
                budgets            = input.budgets,
                recentTransactions = recent,
                isLoading          = false
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState(period = _period.value))

    /** The chosen period, updated the instant it changes (the totals follow). */
    val period: StateFlow<HomePeriod> get() = _period

    /** Category picked on the ring. Held here so it is still picked after visiting another screen. */
    private val _picked = MutableStateFlow<Long?>(null)
    val picked: StateFlow<Long?> get() = _picked
    fun pick(key: Long?) { _picked.value = key }

    fun setUnit(unit: PeriodUnit) {
        if (unit == _period.value.unit) return
        prefs.edit().putString("unit", unit.name).apply()
        _picked.value = null
        _period.value = HomePeriod(unit)
    }
    /** -1 = previous period, +1 = next. */
    fun shiftPeriod(delta: Int) {
        val next = _period.value.shift(delta)
        if (next != _period.value) _picked.value = null // a pick belongs to the period it was made in
        _period.value = next
    }
    fun previousChartWeek()           { _weekOffset.value -= 1 }
    fun nextChartWeek()               { if (_weekOffset.value < 0) _weekOffset.value += 1 }

    fun deleteTransaction(id: Long) = viewModelScope.launch {
        container.transactionRepository.deleteById(id)
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Returns (mondayMidnight, sundayEndOfDay) for the week that is [offsetWeeks] from now. */
    private fun weekRangeForOffset(offsetWeeks: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val toMonday = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
        cal.add(Calendar.DAY_OF_YEAR, -toMonday)          // rewind to Monday of current week
        cal.add(Calendar.WEEK_OF_YEAR, offsetWeeks)        // apply offset
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0);      cal.set(Calendar.MILLISECOND, 0)
        val from = cal.timeInMillis
        val to   = from + 7 * 86_400_000L - 1
        return from to to
    }

    private fun weekLabelForOffset(offset: Int, from: Long, to: Long): String = when (offset) {
        0    -> "This Week"
        -1   -> "Last Week"
        else -> "${FormatUtils.formatShortDate(from)} – ${FormatUtils.formatShortDate(to)}"
    }

    /** Mon–Sun spend for the chart week starting at [weekStart] (midnight Monday). */
    private fun buildWeekDays(spendRows: List<SpendView>, weekStart: Long): List<WeekDay> {
        val todayCal = Calendar.getInstance()
        val labels   = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        return (0..6).map { i ->
            val dayCal = Calendar.getInstance().apply {
                timeInMillis = weekStart
                add(Calendar.DAY_OF_YEAR, i)
            }
            val from = dayCal.timeInMillis
            dayCal.add(Calendar.DAY_OF_YEAR, 1)
            val to   = dayCal.timeInMillis - 1      // DST-safe day end
            dayCal.add(Calendar.DAY_OF_YEAR, -1)
            val spend   = spendRows.filter { it.occurredAt in from..to }.sumOf { it.amountPaise }
            val isToday = dayCal.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR) &&
                          dayCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR)
            WeekDay(labels[i], spend, isToday)
        }
    }
}
