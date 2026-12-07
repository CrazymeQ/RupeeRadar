package com.expensetracker.ui.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.filter.AccountChoices
import com.expensetracker.data.filter.SortOrder
import com.expensetracker.data.filter.TxFilter
import com.expensetracker.data.filter.TypeGroup
import com.expensetracker.data.organize.CategoryTree
import com.expensetracker.money.Money
import com.expensetracker.ui.util.Labels

/**
 * The filter panel: one line per choice, each opening a list, and the amount typed as a
 * lower and upper limit. Everything applies as it is chosen; the button only closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TxFilterSheet(
    filter: TxFilter, resultCount: Int, saved: Map<String, TxFilter>,
    categories: List<CategoryEntity>, accounts: List<AccountEntity>,
    onChange: (TxFilter) -> Unit, onSave: (String) -> Unit, onDeleteSaved: (String) -> Unit, onDismiss: () -> Unit,
) {
    var naming by remember { mutableStateOf(false) }
    val accountChoices = remember(accounts) { AccountChoices.of(accounts) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Sort and filter", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (filter.activeCount > 0) TextButton(onClick = { onChange(TxFilter(text = filter.text)) }) { Text("Clear all") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (saved.isNotEmpty()) PickRow(
                    "Saved filter", saved.entries.firstOrNull { it.value == filter }?.key ?: "None",
                    saved.keys.map { name -> Option(name, saved[name] == filter, onDelete = { onDeleteSaved(name) }) { onChange(saved.getValue(name)) } }
                )
                PickRow("Sort by", filter.sort.label, SortOrder.entries.map { s -> Option(s.label, filter.sort == s) { onChange(filter.copy(sort = s)) } })
                PickRow(
                    "Show", TypeGroup.of(filter.types)?.label ?: "Everything",
                    listOf(Option("Everything", filter.types.isEmpty()) { onChange(filter.copy(types = emptySet())) }) +
                        TypeGroup.entries.map { g -> Option(g.label, filter.types == g.types) { onChange(filter.copy(types = g.types)) } }
                )
                PickRow(
                    "Category", filter.categoryId?.let { categoryName(it, categories) } ?: "All",
                    listOf(Option("All", filter.categoryId == null) { onChange(filter.copy(categoryId = null)) }) +
                        (CategoryTree.ordered(categories).map { it.id } + TxFilter.UNCATEGORISED).map { id ->
                            Option(categoryName(id, categories), filter.categoryId == id) { onChange(filter.copy(categoryId = id)) }
                        }
                )
                if (accountChoices.isNotEmpty()) PickRow(
                    "Account", accountLabel(filter.accountIds, accounts) ?: "All",
                    listOf(Option("All", filter.accountIds.isEmpty()) { onChange(filter.copy(accountIds = emptySet())) }) +
                        accountChoices.map { c -> Option(c.label, filter.accountIds == c.ids) { onChange(filter.copy(accountIds = c.ids)) } }
                )
                PickRow(
                    "Paid by", if (filter.methods.isEmpty()) "Any" else filter.methods.joinToString { Labels.method(it) },
                    listOf(Option("Any", filter.methods.isEmpty()) { onChange(filter.copy(methods = emptySet())) }) +
                        PaymentMethod.entries.filter { it != PaymentMethod.UNKNOWN }.map { m ->
                            Option(Labels.method(m), filter.methods == setOf(m)) { onChange(filter.copy(methods = setOf(m))) }
                        }
                )
                AmountLimits(filter, onChange)
                if (filter.activeCount > 0) TextButton(onClick = { naming = true }) { Text("Save this filter") }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Show $resultCount result${if (resultCount != 1) "s" else ""}")
            }
        }
    }
    if (naming) NameDialog(onSave = { onSave(it); naming = false }, onDismiss = { naming = false })
}

private class Option(val label: String, val selected: Boolean, val onDelete: (() -> Unit)? = null, val onPick: () -> Unit)

/** "Category ........ Food ▾"; tapping the line opens its list. */
@Composable
private fun PickRow(title: String, value: String, options: List<Option>) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { open = true }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(value, Modifier.weight(1f).padding(start = 16.dp), textAlign = TextAlign.End, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Filled.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o.label) },
                        onClick = { o.onPick(); open = false },
                        leadingIcon = { if (o.selected) Icon(Icons.Filled.Check, "Selected") },
                        trailingIcon = o.onDelete?.let { delete ->
                            { IconButton(onClick = { delete(); open = false }) { Icon(Icons.Filled.Close, "Delete ${o.label}") } }
                        }
                    )
                }
            }
        }
    }
    HorizontalDivider(thickness = 0.5.dp)
}

/** Lower and upper limit in rupees, either one optional. */
@Composable
private fun AmountLimits(filter: TxFilter, onChange: (TxFilter) -> Unit) {
    fun text(paise: Long?) = paise?.let { Money.toPlainRupees(it).removeSuffix(".00") }.orEmpty()
    fun paise(text: String) = Money.parseToPaise(text)?.takeIf { it > 0 }
    var min by remember { mutableStateOf(text(filter.minPaise)) }
    var max by remember { mutableStateOf(text(filter.maxPaise)) }
    // Follow outside changes (Clear all, a saved filter) without rewriting what is being typed.
    LaunchedEffect(filter.minPaise) { if (paise(min) != filter.minPaise) min = text(filter.minPaise) }
    LaunchedEffect(filter.maxPaise) { if (paise(max) != filter.maxPaise) max = text(filter.maxPaise) }
    fun clean(v: String) = v.filter { it.isDigit() || it == '.' }.take(12)
    val reversed = filter.minPaise != null && filter.maxPaise != null && filter.minPaise > filter.maxPaise
    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(min, { v -> min = clean(v); onChange(filter.copy(minPaise = paise(min))) },
            label = { Text("Min ₹") }, singleLine = true, keyboardOptions = keyboard, isError = reversed, modifier = Modifier.weight(1f))
        OutlinedTextField(max, { v -> max = clean(v); onChange(filter.copy(maxPaise = paise(max))) },
            label = { Text("Max ₹") }, singleLine = true, keyboardOptions = keyboard, isError = reversed, modifier = Modifier.weight(1f))
    }
    if (reversed) Text("Min is more than max", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun NameDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Save filter") },
        text = { OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
