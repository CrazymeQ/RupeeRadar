package com.expensetracker.ui.transactions

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.ReceiptLong
import com.expensetracker.ui.util.Labels
import com.expensetracker.ui.common.CategoryChangeEffects
import com.expensetracker.data.db.TxnType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Category
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.isDebit
import com.expensetracker.ui.common.TimeframeSelector
import com.expensetracker.ui.common.categoryUi
import com.expensetracker.ui.util.FormatUtils

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    onTransactionClick: (Long) -> Unit,
    drill: com.expensetracker.data.filter.SpendDrill? = null,
    onDrillApplied: () -> Unit = {},
    onBack: () -> Unit = {},
    vm: TransactionsViewModel = viewModel()
) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(drill) {
        if (drill != null) { vm.showDrill(drill); listState.scrollToItem(0); onDrillApplied() }
    }
    val state by vm.uiState.collectAsState()
    val catById = state.categories.associateBy { it.id }
    var sheetTxId by remember { mutableStateOf<Long?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    CategoryChangeEffects(vm.categoryChange, snackbarHostState)
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            val r = snackbarHostState.showSnackbar(
                m.text, actionLabel = if (m.undo != null) "Undo" else null,
                duration = if (m.undo != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (r == SnackbarResult.ActionPerformed) m.undo?.invoke()
        }
    }
    var bulkDialog by remember { mutableStateOf<String?>(null) }

    val isMultiSelect = state.selectedIds.isNotEmpty()
    val sorted = state.filter.sort != com.expensetracker.data.filter.SortOrder.NEWEST
    // A new order starts at the top; returning to the tab keeps the place.
    var shownSort by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(state.filter.sort.name) }
    LaunchedEffect(state.filter.sort, state.isLoading) {
        if (!state.isLoading && shownSort != state.filter.sort.name) { shownSort = state.filter.sort.name; listState.scrollToItem(0) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (isMultiSelect) {
                TopAppBar(
                    title = { Text("${state.selectedIds.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { vm.clearSelection() }) {
                            Icon(Icons.Filled.Close, "Cancel selection")
                        }
                    },
                    actions = {
                        BulkActions(
                            onCategory = { bulkDialog = "category" },
                            onType     = { bulkDialog = "type" },
                            onExclude  = { vm.setExcluded(state.selectedIds, true) },
                            onInclude  = { vm.setExcluded(state.selectedIds, false) },
                            onDelete   = { vm.delete(state.selectedIds) }
                        )
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
        // Search and filters stay put above the list, so typing never loses the field.
        val saved by vm.savedFilters.collectAsState()
        val suggestions by vm.suggestions.collectAsState()
        TxFilterBar(vm.query, state.filter, state.resultCount, saved, state.categories, state.accounts, suggestions,
            inGraphSelection = state.drill != null,
            onQuery = vm::search, onChange = vm::setTxFilter, onSave = vm::saveFilter, onDeleteSaved = vm::deleteSavedFilter)
        LazyColumn(
            state          = listState,
            modifier       = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)   // clears the + button
        ) {
            // ── Selection made on Home's graph ────────────────────────────────
            state.drill?.let { d ->
                item(key = "drill_banner") {
                    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(d.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("${state.resultCount} payment${if (state.resultCount != 1) "s" else ""} · ${FormatUtils.formatInr(state.drillSpend)} spent",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            IconButton(onClick = vm::clearDrill) {
                                Icon(Icons.Filled.Close, "Show all transactions", tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            }

            // ── Period tabs, always there: a search starts on all dates ───────
            item(key = "timeframe_selector") {
                val searching = state.drill == null && vm.query.isNotBlank()
                Column {
                    TimeframeSelector(
                        selected = when {
                            state.filter.hasDateRange -> null
                            searching -> state.searchPeriod
                            else -> state.timeframe
                        },
                        onSelect = { vm.setTimeframe(it) },
                        modifier = Modifier.fillMaxWidth(),
                        onAllDates = if (searching) vm::searchAllDates else null
                    )
                    if (vm.query.isNotBlank() || state.filter.hasDateRange) Text(
                        "${state.resultCount} result${if (state.resultCount != 1) "s" else ""}",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // ── Grouped transactions ──────────────────────────────────────────
            state.groupedByDay.forEach { (dayKey, txs) ->
                val epochMs = txs.first().occurredAt
                stickyHeader(key = "header_$dayKey") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color    = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
                    ) {
                        Row(
                            modifier              = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                if (sorted) dayKey else FormatUtils.formatDayHeader(epochMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                FormatUtils.formatInr(state.daySpend[dayKey] ?: 0L),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(txs, key = { "tx_${it.id}" }) { tx ->
                    val isSelected = tx.id in state.selectedIds
                    SwipeRow(
                        excluded = tx.excludeFromStats, enabled = !isMultiSelect,
                        onDelete = { vm.delete(listOf(tx.id)) },
                        onToggleExclude = { vm.setExcluded(listOf(tx.id), !tx.excludeFromStats) }
                    ) {
                    TxListItem(
                        tx         = tx,
                        category   = catById[tx.categoryId],
                        splitCount = state.childrenByParent[tx.id]?.size ?: 0,
                        isSelected = isSelected,
                        onClick    = {
                            if (isMultiSelect) vm.toggleSelect(tx.id)
                            else sheetTxId = tx.id
                        },
                        onLongClick = { vm.toggleSelect(tx.id) },
                        showDate   = sorted
                    )
                    }
                    HorizontalDivider(thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }

            if (state.groupedByDay.isEmpty() && !state.isLoading) {
                item(key = "empty_state") {
                    val narrowed = !state.filter.isEmpty
                    com.expensetracker.ui.common.EmptyState(
                        icon  = Icons.Filled.ReceiptLong,
                        title = if (narrowed) "No matches" else "Nothing in ${state.timeframe.label}",
                        body  = if (narrowed) "Nothing fits this search and these filters."
                                else "Spends from your bank and UPI messages show up here on their own. Add a cash spend with +, or pick a longer period above.",
                        actionLabel = if (narrowed) "Clear search and filters" else null,
                        onAction = if (narrowed) ({ vm.setTxFilter(com.expensetracker.data.filter.TxFilter()) }) else null
                    )
                }
            }
        }
        }
    }

    // ── Edit sheet ────────────────────────────────────────────────────────────
    sheetTxId?.let { txId ->
        val tx = state.find(txId)
        if (tx == null) { sheetTxId = null; return@let }
        val linked by produceState<TransactionEntity?>(null, tx.linkedTxnId) {
            value = tx.linkedTxnId?.let { vm.getById(it) }
        }
        TransactionEditSheet(
            tx                 = tx,
            categories         = state.categories,
            accounts           = state.accounts,
            splitChildren      = state.childrenByParent[tx.id].orEmpty(),
            linkedTx           = linked,
            loadLinkCandidates = { vm.linkCandidates(tx) },
            onSave             = { edited -> vm.save(tx, edited); sheetTxId = null },
            onSplit            = { parts -> vm.split(tx, parts) },
            onRemoveSplit      = { vm.removeSplit(tx) },
            onLink             = { vm.link(tx, it) },
            onDelete           = { vm.delete(listOf(tx.id)); sheetTxId = null },
            onDismiss          = { sheetTxId = null },
            owedBy             = vm.owedBySource.collectAsState().value
        )
    }

    // ── Bulk dialogs ──────────────────────────────────────────────────────────
    when (bulkDialog) {
        "category" -> ChoiceDialog("Move ${state.selectedIds.size} to…", state.categories, { it.name },
            onPick = { vm.recategorize(state.selectedIds, it.id) }, onDismiss = { bulkDialog = null })
        "type" -> ChoiceDialog("Set type", TxnType.entries, Labels::type,
            onPick = { vm.setType(state.selectedIds, it) }, onDismiss = { bulkDialog = null })
    }
}

@Composable
private fun BulkActions(
    onCategory: () -> Unit, onType: () -> Unit, onExclude: () -> Unit, onInclude: () -> Unit, onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    IconButton(onClick = onCategory) { Icon(Icons.Filled.Category, "Change category") }
    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete selected", tint = MaterialTheme.colorScheme.error) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More actions") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Change type…") }, onClick = { menu = false; onType() })
            DropdownMenuItem(text = { Text("Exclude from stats") }, onClick = { menu = false; onExclude() })
            DropdownMenuItem(text = { Text("Include in stats") }, onClick = { menu = false; onInclude() })
        }
    }
}

@Composable
private fun <T> ChoiceDialog(title: String, options: List<T>, label: (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(options) { o ->
                    Text(label(o), Modifier.fillMaxWidth().clickable { onPick(o); onDismiss() }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TxListItem(
    tx: TransactionEntity,
    category: CategoryEntity?,
    splitCount: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** Show the date instead of the time, for lists that aren't grouped by day. */
    showDate: Boolean = false
) {
    val ui = if (category != null) categoryUi(category.iconKey, category.colorHex) else null
    val badge = Labels.badge(tx.type, tx.status)
    val large = com.expensetracker.ui.common.isLargeText()
    val amount: @Composable () -> Unit = {
            Text(
                text       = (if (tx.isDebit) "- " else "+ ") + FormatUtils.formatInr(tx.amountPaise),
                softWrap   = false,
                style      = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color      = when {
                    badge != null -> MaterialTheme.colorScheme.onSurfaceVariant      // neutral: not spend/income
                    tx.isDebit    -> com.expensetracker.ui.theme.SemDanger
                    else          -> com.expensetracker.ui.theme.SemSuccess
                }
            )
            Text(
                text  = if (showDate) FormatUtils.formatDayHeader(tx.occurredAt) else FormatUtils.formatTime(tx.occurredAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
    }
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = com.expensetracker.ui.common.A11yText.row(
                    tx.merchant, tx.isDebit, FormatUtils.formatInr(tx.amountPaise),
                    category?.name ?: if (tx.needsReview) "needs review" else "uncategorised",
                    if (showDate) FormatUtils.formatDayHeader(tx.occurredAt) else FormatUtils.formatTime(tx.occurredAt), badge,
                    listOfNotNull("split in $splitCount".takeIf { splitCount > 0 }, "excluded from stats".takeIf { tx.excludeFromStats },
                        "selected".takeIf { isSelected }).joinToString(", "))
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Select")
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                else Color.Transparent
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.expensetracker.ui.common.MerchantAvatar(tx.merchant, tx.merchantKey, ui?.icon, ui?.color)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tx.merchant ?: "Unknown",
                style    = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            val extra = listOfNotNull(
                if (splitCount > 0) "Split ·$splitCount" else null,
                if (tx.excludeFromStats) "Excluded" else null
            ).joinToString(" · ")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text  = (category?.name ?: if (tx.needsReview) "Needs review" else "Uncategorised") +
                            (if (extra.isNotEmpty()) " · $extra" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (tx.needsReview) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badge != null && !large) com.expensetracker.ui.common.TypeBadge(badge)
            }
            if (large) {
                if (badge != null) com.expensetracker.ui.common.TypeBadge(badge)
                amount()
            }
        }
        if (!large) Column(Modifier.padding(start = 8.dp), horizontalAlignment = androidx.compose.ui.Alignment.End) { amount() }
    }
}
