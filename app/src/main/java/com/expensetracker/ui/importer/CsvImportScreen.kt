package com.expensetracker.ui.importer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.Direction
import com.expensetracker.data.importer.CsvMapping
import com.expensetracker.data.importer.CsvMapping.AmountMode
import com.expensetracker.ui.common.PickerField
import com.expensetracker.ui.util.FormatUtils

private fun modeLabel(m: AmountMode) = when (m) {
    AmountMode.SIGNED -> "One amount column (minus = spent)"
    AmountMode.ALL_SPENDING -> "One amount column (all spending)"
    AmountMode.SPLIT -> "Withdrawal and deposit columns"
    AmountMode.DR_CR_COLUMN -> "Amount + Dr/Cr column"
}

/** Bank statement CSV: pick file → map columns (guessed) → preview → import new rows only. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvImportScreen(onBack: () -> Unit, vm: CsvImportViewModel = viewModel()) {
    val s by vm.ui.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.load(uri) }
    val pick = { picker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream")) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Import bank statement") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        val table = s.table
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (table == null) {
                item {
                    Text("Export your statement from net banking as CSV, then pick it here. Rows already in the app are skipped — nothing existing is changed.",
                        style = MaterialTheme.typography.bodyMedium)
                }
                s.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                item { Button(onClick = pick, enabled = !s.busy) { Text(if (s.busy) "Reading…" else "Choose CSV file") } }
                return@LazyColumn
            }
            val cols = table.header.indices.toList()
            fun col(i: Int) = table.header[i].ifBlank { "Column ${i + 1}" }
            val m = s.mapping
            item { Text("${table.rows.size} rows · match the columns", style = MaterialTheme.typography.titleSmall) }
            item { ColumnPicker("Date", cols, m.date, ::col) { vm.setMapping(m.copy(date = it)) } }
            item { ColumnPicker("Description", cols, m.description, ::col) { vm.setMapping(m.copy(description = it)) } }
            item { PickerField("Amounts", AmountMode.entries, m.amountMode, ::modeLabel, { if (it != null) vm.setMapping(m.copy(amountMode = it)) }, Modifier.fillMaxWidth()) }
            when (m.amountMode) {
                AmountMode.SPLIT -> {
                    item { ColumnPicker("Withdrawal (money out)", cols, m.debit, ::col) { vm.setMapping(m.copy(debit = it)) } }
                    item { ColumnPicker("Deposit (money in)", cols, m.credit, ::col) { vm.setMapping(m.copy(credit = it)) } }
                }
                AmountMode.DR_CR_COLUMN -> {
                    item { ColumnPicker("Amount", cols, m.amount, ::col) { vm.setMapping(m.copy(amount = it)) } }
                    item { ColumnPicker("Dr / Cr", cols, m.drCr, ::col) { vm.setMapping(m.copy(drCr = it)) } }
                }
                else -> item { ColumnPicker("Amount", cols, m.amount, ::col) { vm.setMapping(m.copy(amount = it)) } }
            }
            item { ColumnPicker("Reference no. (optional)", cols, m.refNo, ::col) { vm.setMapping(m.copy(refNo = it)) } }
            item {
                PickerField("Account (optional)", accounts, accounts.firstOrNull { it.id == s.accountId },
                    { a -> a.nickname ?: "${a.institution} ••${a.last4}" }, { vm.setAccount(it?.id) }, Modifier.fillMaxWidth(), noneLabel = "Not set")
            }
            val p = s.preview
            if (p == null) item { Text("Choose the date and amount columns to see a preview.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else {
                item { Text("Preview: ${p.rows.size} readable, ${p.skipped} skipped", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                items(p.rows.take(5)) { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.description ?: "—", maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                            Text(FormatUtils.formatFullDate(r.occurredAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text((if (r.direction == Direction.DEBIT) "- " else "+ ") + FormatUtils.formatInr(r.amountPaise))
                    }
                }
                p.errors.forEach { e -> item { Text(e, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } }
            }
            item {
                s.outcome?.let { o ->
                    Text("Added ${o.added} · ${o.alreadyThere} already in the app · ${o.skipped} skipped",
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                } ?: Button(onClick = { vm.import() }, enabled = p != null && p.rows.isNotEmpty() && !s.busy, modifier = Modifier.fillMaxWidth()) {
                    Text(if (s.busy) "Importing…" else "Import")
                }
            }
            item { TextButton(onClick = pick) { Text("Choose a different file") } }
        }
    }
}

@Composable
private fun ColumnPicker(title: String, cols: List<Int>, selected: Int, label: (Int) -> String, onPick: (Int) -> Unit) =
    PickerField(title, cols, selected.takeIf { it >= 0 }, label, { onPick(it ?: -1) }, Modifier.fillMaxWidth(), noneLabel = "None")
