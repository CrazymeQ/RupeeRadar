package com.expensetracker.ui.transactions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.filter.SpendDrill
import com.expensetracker.data.usecase.SplitRules
import com.expensetracker.ui.common.CategoryChangeFlow
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels
import com.expensetracker.ui.util.Timeframe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class TransactionsUiState(
    val timeframe: Timeframe                        = Timeframe.ThisMonth,
    val filterCategoryId: Long?                     = null,
    /** Top-level rows only; split children are shown inside their parent. */
    val groupedByDay: LinkedHashMap<String, List<TransactionEntity>> = LinkedHashMap(),
    /** Parent id → split children (rows in the current range). */
    val childrenByParent: Map<Long, List<TransactionEntity>> = emptyMap(),
    /** Day key → spend in paise for the day header, from spend_view. */
    val daySpend: Map<String, Long>                 = emptyMap(),
    val categories: List<CategoryEntity>            = emptyList(),
    val accounts: List<AccountEntity>               = emptyList(),
    val selectedIds: Set<Long>                      = emptySet(),
    /** Search text + filters (Phase 5); a date range in it overrides [timeframe]. */
    val filter: com.expensetracker.data.filter.TxFilter = com.expensetracker.data.filter.TxFilter(),
    val resultCount: Int                            = 0,
    /** Set when opened from Home's graph: only the rows behind that number are listed. */
    val drill: SpendDrill?                          = null,
    /** Net spend of the listed drill rows, from spend_view. */
    val drillSpend: Long                            = 0L,
    val isLoading: Boolean                          = true
) {
    fun find(id: Long): TransactionEntity? = groupedByDay.values.firstNotNullOfOrNull { day -> day.firstOrNull { it.id == id } }
}

