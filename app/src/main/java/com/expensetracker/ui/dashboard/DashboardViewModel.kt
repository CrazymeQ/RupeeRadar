package com.expensetracker.ui.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.BudgetEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategorySum
import com.expensetracker.data.db.TransactionEntity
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

data class WeekDay(val label: String, val spend: Double, val isToday: Boolean)

data class DashboardUiState(
    val timeframe: Timeframe                        = Timeframe.ThisMonth,
    val tabMode: TabMode                            = TabMode.EXPENSE,
    val bankFilter: BankFilter                      = BankFilter.ALL,
    // Summary stats (always for current day/week, independent of timeframe)
    val todaySpend: Double                          = 0.0,
    val yesterdaySpend: Double                      = 0.0,
    val weekSpend: Double                           = 0.0,
    val weekDays: List<WeekDay>                     = emptyList(),
    val weekOffset: Int                             = 0,      // 0 = this week, -1 = last week, …
    val weekLabel: String                           = "This Week",
    // Main content (filtered by timeframe)
    val totalSpend: Double                          = 0.0,
    val totalIncome: Double                         = 0.0,
    val reviewCount: Int                            = 0,
    val categorySpend: List<CategorySum>            = emptyList(),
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
    val weekOffset: Int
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
        _timeframe, _tabMode, _bankFilter, _weekOffset
    ) { tf, t, b, wo -> FilterParams(tf, t, b, wo) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, FilterParams(
            timeframe   = Timeframe.ThisMonth,
            tabMode     = TabMode.EXPENSE,
            bankFilter  = BankFilter.ALL,
            weekOffset  = 0
        ))

    val uiState: StateFlow<DashboardUiState> =
        // Combine 5 stable flows — NO flatMapLatest, NO inner combine.
        // Every flow here is a hot/stable Flow that never gets cancelled
        // and re-created. All date-range and bank filtering is done
        // in-memory on the full transaction list.
        combine(
            _params,
            container.transactionRepository.observeAll(),
            container.categoryRepository.observeAll(),
            container.budgetRepository.observeAll(),
            container.transactionRepository.observeReviewCount()
        ) { params, allTxs, categories, budgets, reviewCount ->

            // ── Compute date ranges on every emission ────────────────────────
            val (tfFrom, tfTo)               = params.timeframe.toRange()
            val (todayFrom, todayTo)         = Timeframe.Today.toRange()
            val (ystFrom, ystTo)             = Timeframe.Yesterday.toRange()
            val (thisWeekFrom, thisWeekTo)   = Timeframe.ThisWeek.toRange()
            val (chartWeekFrom, chartWeekTo) = weekRangeForOffset(params.weekOffset)

            // ── Filter in-memory by individual date ranges ──────────────────
            val tfTxs        = allTxs.filter { it.occurredAt in tfFrom..tfTo }
            val allWeekTxs   = allTxs.filter { it.occurredAt in thisWeekFrom..thisWeekTo }
            val bankChartTxs = allTxs.filter { it.occurredAt in chartWeekFrom..chartWeekTo }

            // ── Apply bank filter to each slice ─────────────────────────────
            val bankTfTxs = tfTxs
                .filter { matchesBank(it.rawSender, params.bankFilter) }
                .sortedByDescending { it.occurredAt }
            val bankThisWeekTxs = allWeekTxs
                .filter { matchesBank(it.rawSender, params.bankFilter) && it.occurredAt in thisWeekFrom..thisWeekTo }
            val bankChartFiltered = bankChartTxs
                .filter { matchesBank(it.rawSender, params.bankFilter) }

            val expenses = bankTfTxs.filter { it.isExpense }
            val income   = bankTfTxs.filter { !it.isExpense }

            // ── Summary stats (always this week) ────────────────────────────
            val todaySpend     = bankThisWeekTxs
                .filter { it.isExpense && it.occurredAt in todayFrom..todayTo }
                .sumOf { it.amount }
            val yesterdaySpend = bankThisWeekTxs
                .filter { it.isExpense && it.occurredAt in ystFrom..ystTo }
                .sumOf { it.amount }
            val weekSpend = bankThisWeekTxs
                .filter { it.isExpense }
                .sumOf { it.amount }

            // ── Per-category spend ───────────────────────────────────────────
            val catSpend = expenses
                .filter { it.categoryId != null }
                .groupBy { it.categoryId!! }
                .map { (catId, list) -> CategorySum(catId, list.sumOf { it.amount }) }
                .sortedByDescending { it.total }

            DashboardUiState(
                timeframe          = params.timeframe,
                tabMode            = params.tabMode,
                bankFilter         = params.bankFilter,
                todaySpend         = todaySpend,
                yesterdaySpend     = yesterdaySpend,
                weekSpend          = weekSpend,
                weekDays           = buildWeekDays(bankChartFiltered, params.weekOffset),
                weekOffset         = params.weekOffset,
                weekLabel          = weekLabelForOffset(params.weekOffset, chartWeekFrom, chartWeekTo),
                totalSpend         = expenses.sumOf { it.amount },
                totalIncome        = income.sumOf { it.amount },
                reviewCount        = reviewCount,
                categorySpend      = catSpend,
                categories         = categories,
                budgets            = budgets,
                recentTransactions = if (params.tabMode == TabMode.EXPENSE) expenses.take(15)
                                     else income.take(15),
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

    private fun buildWeekDays(weekTxs: List<TransactionEntity>, offsetWeeks: Int): List<WeekDay> {
        val todayCal       = Calendar.getInstance()
        val todayDayOfYear = todayCal.get(Calendar.DAY_OF_YEAR)
        val todayYear      = todayCal.get(Calendar.YEAR)

        // Start of the chart week (Monday)
        val dow    = todayCal.get(Calendar.DAY_OF_WEEK)
        val offset = if (dow == Calendar.SUNDAY) 6 else dow - Calendar.MONDAY
        todayCal.add(Calendar.DAY_OF_YEAR, -offset)
        todayCal.add(Calendar.WEEK_OF_YEAR, offsetWeeks)
        todayCal.set(Calendar.HOUR_OF_DAY, 0); todayCal.set(Calendar.MINUTE, 0)
        todayCal.set(Calendar.SECOND, 0);       todayCal.set(Calendar.MILLISECOND, 0)

        val labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        return (0..6).map { i ->
            val dayCal = todayCal.clone() as Calendar
            dayCal.add(Calendar.DAY_OF_YEAR, i)
            val from  = dayCal.timeInMillis
            val to    = from + 86_399_999L
            val spend = weekTxs
                .filter { it.isExpense && it.occurredAt in from..to }
                .sumOf { it.amount }
            val isToday = dayCal.get(Calendar.DAY_OF_YEAR) == todayDayOfYear &&
                          dayCal.get(Calendar.YEAR) == todayYear
            WeekDay(labels[i], spend, isToday)
        }
    }
}
