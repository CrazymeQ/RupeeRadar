package com.expensetracker.ui.transactions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.filter.TxFilter
import com.expensetracker.money.Money
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels

/** Search box + "Filters" + saved filters row (spec Phase 5). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TxFilterBar(
    filter: TxFilter,
    resultCount: Int,
    saved: Map<String, TxFilter>,
    accounts: List<AccountEntity>,
    onChange: (TxFilter) -> Unit,
    onSave: (String) -> Unit,
    onDeleteSaved: (String) -> Unit
) {
    var sheet by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = filter.text, onValueChange = { onChange(filter.copy(text = it)) },
                placeholder = { Text("Search merchant, note, #tag") }, singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (filter.text.isNotEmpty()) ({ IconButton(onClick = { onChange(filter.copy(text = "")) }) { Icon(Icons.Filled.Close, "Clear search") } }) else null,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            BadgedBox(badge = { if (filter.activeCount > 0) Badge { Text("${filter.activeCount}") } }) {
                FilledTonalIconButton(onClick = { sheet = true }) { Icon(Icons.Filled.FilterList, "Filters") }
            }
        }
        if (saved.isNotEmpty() || !filter.isEmpty) Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            saved.forEach { (name, f) ->
                FilterChip(selected = f == filter, onClick = { onChange(if (f == filter) TxFilter() else f) }, label = { Text(name) })
            }
            if (!filter.isEmpty) {
                AssistChip(onClick = { naming = true }, label = { Text("Save filter") })
                AssistChip(onClick = { onChange(TxFilter()) }, label = { Text("Clear") })
                Text("$resultCount found", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (sheet) TxFilterSheet(filter, accounts, onApply = { onChange(it); sheet = false }, onDismiss = { sheet = false },
        savedNames = saved.keys.toList(), onDeleteSaved = { confirmDelete = it })
    if (naming) NameDialog(onSave = { onSave(it); naming = false }, onDismiss = { naming = false })
    confirmDelete?.let { n ->
        AlertDialog(onDismissRequest = { confirmDelete = null }, title = { Text("Delete \"$n\"?") },
            confirmButton = { TextButton(onClick = { onDeleteSaved(n); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } })
    }
}

@Composable
private fun NameDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Save filter") },
        text = { OutlinedTextField(name, { name = it.take(30) }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TxFilterSheet(
    initial: TxFilter, accounts: List<AccountEntity>, onApply: (TxFilter) -> Unit, onDismiss: () -> Unit,
    savedNames: List<String>, onDeleteSaved: (String) -> Unit
) {
    var f by remember { mutableStateOf(initial) }
    var minText by remember { mutableStateOf(f.minPaise?.let(Money::toPlainRupees).orEmpty()) }
    var maxText by remember { mutableStateOf(f.maxPaise?.let(Money::toPlainRupees).orEmpty()) }
    var dateDialog by remember { mutableStateOf<String?>(null) }
    val day = 86_400_000L

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Filters", style = MaterialTheme.typography.titleLarge)

            Text("Amount (₹)", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val kb = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                OutlinedTextField(minText, { v -> minText = v.filter { it.isDigit() || it == '.' } }, label = { Text("Min") },
                    singleLine = true, keyboardOptions = kb, modifier = Modifier.weight(1f))
                OutlinedTextField(maxText, { v -> maxText = v.filter { it.isDigit() || it == '.' } }, label = { Text("Max") },
                    singleLine = true, keyboardOptions = kb, modifier = Modifier.weight(1f))
            }

            Text("Dates (overrides the period tabs)", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { dateDialog = "from" }) { Text(f.fromMs?.let { "From " + FormatUtils.formatFullDate(it) } ?: "From") }
                OutlinedButton(onClick = { dateDialog = "to" }) { Text(f.toMs?.let { "To " + FormatUtils.formatFullDate(it) } ?: "To") }
                if (f.hasDateRange) TextButton(onClick = { f = f.copy(fromMs = null, toMs = null) }) { Text("Clear") }
            }

            Text("Type", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TxnType.entries.forEach { t ->
                    FilterChip(t in f.types, { f = f.copy(types = f.types.toggle(t)) }, { Text(Labels.type(t)) })
                }
            }
            Text("Method", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PaymentMethod.entries.forEach { m ->
                    FilterChip(m in f.methods, { f = f.copy(methods = f.methods.toggle(m)) }, { Text(Labels.method(m)) })
                }
            }
            if (accounts.isNotEmpty()) {
                Text("Account", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    accounts.filter { !it.isHidden }.forEach { a ->
                        FilterChip(a.id in f.accountIds, { f = f.copy(accountIds = f.accountIds.toggle(a.id)) },
                            { Text(a.nickname ?: "${a.institution} ${if (a.last4.isNotEmpty()) "••${a.last4}" else ""}".trim()) })
                    }
                }
            }
            if (savedNames.isNotEmpty()) {
                Text("Saved filters (tap to delete)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    savedNames.forEach { n -> InputChip(false, { onDeleteSaved(n) }, { Text(n) }, trailingIcon = { Icon(Icons.Filled.Close, "Delete", Modifier.size(16.dp)) }) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onApply(TxFilter(text = initial.text)) }, modifier = Modifier.weight(1f)) { Text("Reset") }
                Button(onClick = {
                    onApply(f.copy(minPaise = Money.parseToPaise(minText)?.takeIf { it > 0 }, maxPaise = Money.parseToPaise(maxText)?.takeIf { it > 0 }))
                }, modifier = Modifier.weight(1f)) { Text("Apply") }
            }
        }
    }
    when (dateDialog) {
        "from" -> DateDialog(f.fromMs ?: System.currentTimeMillis(), { f = f.copy(fromMs = startOfDay(it)) }, { dateDialog = null })
        "to"   -> DateDialog(f.toMs ?: System.currentTimeMillis(), { f = f.copy(toMs = startOfDay(it) + day - 1) }, { dateDialog = null })
    }
}

private fun <T> Set<T>.toggle(v: T) = if (v in this) this - v else this + v

private fun startOfDay(ms: Long): Long = java.util.Calendar.getInstance().apply {
    timeInMillis = ms; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis
