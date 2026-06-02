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
    val categorySpend: List<CategorySum>   = emptyList(),
    val categories: List<CategoryEntity>   = emptyList(),
    val surges: List<SurgeCategory>        = emptyList(),
    val totalSpend: Double                 = 0.0,
    val isLoading: Boolean                 = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class AnalyticsViewModel(app: Application) : AndroidViewModel(app) {

    private val container    = (app as ExpenseApp).container
    private val _timeframe   = MutableStateFlow<Timeframe>(Timeframe.ThisMonth)

    val uiState: StateFlow<AnalyticsUiState> = combine(
        _timeframe,
        container.categoryRepository.observeAll()
    ) { timeframe, cats -> timeframe to cats }
        .transformLatest { (timeframe, cats) ->
            val (from, to) = timeframe.toRange()
            emit(AnalyticsUiState(timeframe = timeframe, categories = cats))
            val daily    = container.transactionRepository.getDailySpend(from, to)
            val catSpend = container.transactionRepository.getSpendByCategory(from, to)
            val total    = catSpend.sumOf { it.total }
            // Surge: look back 4 weeks from range end for weekly per-category data
            val lookbackStart = to - 28L * 24 * 3_600_000
            val weeklyData    = container.transactionRepository.getCategoryWeeklySpend(lookbackStart, to)
            val surges        = detectSurges(weeklyData, cats)
            emit(
                AnalyticsUiState(
                    timeframe     = timeframe,
                    dailySpend    = daily,
                    categorySpend = catSpend.sortedByDescending { it.total },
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
            val avgPrior  = priorVals.average()
            if (avgPrior > 0 && latest > avgPrior * 1.5) {
                val pct  = ((latest - avgPrior) / avgPrior * 100).toInt()
                val name = catById[catId]?.name ?: return@forEach
                surges += SurgeCategory(catId, name, pct)
            }
        }
        return surges.sortedByDescending { it.pctIncrease }
    }
}