/** One-shot snackbar; [undo] adds an "Undo" action. */
data class TxMessage(val text: String, val undo: (() -> Unit)? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class TransactionsViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as ExpenseApp).container
    private val editor    = container.transactionEditor

    private val _timeframe   = MutableStateFlow<Timeframe>(Timeframe.ThisMonth)
    private val _filterCat   = MutableStateFlow<Long?>(null)
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _txFilter    = MutableStateFlow(com.expensetracker.data.filter.TxFilter())
    private val _drill       = MutableStateFlow<SpendDrill?>(null)
    val savedFilters = container.savedFilters.all

    /** Split part id → person who owes it (open lend entries), for the split dialog. */
    val owedBySource: StateFlow<Map<Long, String>> = container.ledgerService.observeAll()
        .map { list -> list.filter { it.settledAt == null && it.sourceTxnId != null }.associate { it.sourceTxnId!! to it.person } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Category change → "Always categorize?" sheet → Undo snackbar. */
    val categoryChange = CategoryChangeFlow(container.learnCategoryUseCase, viewModelScope)

    private val _messages = MutableSharedFlow<TxMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<TxMessage> = _messages

    private data class Params(val timeframe: Timeframe, val filterCat: Long?, val selected: Set<Long>,
                              val f: com.expensetracker.data.filter.TxFilter, val drill: SpendDrill? = null)

    val uiState: StateFlow<TransactionsUiState> = combine(
        _timeframe, _filterCat, _selectedIds, _txFilter, com.expensetracker.data.cycle.MonthCycle.startDay
    ) { timeframe, filterCat, selected, f, _ ->
        Params(timeframe, filterCat, selected, f)
    }.combine(_drill) { params, drill -> params.copy(drill = drill) }
        .flatMapLatest { (timeframe, filterCat, selected, f, drill) ->
        val (from, to) = if (f.hasDateRange) (f.fromMs ?: 0L) to (f.toMs ?: Long.MAX_VALUE) else timeframe.toRange()
        combine(
            container.transactionRepository.observeByDateRange(from, to),
            container.spendRepository.observeRows(from, to),
            container.categoryRepository.observeAll(),
            container.accountRepository.observeAll()
        ) { txs, spendRows, cats, accounts ->
            val (children, topLevel) = txs.partition { it.parentId != null }
            val drillRows = drill?.rows(spendRows, com.expensetracker.data.organize.CategoryTree.parentMap(cats))
            val drillIds = drillRows?.map { it.id }?.toSet()
            val filtered = topLevel.filter { tx ->
                (filterCat == null || tx.categoryId == filterCat) && f.matches(tx) &&
                    // A split payment is listed if any of its parts is behind the number.
                    (drillIds == null || tx.id in drillIds || children.any { it.parentId == tx.id && it.id in drillIds })
            }
            // Day totals still come from spend_view rows — only restricted to the rows shown.
            val shownIds = filtered.map { it.id }.toSet().let { ids -> ids + children.filter { it.parentId in ids }.map { it.id } }
            val grouped  = LinkedHashMap(
                filtered
                    .sortedByDescending { it.occurredAt }
                    .groupBy { FormatUtils.toDayKey(it.occurredAt) }
            )
            TransactionsUiState(
                timeframe        = timeframe,
                filterCategoryId = filterCat,
                groupedByDay     = grouped,
                childrenByParent = children.groupBy { it.parentId!! },
                daySpend         = spendRows
                    .filter { it.kind == SpendView.KIND_SPEND && it.id in shownIds && (drillIds == null || it.id in drillIds) }
                    .groupBy { FormatUtils.toDayKey(it.occurredAt) }
                    .mapValues { (_, rows) -> rows.sumOf { it.amountPaise } },
                categories       = cats,
                accounts         = accounts,
                selectedIds      = selected.intersect(topLevel.map { it.id }.toSet()),
                filter           = f,
                resultCount      = filtered.size,
                drill            = drill,
                drillSpend       = drillRows.orEmpty().filter { it.id in shownIds }.sumOf { it.amountPaise },
                isLoading        = false
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState())

    fun setTimeframe(tf: Timeframe) { _drill.value = null; _timeframe.value = tf }

    fun setFilter(categoryId: Long?) { _filterCat.value = categoryId }

    /** Search narrows a graph selection; choosing other dates replaces it. */
    fun setTxFilter(f: com.expensetracker.data.filter.TxFilter) {
        if (f.hasDateRange) _drill.value = null
        _txFilter.value = f
    }

    /** From Home's graph: that period and category, with every other filter cleared. */
    fun showDrill(drill: SpendDrill) {
        _txFilter.value = com.expensetracker.data.filter.TxFilter()
        _filterCat.value = null
        _selectedIds.value = emptySet()
        _timeframe.value = Timeframe.Custom(drill.from, drill.to)
        _drill.value = drill
    }

    /** Drops the graph selection and returns to the normal list. */
    fun clearDrill() { _drill.value = null; _timeframe.value = Timeframe.ThisMonth }
    fun saveFilter(name: String) = container.savedFilters.save(name, _txFilter.value)
    fun deleteSavedFilter(name: String) = container.savedFilters.delete(name)

    fun toggleSelect(id: Long) {
        _selectedIds.value = _selectedIds.value.let { if (id in it) it - id else it + id }
    }

    fun clearSelection() { _selectedIds.value = emptySet() }

    // ── Category (single + bulk) ─────────────────────────────────────────────

    fun recategorize(ids: Collection<Long>, categoryId: Long) {
        categoryChange.begin(ids.toList(), categoryId)
        clearSelection()
    }

    // ── Edit sheet ───────────────────────────────────────────────────────────

    /** Saves field edits; a changed category then goes through the learning prompt. */
    fun save(original: TransactionEntity, edited: TransactionEntity) = viewModelScope.launch {
        editor.save(original, edited.copy(categoryId = original.categoryId))
        val newCat = edited.categoryId
        if (newCat != null && newCat != original.categoryId) categoryChange.begin(listOf(original.id), newCat)
        else _messages.emit(TxMessage("Saved"))
    }

    fun split(parent: TransactionEntity, parts: List<SplitRules.Part>) = viewModelScope.launch {
        val error = editor.split(parent, parts)
        _messages.emit(TxMessage(error ?: "Split into ${parts.size} parts"))
    }

    fun removeSplit(parent: TransactionEntity) = viewModelScope.launch {
        editor.removeSplit(parent); _messages.emit(TxMessage("Split removed"))
    }

    fun markRecurring(tx: TransactionEntity, item: com.expensetracker.data.db.RecurringEntity) = viewModelScope.launch {
        editor.markRecurring(tx, item); _messages.emit(TxMessage("Tracking ${item.label} monthly"))
    }

    fun unmarkRecurring(tx: TransactionEntity) = viewModelScope.launch {
        editor.unmarkRecurring(tx); _messages.emit(TxMessage("No longer recurring"))
    }

    fun link(tx: TransactionEntity, other: TransactionEntity?) = viewModelScope.launch {
        editor.link(tx, other)
        _messages.emit(TxMessage(if (other == null) "Unlinked" else "Linked"))
    }

    suspend fun linkCandidates(tx: TransactionEntity): List<TransactionEntity> = editor.linkCandidates(tx)

    suspend fun getById(id: Long): TransactionEntity? = container.transactionRepository.getById(id)

    // ── Bulk / quick actions ─────────────────────────────────────────────────

    fun setExcluded(ids: Collection<Long>, excluded: Boolean) = viewModelScope.launch {
        editor.setExcluded(ids, excluded)
        _messages.emit(TxMessage(if (excluded) "Excluded from stats" else "Included in stats") {
            viewModelScope.launch { editor.setExcluded(ids, !excluded) }
        })
        clearSelection()
    }

    fun setType(ids: Collection<Long>, type: TxnType) = viewModelScope.launch {
        editor.setType(ids, type)
        _messages.emit(TxMessage("Type set to ${Labels.type(type)}"))
        clearSelection()
    }

    suspend fun duplicateCandidates(tx: TransactionEntity): List<TransactionEntity> = editor.duplicateCandidates(tx)

    /** "These are duplicates": keep [keep], delete [duplicate], Undo restores it. */
    fun mergeDuplicate(keep: TransactionEntity, duplicate: TransactionEntity) = viewModelScope.launch {
        val deleted = editor.mergeDuplicate(keep, duplicate)
        _messages.emit(TxMessage("Duplicate removed") { viewModelScope.launch { editor.restore(deleted) } })
    }

    fun delete(ids: Collection<Long>) = viewModelScope.launch {
        val deleted = editor.delete(ids)
        clearSelection()
        val n = deleted.rows.count { it.parentId == null }
        _messages.emit(TxMessage(if (n == 1) "Transaction deleted" else "$n transactions deleted") {
            viewModelScope.launch { editor.restore(deleted) }
        })
    }
}
