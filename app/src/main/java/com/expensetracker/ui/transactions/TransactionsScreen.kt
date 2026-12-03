package com.expensetracker.ui.transactions

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    onTransactionClick: (Long) -> Unit,
    vm: TransactionsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val catById = state.categories.associateBy { it.id }
    var sheetTxId by remember { mutableStateOf<Long?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.recategorizeMessage.collectLatest { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    val isMultiSelect = state.selectedIds.isNotEmpty()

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
                        IconButton(onClick = { vm.deleteSelected() }) {
                            Icon(Icons.Filled.Delete, "Delete selected",
                                tint = MaterialTheme.colorScheme.error)
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            // ── Timeframe selector ────────────────────────────────────────────
            item(key = "timeframe_selector") {
                TimeframeSelector(
                    selected  = state.timeframe,
                    onSelect  = { vm.setTimeframe(it) },
                    modifier  = Modifier.fillMaxWidth()
                )
            }

            // ── Category filter chips ─────────────────────────────────────────
            item(key = "category_filter") {
                Row(
                    modifier  = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.filterCategoryId == null,
                        onClick  = { vm.setFilter(null) },
                        label    = { Text("All") }
                    )
                    state.categories.forEach { cat ->
                        FilterChip(
                            selected = state.filterCategoryId == cat.id,
                            onClick  = { vm.setFilter(if (state.filterCategoryId == cat.id) null else cat.id) },
                            label    = { Text(cat.name) }
                        )
                    }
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
                                FormatUtils.formatDayHeader(epochMs),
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
                    TxListItem(
                        tx         = tx,
                        category   = catById[tx.categoryId],
                        isSelected = isSelected,
                        onClick    = {
                            if (isMultiSelect) vm.toggleSelect(tx.id)
                            else sheetTxId = tx.id
                        },
                        onLongClick = { vm.toggleSelect(tx.id) }
                    )
                    HorizontalDivider(thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }

            if (state.groupedByDay.isEmpty() && !state.isLoading) {
                item(key = "empty_state") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No transactions for ${state.timeframe.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // ── Detail bottom sheet ───────────────────────────────────────────────────
    sheetTxId?.let { txId ->
        val tx = state.groupedByDay.values.flatten().firstOrNull { it.id == txId }
        if (tx != null) {
            TransactionDetailSheet(
                tx             = tx,
                category       = catById[tx.categoryId],
                categories     = state.categories,
                onDismiss      = { sheetTxId = null },
                onDelete       = {
                    vm.deleteTransaction(txId)
                    sheetTxId = null
                },
                onRecategorize = { categoryId, learnRule ->
                    vm.recategorize(
                        txId      = txId,
                        categoryId = categoryId,
                        merchant   = tx.merchant,
                        learnRule  = learnRule
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TxListItem(
    tx: TransactionEntity,
    category: CategoryEntity?,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ui = if (category != null) categoryUi(category.iconKey, category.colorHex) else null
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                else Color.Transparent
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier         = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    (ui?.color ?: MaterialTheme.colorScheme.surfaceVariant).copy(alpha = 0.15f)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (ui != null) Icon(ui.icon, null, tint = ui.color, modifier = Modifier.size(22.dp))
            else Text("?", style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tx.merchant ?: "Unknown",
                style    = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
            Text(
                text  = category?.name ?: if (tx.needsReview) "Needs review" else "Uncategorised",
                style = MaterialTheme.typography.bodySmall,
                color = if (tx.needsReview) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
            Text(
                text       = (if (tx.isDebit) "- " else "+ ") + FormatUtils.formatInr(tx.amountPaise),
                style      = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color      = if (tx.isDebit) MaterialTheme.colorScheme.error
                             else MaterialTheme.colorScheme.tertiary
            )
            Text(
                text  = FormatUtils.formatTime(tx.occurredAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
