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
import com.expensetracker.data.db.isDebit
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Timeframe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

enum class TabMode { EXPENSE, INCOME }

enum class BankFilter(val label: String) {
    ALL("All"), HDFC("HDFC"), ICICI("ICICI"), SBI("SBI"), OTHERS("Others")
}

data class WeekDay(val label: String, val spendPaise: Long, val isToday: Boolean)

data class DashboardUiState(
    val timeframe: Timeframe                        = Timeframe.ThisMonth,
    val tabMode: TabMode                            = TabMode.EXPENSE,
    val bankFilter: BankFilter                      = BankFilter.ALL,
    // Summary stats (always for current day/week, independent of timeframe)
    val todaySpend: Long                            = 0L,      // paise
    val yesterdaySpend: Long                        = 0L,
    val weekSpend: Long                             = 0L,
    val weekDays: List<WeekDay>                     = emptyList(),
    val weekOffset: Int                             = 0,      // 0 = this week, -1 = last week, …
    val weekLabel: String                           = "This Week",
    // Main content (filtered by timeframe)
    val totalSpend: Long                            = 0L,      // paise, net of refunds
    val totalIncome: Long                           = 0L,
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

/**
 * DTO for the 4 filter/control parameters that drive the dashboard.
 * Used as the combined value emitted by the filter StateFlows.
 */
private data class FilterParams(
    val timeframe: Timeframe,
    val tabMode: TabMode,
    val bankFilter: BankFilter,
    val weekOffset: Int,
    /** Month start day: only here so ranges recompute when it changes. */
    val cycleDay: Int = 1
)

class DashboardViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as ExpenseApp).container

    private val _timeframe   = MutableStateFlow<Timeframe>(Timeframe.ThisMonth)
    private val _tabMode     = MutableStateFlow(TabMode.EXPENSE)
    private val _bankFilter  = MutableStateFlow(BankFilter.ALL)
    private val _weekOffset  = MutableStateFlow(0)           // 0 = current week

    /**
     * Stable stream of the current filter/control parameters.
     * Re-emits whenever any of the 4 MutableStateFlows changes.
     */
    private val _params: StateFlow<FilterParams> = combine(
        _timeframe, _tabMode, _bankFilter, _weekOffset, com.expensetracker.data.cycle.MonthCycle.startDay
    ) { tf, t, b, wo, cd -> FilterParams(tf, t, b, wo, cd) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, FilterParams(
            timeframe   = Timeframe.ThisMonth,
            tabMode     = TabMode.EXPENSE,
            bankFilter  = BankFilter.ALL,
            weekOffset  = 0
        ))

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
            val (tfFrom, tfTo)               = params.timeframe.toRange()
            val (todayFrom, todayTo)         = Timeframe.Today.toRange()
            val (ystFrom, ystTo)             = Timeframe.Yesterday.toRange()
            val (thisWeekFrom, thisWeekTo)   = Timeframe.ThisWeek.toRange()
            val (chartWeekFrom, chartWeekTo) = weekRangeForOffset(params.weekOffset)

            // ── Countable rows (spend_view) for the selected bank ────────────
            val bankRows  = input.spendRows.filter { matchesBank(it.rawSender, params.bankFilter) }
            val spendRows = bankRows.filter { it.kind == SpendView.KIND_SPEND }
            fun spendIn(from: Long, to: Long) =
                spendRows.filter { it.occurredAt in from..to }.sumOf { it.amountPaise }

            val tfRows    = bankRows.filter { it.occurredAt in tfFrom..tfTo }
            val rawCat    = tfRows
                .filter { it.kind == SpendView.KIND_SPEND && it.categoryId != null }
                .groupBy { it.categoryId!! }
                .mapValues { (_, rows) -> rows.sumOf { it.amountPaise } }
            val catSpend  = com.expensetracker.data.organize.CategoryTree.rollUp(rawCat.mapKeys { it.key as Long? }, com.expensetracker.data.organize.CategoryTree.parentMap(input.categories))
                .map { (catId, total) -> CategorySum(catId, total) }
                .filter { it.total > 0 }
                .sortedByDescending { it.total }

            // ── Recent list (ledger rows, not totals) ────────────────────────
            val recent = input.allTxs
                .filter { it.parentId == null && it.occurredAt in tfFrom..tfTo && matchesBank(it.rawSender, params.bankFilter) }
                .filter { if (params.tabMode == TabMode.EXPENSE) it.isDebit else !it.isDebit }
                .sortedByDescending { it.occurredAt }
                .take(15)

            DashboardUiState(
                timeframe          = params.timeframe,
                tabMode            = params.tabMode,
                bankFilter         = params.bankFilter,
                todaySpend         = spendIn(todayFrom, todayTo),
                yesterdaySpend     = spendIn(ystFrom, ystTo),
                weekSpend          = spendIn(thisWeekFrom, thisWeekTo),
                weekDays           = buildWeekDays(spendRows, chartWeekFrom),
                weekOffset         = params.weekOffset,
                weekLabel          = weekLabelForOffset(params.weekOffset, chartWeekFrom, chartWeekTo),
                totalSpend         = tfRows.filter { it.kind == SpendView.KIND_SPEND }.sumOf { it.amountPaise },
                totalIncome        = tfRows.filter { it.kind == SpendView.KIND_INCOME }.sumOf { it.amountPaise },
                reviewCount        = reviewCount,
                categorySpend      = catSpend,
                rawCategorySpend   = rawCat,
                categories         = input.categories,
                budgets            = input.budgets,
                recentTransactions = recent,
                isLoading          = false
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    fun setTimeframe(tf: Timeframe)   { _timeframe.value = tf }
    fun setTabMode(mode: TabMode)     { _tabMode.value = mode }
    fun setBankFilter(f: BankFilter)  { _bankFilter.value = f }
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

    private fun matchesBank(sender: String?, filter: BankFilter): Boolean {
        if (filter == BankFilter.ALL) return true
        val s = (sender ?: "").uppercase()
        return when (filter) {
            BankFilter.ALL    -> true
            BankFilter.HDFC   -> s.contains("HDFC")
            BankFilter.ICICI  -> s.contains("ICICI")
            BankFilter.SBI    -> s.contains("SBI")
            BankFilter.OTHERS -> !s.contains("HDFC") && !s.contains("ICICI") && !s.contains("SBI")
        }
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
