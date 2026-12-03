package com.expensetracker.ui.transactions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Timeframe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class TransactionsUiState(
    val timeframe: Timeframe                        = Timeframe.ThisMonth,
    val filterCategoryId: Long?                     = null,
    val groupedByDay: LinkedHashMap<String, List<TransactionEntity>> = LinkedHashMap(),
    /** Day key → spend in paise for the day header, from spend_view. */
    val daySpend: Map<String, Long>                 = emptyMap(),
    val categories: List<CategoryEntity>            = emptyList(),
    val selectedIds: Set<Long>                      = emptySet(),
    val isLoading: Boolean                          = true
)

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionsViewModel(app: Application) : AndroidViewModel(app) {

    private val container            = (app as ExpenseApp).container
    private val learnCategoryUseCase = container.learnCategoryUseCase

    private val _timeframe   = MutableStateFlow<Timeframe>(Timeframe.ThisMonth)
    private val _filterCat   = MutableStateFlow<Long?>(null)
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())

    /** Emits a one-shot message after recategorization (e.g. "3 similar transactions updated"). */
    private val _recategorizeMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val recategorizeMessage: SharedFlow<String> = _recategorizeMessage

    val uiState: StateFlow<TransactionsUiState> = combine(
        _timeframe, _filterCat, _selectedIds
    ) { timeframe, filterCat, selected ->
        Triple(timeframe, filterCat, selected)
    }.flatMapLatest { (timeframe, filterCat, selected) ->
        val (from, to) = timeframe.toRange()
        combine(
            container.transactionRepository.observeByDateRange(from, to),
            container.spendRepository.observeRows(from, to),
            container.categoryRepository.observeAll()
        ) { txs, spendRows, cats ->
            val filtered = if (filterCat != null) txs.filter { it.categoryId == filterCat } else txs
            val grouped  = LinkedHashMap(
                filtered
                    .sortedByDescending { it.occurredAt }
                    .groupBy { FormatUtils.toDayKey(it.occurredAt) }
            )
            TransactionsUiState(
                timeframe        = timeframe,
                filterCategoryId = filterCat,
                groupedByDay     = grouped,
                daySpend         = spendRows
                    .filter { it.kind == SpendView.KIND_SPEND && (filterCat == null || it.categoryId == filterCat) }
                    .groupBy { FormatUtils.toDayKey(it.occurredAt) }
                    .mapValues { (_, rows) -> rows.sumOf { it.amountPaise } },
                categories       = cats,
                selectedIds      = selected,
                isLoading        = false
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState())

    fun setTimeframe(tf: Timeframe) { _timeframe.value = tf }

    fun setFilter(categoryId: Long?) = viewModelScope.launch { _filterCat.value = categoryId }

    fun toggleSelect(id: Long) = viewModelScope.launch {
        _selectedIds.value = _selectedIds.value.let {
            if (id in it) it - id else it + id
        }
    }

    fun clearSelection() = viewModelScope.launch { _selectedIds.value = emptySet() }

    fun deleteSelected() = viewModelScope.launch {
        _selectedIds.value.forEach { container.transactionRepository.deleteById(it) }
        _selectedIds.value = emptySet()
    }

    fun deleteTransaction(id: Long) = viewModelScope.launch {
        container.transactionRepository.deleteById(id)
    }

    /**
     * Recategorise [txId] to [categoryId].
     *
     * If [learnRule] is true (the default), a USER_TAUGHT rule is created for
     * [merchant] → [categoryId] and applied retroactively to all existing
     * uncategorised transactions that share the same merchant.
     *
     * Emits a human-readable confirmation message via [recategorizeMessage].
     */
    fun recategorize(
        txId: Long,
        categoryId: Long,
        merchant: String?,
        learnRule: Boolean = true
    ) = viewModelScope.launch {
        val updated = learnCategoryUseCase.learnCategory(
            transactionId = txId,
            categoryId    = categoryId,
            merchant      = merchant,
            createRule    = learnRule
        )
        val msg = when {
            !learnRule         -> "Category updated"
            updated == 0       -> "Category saved — future transactions will match automatically"
            updated == 1       -> "Category saved — 1 similar transaction also updated"
            else               -> "Category saved — $updated similar transactions also updated"
        }
        _recategorizeMessage.emit(msg)
    }
}
