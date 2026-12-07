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
import com.expensetracker.data.filter.SearchSuggestions
import com.expensetracker.data.filter.SearchTerm
import com.expensetracker.data.filter.Suggestion
import com.expensetracker.data.filter.SortOrder
import com.expensetracker.data.filter.SpendDrill
import com.expensetracker.data.usecase.SplitRules
import com.expensetracker.ui.common.CategoryChangeFlow
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels
import com.expensetracker.ui.util.Timeframe
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class TransactionsUiState(
    val timeframe: Timeframe                        = Timeframe.ThisMonth,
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
    /** Period a search is narrowed to; null = all dates. */
    val searchPeriod: Timeframe?                    = null,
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
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _txFilter    = MutableStateFlow(com.expensetracker.data.filter.TxFilter())
    private val _drill       = MutableStateFlow<SpendDrill?>(null)

    private val _searchPeriod = MutableStateFlow<Timeframe?>(null)

    /** Search box text as Compose state: a text field must see each keystroke at once. */
    var query by mutableStateOf("")
        private set
    val savedFilters = container.savedFilters.all

    /** Split part id → person who owes it (open lend entries), for the split dialog. */
    val owedBySource: StateFlow<Map<Long, String>> = container.ledgerService.observeAll()
        .map { list -> list.filter { it.settledAt == null && it.sourceTxnId != null }.associate { it.sourceTxnId!! to it.person } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Category change → "Always categorize?" sheet → Undo snackbar. */
    val categoryChange = CategoryChangeFlow(container.learnCategoryUseCase, viewModelScope)

    private val _messages = MutableSharedFlow<TxMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<TxMessage> = _messages

    private data class Params(val timeframe: Timeframe, val selected: Set<Long>,
                              val f: com.expensetracker.data.filter.TxFilter, val drill: SpendDrill? = null,
                              val searchPeriod: Timeframe? = null)

    val uiState: StateFlow<TransactionsUiState> = combine(
        _timeframe, _selectedIds, _txFilter, com.expensetracker.data.cycle.MonthCycle.startDay
    ) { timeframe, selected, f, _ ->
        Params(timeframe, selected, f)
    }.combine(_drill) { params, drill -> params.copy(drill = drill) }
        .combine(_searchPeriod) { params, period -> params.copy(searchPeriod = period) }
        .flatMapLatest { (timeframe, selected, f, drill, searchPeriod) ->
        val (from, to) = when {
            f.hasDateRange -> (f.fromMs ?: 0L) to (f.toMs ?: Long.MAX_VALUE)
            // A search looks through everything until a period is chosen for it; a graph selection stays put.
            f.text.isNotBlank() && drill == null -> searchPeriod?.toRange() ?: (0L to Long.MAX_VALUE)
            else -> timeframe.toRange()
        }
        combine(
            container.transactionRepository.observeByDateRange(from, to),
            container.spendRepository.observeRows(from, to),
            container.categoryRepository.observeAll(),
            container.accountRepository.observeAll()
        ) { txs, spendRows, cats, accounts ->
            val (children, topLevel) = txs.partition { it.parentId != null }
            val drillRows = drill?.rows(spendRows, com.expensetracker.data.organize.CategoryTree.parentMap(cats))
            val drillIds = drillRows?.map { it.id }?.toSet()
            val parentOf = com.expensetracker.data.organize.CategoryTree.parentMap(cats)
            val names = cats.associate { it.id to com.expensetracker.data.organize.CategoryTree.displayName(it, cats) }
            // Everything else a row can be searched by: how it was paid, its account and bank.
            val accountLabels = com.expensetracker.data.filter.AccountChoices.of(accounts)
                .flatMap { c -> c.ids.map { it to c.label } }.toMap()
            val byId = accounts.associateBy { it.id }
            fun found(tx: TransactionEntity): Boolean {
                val account = byId[tx.accountId]
                return f.matches(
                    tx, names[tx.categoryId] ?: "Uncategorised", parentOf,
                    words = listOfNotNull(
                        Labels.method(tx.method).takeIf { tx.method != com.expensetracker.data.db.PaymentMethod.UNKNOWN },
                        Labels.type(tx.type), accountLabels[tx.accountId], account?.nickname,
                        account?.let { com.expensetracker.data.filter.AccountChoices.bankName(it.institution) },
                    ),
                    digits = listOfNotNull(account?.last4),
                )
            }
            val filtered = topLevel.filter { tx ->
                // A split payment is also found through any of its parts.
                (found(tx) || children.any { it.parentId == tx.id && found(it) }) &&
                    // A split payment is listed if any of its parts is behind the number.
                    (drillIds == null || tx.id in drillIds || children.any { it.parentId == tx.id && it.id in drillIds })
            }
            // Day totals still come from spend_view rows — only restricted to the rows shown.
            val shownIds = filtered.map { it.id }.toSet().let { ids -> ids + children.filter { it.parentId in ids }.map { it.id } }
            // By amount, days no longer mean anything: one list under one header.
            val byAmount = when (f.sort) {
                SortOrder.NEWEST -> null
                SortOrder.HIGHEST -> filtered.sortedWith(compareByDescending<TransactionEntity> { it.amountPaise }.thenByDescending { it.occurredAt })
                SortOrder.LOWEST -> filtered.sortedWith(compareBy<TransactionEntity> { it.amountPaise }.thenByDescending { it.occurredAt })
            }
            val grouped  = LinkedHashMap(
                if (byAmount != null) (if (byAmount.isEmpty()) emptyMap() else mapOf(f.sort.label to byAmount))
                else filtered
                    .sortedByDescending { it.occurredAt }
                    .groupBy { FormatUtils.toDayKey(it.occurredAt) }
            )
            TransactionsUiState(
                timeframe        = timeframe,
                groupedByDay     = grouped,
                childrenByParent = children.groupBy { it.parentId!! },
                daySpend         = spendRows
                    .filter { it.kind == SpendView.KIND_SPEND && it.id in shownIds && (drillIds == null || it.id in drillIds) }
                    .groupBy { if (byAmount != null) f.sort.label else FormatUtils.toDayKey(it.occurredAt) }
                    .mapValues { (_, rows) -> rows.sumOf { it.amountPaise } },
                categories       = cats,
                accounts         = accounts,
                selectedIds      = selected.intersect(topLevel.map { it.id }.toSet()),
                filter           = f,
                searchPeriod     = searchPeriod,
                resultCount      = filtered.size,
                drill            = drill,
                drillSpend       = drillRows.orEmpty().filter { it.id in shownIds }.sumOf { it.amountPaise },
                isLoading        = false
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TransactionsUiState())

    /** Everything searchable in the user's entries (all dates), most used counted. */
    private val searchTerms: Flow<List<SearchTerm>> = combine(
        container.transactionRepository.observeAll(),
        container.categoryRepository.observeAll(),
        container.accountRepository.observeAll()
    ) { txs, cats, accounts ->
        fun terms(kind: String, labels: List<String>) =
            labels.groupBy { it.trim().lowercase() }.map { (_, same) -> SearchTerm(same.first().trim(), kind, same.size) }
        val byCategory = cats.associate { it.id to it.name }
        val byAccount = com.expensetracker.data.filter.AccountChoices.of(accounts)
            .flatMap { c -> c.ids.map { it to c.label } }.toMap()
        terms("Name", txs.mapNotNull { it.merchant?.takeIf(String::isNotBlank) }) +
            terms("Category", txs.mapNotNull { byCategory[it.categoryId] }) +
            terms("Paid by", txs.filter { it.method != com.expensetracker.data.db.PaymentMethod.UNKNOWN }.map { Labels.method(it.method) }) +
            terms("Account", txs.mapNotNull { byAccount[it.accountId] })
    }

    /** Completions for what is in the search box. */
    val suggestions: StateFlow<List<Suggestion>> =
        combine(searchTerms, _txFilter.map { it.text }.distinctUntilChanged()) { terms, text -> SearchSuggestions.of(text, terms) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** While searching this narrows the search; otherwise it is the list's period. */
    fun setTimeframe(tf: Timeframe) {
        val f = _txFilter.value
        if (f.hasDateRange) apply(f.copy(fromMs = null, toMs = null))
        if (_txFilter.value.text.isNotBlank()) {
            // Picking dates replaces a graph selection; the list's own period goes back to normal.
            if (_drill.value != null) { _drill.value = null; _timeframe.value = Timeframe.ThisMonth }
            _searchPeriod.value = tf
        } else { _drill.value = null; _timeframe.value = tf }
    }

    fun searchAllDates() {
        val f = _txFilter.value
        if (f.hasDateRange) apply(f.copy(fromMs = null, toMs = null))
        _searchPeriod.value = null
    }

    /** Search narrows a graph selection; choosing other dates replaces it. */
    fun setTxFilter(f: com.expensetracker.data.filter.TxFilter) {
        if (f.hasDateRange) _drill.value = null
        apply(f)
    }

    fun search(text: String) = apply(_txFilter.value.copy(text = text))

    private fun apply(f: com.expensetracker.data.filter.TxFilter) {
        if (f.text.isBlank()) _searchPeriod.value = null // the next search starts on all dates
        query = f.text
        _txFilter.value = f
    }

    /** From Home's graph: that period and category, with every other filter cleared. */
    fun showDrill(drill: SpendDrill) {
        apply(com.expensetracker.data.filter.TxFilter())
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

    fun delete(ids: Collection<Long>) = viewModelScope.launch {
        val deleted = editor.delete(ids)
        clearSelection()
        val n = deleted.rows.count { it.parentId == null }
        _messages.emit(TxMessage(if (n == 1) "Transaction deleted" else "$n transactions deleted") {
            viewModelScope.launch { editor.restore(deleted) }
        })
    }
}
