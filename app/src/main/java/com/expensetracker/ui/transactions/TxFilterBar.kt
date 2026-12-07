package com.expensetracker.ui.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.filter.AccountChoices
import com.expensetracker.data.filter.SortOrder
import com.expensetracker.data.filter.Suggestion
import com.expensetracker.data.filter.TxFilter
import com.expensetracker.data.filter.TypeGroup
import com.expensetracker.data.organize.CategoryTree
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels

/** The picked account as one name, however many stored rows it covers. */
internal fun accountLabel(ids: Set<Long>, accounts: List<AccountEntity>): String? =
    if (ids.isEmpty()) null
    else AccountChoices.of(accounts).firstOrNull { it.ids == ids }?.label ?: "${ids.size} accounts"

internal fun categoryName(id: Long, categories: List<CategoryEntity>) =
    if (id == TxFilter.UNCATEGORISED) "Uncategorised"
    else categories.firstOrNull { it.id == id }?.let { CategoryTree.displayName(it, categories) } ?: "Category"

/**
 * Search box and filter button, with what is applied shown underneath as chips that
 * remove themselves when tapped (docs/UI_REQUIREMENTS.md). [query] is passed apart from
 * [filter] so the text field updates the instant a key is typed.
 */
@Composable
fun TxFilterBar(
    query: String,
    filter: TxFilter,
    resultCount: Int,
    saved: Map<String, TxFilter>,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    suggestions: List<Suggestion>,
    inGraphSelection: Boolean,
    onQuery: (String) -> Unit,
    onChange: (TxFilter) -> Unit,
    onSave: (String) -> Unit,
    onDeleteSaved: (String) -> Unit,
) {
    var sheet by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    var typing by remember { mutableStateOf(false) }
    // Back leaves the search (and filters) for the plain list first. Inside a selection made
    // on Home's graph only the search is undone; the next Back returns Home.
    BackHandler(enabled = typing || query.isNotEmpty() || (!inGraphSelection && filter.activeCount > 0)) {
        focus.clearFocus()
        if (!inGraphSelection) onChange(TxFilter()) else if (query.isNotEmpty()) onQuery("")
    }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = onQuery,
                placeholder = { Text("Name, amount, date, account…", maxLines = 1) }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, "Clear search") } }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.weight(1f).onFocusChanged { typing = it.isFocused }
            )
            Spacer(Modifier.width(8.dp))
            BadgedBox(badge = { if (filter.activeCount > 0) Badge { Text("${filter.activeCount}") } }) {
                FilledTonalIconButton(onClick = { focus.clearFocus(); sheet = true }) { Icon(Icons.Filled.FilterList, "Filters") }
            }
        }
        // Names from the user's own entries that complete what is typed.
        if (typing && query.isNotBlank() && suggestions.isNotEmpty()) Surface(
            Modifier.fillMaxWidth().padding(top = 4.dp), shape = MaterialTheme.shapes.medium, tonalElevation = 3.dp
        ) {
            Column {
                suggestions.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onQuery(s.fill); focus.clearFocus() }
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.term.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text("${s.term.kind} · ${s.term.count}", Modifier.padding(start = 12.dp), maxLines = 1,
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (filter.activeCount > 0) Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            if (filter.sort != SortOrder.NEWEST) Applied(filter.sort.label) { onChange(filter.copy(sort = SortOrder.NEWEST)) }
            filter.categoryId?.let { Applied(categoryName(it, categories)) { onChange(filter.copy(categoryId = null)) } }
            if (filter.types.isNotEmpty()) Applied(TypeGroup.of(filter.types)?.label ?: filter.types.joinToString { Labels.type(it) }) {
                onChange(filter.copy(types = emptySet()))
            }
            filter.methods.forEach { m -> Applied(Labels.method(m)) { onChange(filter.copy(methods = filter.methods - m)) } }
            accountLabel(filter.accountIds, accounts)?.let { Applied(it) { onChange(filter.copy(accountIds = emptySet())) } }
            if (filter.minPaise != null || filter.maxPaise != null) {
                val low = filter.minPaise?.let(FormatUtils::formatInr)
                val high = filter.maxPaise?.let(FormatUtils::formatInr)
                Applied(if (low != null && high != null) "$low – $high" else low?.let { "From $it" } ?: "Up to $high") {
                    onChange(filter.copy(minPaise = null, maxPaise = null))
                }
            }
            if (filter.hasDateRange) Applied(listOfNotNull(filter.fromMs, filter.toMs).joinToString(" – ") { FormatUtils.formatFullDate(it).substringBefore(',') }) {
                onChange(filter.copy(fromMs = null, toMs = null))
            }
            TextButton(onClick = { onChange(TxFilter(text = query)) }) { Text("Clear all") }
        }
    }
    if (sheet) TxFilterSheet(
        filter, resultCount, saved, categories, accounts,
        onChange = onChange, onSave = onSave, onDeleteSaved = onDeleteSaved, onDismiss = { sheet = false }
    )
}

@Composable
private fun Applied(label: String, onRemove: () -> Unit) {
    InputChip(selected = true, onClick = onRemove, label = { Text(label, maxLines = 1) },
        trailingIcon = { Icon(Icons.Filled.Close, "Remove $label", Modifier.size(16.dp)) })
}

