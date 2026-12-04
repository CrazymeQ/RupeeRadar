package com.expensetracker.ui.organize

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.LedgerDirection
import com.expensetracker.data.db.LedgerEntryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.organize.LedgerMath
import com.expensetracker.money.Money
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.transactions.DateDialog
import com.expensetracker.ui.transactions.LinkDialog
import com.expensetracker.ui.util.FormatUtils

/** Lend & borrow (spec Phase 6): per-person balances, entries, settle with an optional repayment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(onBack: () -> Unit, vm: OrganizeViewModel = viewModel()) {
    val entries by vm.ledger.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf<LedgerEntryEntity?>(null) }
    var pickRepayment by remember { mutableStateOf<LedgerEntryEntity?>(null) }
    var person by remember { mutableStateOf<String?>(null) }
    val (owedToMe, iOwe) = LedgerMath.totals(entries)
    val people = LedgerMath.people(entries)

    Scaffold(
        topBar = { TopAppBar(title = { Text("Lend & borrow") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add entry") } }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Summary("Owed to you", owedToMe, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    Summary("You owe", iOwe, SemDanger, Modifier.weight(1f))
                }
            }
            if (entries.isEmpty()) item {
                Text("Track money you lent or borrowed. Add an entry with +, or in a split mark a part as \"owed to me by…\".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (people.isNotEmpty()) item {
                FlowRowPeople(people, person) { person = it }
            }
            val shown = entries.filter { person == null || it.person.trim().equals(person, true) }
            items(shown, key = { it.id }) { e -> EntryCard(e, onSettle = { settling = e }, onReopen = { vm.reopen(e) }, onDelete = { vm.deleteLedger(e) }) }
        }
    }
    if (adding) AddLedgerDialog(people.map { it.name }, onAdd = { p, d, a, at, n -> vm.addLedger(p, d, a, at, n); adding = false }, onDismiss = { adding = false })
    settling?.let { e ->
        var candidates by remember(e.id) { mutableStateOf<List<TransactionEntity>?>(null) }
        LaunchedEffect(e.id) { candidates = vm.repaymentCandidates(e) }
        AlertDialog(onDismissRequest = { settling = null }, title = { Text("Settle with ${e.person}") },
            text = { Text("Link the repayment transaction? It will no longer count as ${if (e.direction == LedgerDirection.LENT) "income" else "spend"}.") },
            confirmButton = { TextButton(onClick = { vm.settle(e, null); settling = null }) { Text("Settle without linking") } },
            dismissButton = { TextButton(onClick = { pickRepayment = e }) { Text("Link repayment") } })
        pickRepayment?.takeIf { it.id == e.id }?.let {
            LinkDialog(candidates, null, { tx -> vm.settle(e, tx); settling = null; pickRepayment = null },
                { pickRepayment = null }, title = "Repayment", emptyText = "No matching transactions in the next 90 days.",
                hint = "Same amount first.")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowPeople(people: List<LedgerMath.Person>, selected: String?, onSelect: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected == null, { onSelect(null) }, { Text("Everyone") })
        people.forEach { p ->
            val label = when { p.netPaise > 0 -> "owes you ${FormatUtils.formatInr(p.netPaise)}"; p.netPaise < 0 -> "you owe ${FormatUtils.formatInr(-p.netPaise)}"; else -> "settled" }
            FilterChip(selected.equals(p.name, true), { onSelect(if (selected.equals(p.name, true)) null else p.name) }, { Text("${p.name} · $label") })
        }
    }
}

@Composable
private fun Summary(label: String, paise: Long, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(FormatUtils.formatInr(paise), style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EntryCard(e: LedgerEntryEntity, onSettle: () -> Unit, onReopen: () -> Unit, onDelete: () -> Unit) {
    val lent = e.direction == LedgerDirection.LENT
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (lent) "${e.person} owes you" else "You owe ${e.person}", style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(FormatUtils.formatFullDate(e.occurredAt), e.note, "from a split".takeIf { e.sourceTxnId != null }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(FormatUtils.formatInr(e.amountPaise), style = MaterialTheme.typography.titleMedium,
                    color = if (e.settledAt != null) MaterialTheme.colorScheme.onSurfaceVariant else if (lent) MaterialTheme.colorScheme.primary else SemDanger)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.settledAt != null) {
                    Text("Settled ${FormatUtils.formatShortDate(e.settledAt)}" + if (e.settleTxnId != null) " · repayment linked" else "",
                        style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onReopen) { Text("Reopen") }
                } else {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    Button(onClick = onSettle) { Text("Mark settled") }
                }
            }
        }
    }
}

@Composable
private fun AddLedgerDialog(known: List<String>, onAdd: (String, LedgerDirection, Long, Long, String?) -> Unit, onDismiss: () -> Unit) {
    var person by remember { mutableStateOf("") }
    var lent by remember { mutableStateOf(true) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var at by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var date by remember { mutableStateOf(false) }
    val paise = Money.parseToPaise(amount)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("New entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(lent, { lent = true }, { Text("I lent") })
                    FilterChip(!lent, { lent = false }, { Text("I borrowed") })
                }
                OutlinedTextField(person, { person = it }, label = { Text(if (lent) "Lent to" else "Borrowed from") }, singleLine = true)
                known.filter { person.length >= 1 && it.startsWith(person, true) && !it.equals(person, true) }.take(3).forEach {
                    TextButton(onClick = { person = it }, contentPadding = PaddingValues(0.dp)) { Text(it) }
                }
                OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' } }, label = { Text("Amount (₹)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(note, { note = it }, label = { Text("Note") }, singleLine = true)
                TextButton(onClick = { date = true }) { Text(FormatUtils.formatFullDate(at)) }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(person, if (lent) LedgerDirection.LENT else LedgerDirection.BORROWED, paise!!, at, note) },
            enabled = person.isNotBlank() && (paise ?: 0) > 0) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    if (date) DateDialog(at, { at = it }, { date = false })
}
