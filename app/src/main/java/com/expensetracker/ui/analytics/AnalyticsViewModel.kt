package com.expensetracker.ui.analytics

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategorySum
import com.expensetracker.data.db.CategoryWeekSpend
import com.expensetracker.data.db.DailySpend
import com.expensetracker.ui.util.Timeframe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class SurgeCategory(val categoryId: Long, val categoryName: String, val pctIncrease: Int)

data class AnalyticsUiState(
    val timeframe: Timeframe               = Timeframe.ThisMonth,
    val dailySpend: List<DailySpend>       = emptyList(),
    /** Rolled up to top-level categories (children inside their parent). */
    val categorySpend: List<CategorySum>   = emptyList(),
    /** Per category as stored, for drill-down. */
    val rawCategorySpend: Map<Long?, Long> = emptyMap(),
    val categories: List<CategoryEntity>   = emptyList(),
    val surges: List<SurgeCategory>        = emptyList(),
    val totalSpend: Long                   = 0L,     // paise, net of refunds
    val isLoading: Boolean                 = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModel(app: Application) : AndroidViewModel(app) {

    private val container    = (app as ExpenseApp).container
    private val _timeframe   = MutableStateFlow<Timeframe>(Timeframe.ThisMonth)

    val uiState: StateFlow<AnalyticsUiState> = combine(
        _timeframe,
        container.categoryRepository.observeAll(),
        com.expensetracker.data.cycle.MonthCycle.startDay
    ) { timeframe, cats, _ -> timeframe to cats }
        .transformLatest { (timeframe, cats) ->
            val (from, to) = timeframe.toRange()
            emit(AnalyticsUiState(timeframe = timeframe, categories = cats))
            val spend    = container.spendRepository
            val daily    = spend.dailySpend(from, to)
            // Net-of-refund totals can dip below zero for a category; charts need > 0.
            val raw      = spend.spendByCategory(from, to).associate { it.categoryId to it.total }
            val catSpend = com.expensetracker.data.organize.CategoryTree.rollUp(raw, com.expensetracker.data.organize.CategoryTree.parentMap(cats)).map { (id, v) -> CategorySum(id, v) }.filter { it.total > 0 }
            val total    = spend.totalSpend(from, to)
            // Surge: look back 4 weeks from range end for weekly per-category data
            val lookbackStart = to - 28L * 24 * 3_600_000
            val weeklyData    = spend.categoryWeeklySpend(lookbackStart, to)
            val surges        = detectSurges(weeklyData, cats)
            emit(
                AnalyticsUiState(
                    timeframe     = timeframe,
                    dailySpend    = daily,
                    categorySpend = catSpend.sortedByDescending { it.total },
                    rawCategorySpend = raw,
                    categories    = cats,
                    surges        = surges,
                    totalSpend    = total,
                    isLoading     = false
                )
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalyticsUiState())

    fun setTimeframe(tf: Timeframe) { _timeframe.value = tf }

    /**
     * A category is "surging" when its spend in the most-recent week exceeds
     * the average of the prior 3 weeks by more than 50%.
     */
    private fun detectSurges(
        data: List<CategoryWeekSpend>,
        cats: List<CategoryEntity>
    ): List<SurgeCategory> {
        if (data.isEmpty()) return emptyList()
        val weeks = data.map { it.week }.distinct().sorted()
        if (weeks.size < 2) return emptyList()
        val latestWeek = weeks.last()
        val priorWeeks = weeks.dropLast(1).takeLast(3)
        val catById    = cats.associateBy { it.id }
        val surges     = mutableListOf<SurgeCategory>()
        data.groupBy { it.categoryId }.forEach { (catId, rows) ->
            if (catId == null) return@forEach
            val latest    = rows.firstOrNull { it.week == latestWeek }?.total ?: return@forEach
            val priorVals = priorWeeks.mapNotNull { w -> rows.firstOrNull { it.week == w }?.total }
            if (priorVals.isEmpty()) return@forEach
            val avgPrior  = priorVals.sum() / priorVals.size          // paise, integer
            if (avgPrior > 0 && latest * 2 > avgPrior * 3) {            // > 1.5× the prior average
                val pct  = ((latest - avgPrior) * 100 / avgPrior).toInt()
                val name = catById[catId]?.name ?: return@forEach
                surges += SurgeCategory(catId, name, pct)
            }
        }
        return surges.sortedByDescending { it.pctIncrease }
    }
}
