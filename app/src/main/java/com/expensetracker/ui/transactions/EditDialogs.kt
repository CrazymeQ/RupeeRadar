package com.expensetracker.ui.transactions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.isDebit
import com.expensetracker.data.usecase.SplitRules
import com.expensetracker.money.Money
import com.expensetracker.ui.common.PickerField
import com.expensetracker.ui.util.FormatUtils
import java.util.Calendar
import java.util.TimeZone

// ─────────────────────────────────────────────────────────────────────────────
//  Split
// ─────────────────────────────────────────────────────────────────────────────

private class PartInput(amount: String, categoryId: Long?, owedBy: String? = null) {
    var amount by mutableStateOf(amount)
    var categoryId by mutableStateOf(categoryId)
    /** Someone owes me this part (Phase 6); null = not asked. */
    var owedBy by mutableStateOf(owedBy)
}

/** Split [parent] into parts that must add up to its amount. */
@Composable
fun SplitDialog(
    parent: TransactionEntity,
    existing: List<TransactionEntity>,
    categories: List<CategoryEntity>,
    onSave: (List<SplitRules.Part>) -> Unit,
    onRemoveSplit: (() -> Unit)?,
    onDismiss: () -> Unit,
    /** Split child id → person who owes it (open lend entries). */
    owedBy: Map<Long, String> = emptyMap()
) {
    val parts = remember {
        mutableStateListOf<PartInput>().apply {
            if (existing.isNotEmpty()) existing.forEach { add(PartInput(Money.toPlainRupees(it.amountPaise), it.categoryId, owedBy[it.id])) }
            else { add(PartInput(Money.toPlainRupees(parent.amountPaise), parent.categoryId)); add(PartInput("", null)) }
        }
    }
    val parsed = parts.map { SplitRules.Part(Money.parseToPaise(it.amount) ?: 0L, it.categoryId, owedBy = it.owedBy?.trim()?.ifEmpty { null }) }
    val error = SplitRules.validate(parent.amountPaise, parsed)
    val left = SplitRules.remainder(parent.amountPaise, parsed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Split ${FormatUtils.formatInr(parent.amountPaise)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                parts.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = p.amount,
                            onValueChange = { v -> p.amount = v.filter { it.isDigit() || it == '.' } },
                            label = { Text("₹") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(0.9f)
                        )
                        PickerField(
                            title = "Category", options = com.expensetracker.data.organize.CategoryTree.ordered(categories),
                            selected = categories.firstOrNull { it.id == p.categoryId },
                            label = { com.expensetracker.data.organize.CategoryTree.displayName(it, categories) }, onSelect = { p.categoryId = it?.id },
                            noneLabel = "None", modifier = Modifier.weight(1.3f)
                        )
                        IconButton(onClick = { p.owedBy = if (p.owedBy == null) "" else null }) {
                            Icon(Icons.Filled.Person, "Someone owes me this part",
                                tint = if (p.owedBy != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (parts.size > 2) {
                            IconButton(onClick = { parts.removeAt(i) }) { Icon(Icons.Filled.Close, "Remove part") }
                        }
                    }
                    if (p.owedBy != null) OutlinedTextField(
                        value = p.owedBy.orEmpty(), onValueChange = { p.owedBy = it },
                        label = { Text("Owed to me by") }, singleLine = true,
                        supportingText = { Text("Goes to Lend & borrow; not counted as your spend") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                TextButton(onClick = { parts.add(PartInput(if (left > 0) Money.toPlainRupees(left) else "", null)) }) {
                    Text("+ Add part")
                }
                Text(
                    if (left == 0L) "Adds up ✓" else if (left > 0) "${FormatUtils.formatInr(left)} left to assign"
                    else "${FormatUtils.formatInr(-left)} over the total",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (left == 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                if (onRemoveSplit != null) {
                    TextButton(onClick = onRemoveSplit) { Text("Remove split", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(parsed) }, enabled = error == null) { Text("Save split") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
//  Link
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Pick another transaction: to link (e.g. a refund to its purchase), or — with
 * [title] / [emptyText] / [hint] overridden — to mark as a duplicate.
 */
@Composable
fun LinkDialog(
    candidates: List<TransactionEntity>?,
    currentLinkId: Long?,
    onPick: (TransactionEntity?) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Link to transaction",
    emptyText: String = "No transactions within 45 days.",
    hint: String? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            when {
                candidates == null   -> Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
                candidates.isEmpty() -> Text(emptyText)
                else -> Column {
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(candidates, key = { it.id }) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = c.id == currentLinkId, onClick = { onPick(c) })
                            Column(Modifier.weight(1f)) {
                                Text(c.merchant ?: "Unknown", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(FormatUtils.formatFullDate(c.occurredAt), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text((if (c.isDebit) "- " else "+ ") + FormatUtils.formatInr(c.amountPaise),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                }
            }
        },
        confirmButton = {
            if (currentLinkId != null) TextButton(onClick = { onPick(null) }) { Text("Unlink") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
//  Date & time
// ─────────────────────────────────────────────────────────────────────────────

/** Date picker; keeps the time of day of [epochMs]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(epochMs: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val local = Calendar.getInstance().apply { timeInMillis = epochMs }
    // DatePicker works in UTC midnight millis.
    val utcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
    val state = rememberDatePickerState(initialSelectedDateMillis = utcMidnight)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { sel ->
                    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = sel }
                    val out = Calendar.getInstance().apply {
                        timeInMillis = epochMs
                        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
                    }
                    onPick(out.timeInMillis)
                }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    ) { DatePicker(state = state) }
}

/** Time picker; keeps the date of [epochMs]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(epochMs: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val state = rememberTimePickerState(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = {
                cal.set(Calendar.HOUR_OF_DAY, state.hour); cal.set(Calendar.MINUTE, state.minute)
                onPick(cal.timeInMillis); onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
