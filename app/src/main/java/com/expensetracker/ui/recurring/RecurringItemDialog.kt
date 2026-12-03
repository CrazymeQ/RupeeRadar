package com.expensetracker.ui.recurring

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.recurring.RecurringDraft
import com.expensetracker.money.Money
import com.expensetracker.ui.common.PickerField

fun kindLabel(k: RecurringKind) = when (k) {
    RecurringKind.SIP -> "SIP / investment"; RecurringKind.EMI -> "EMI"; RecurringKind.BILL -> "Bill"
    RecurringKind.SUBSCRIPTION -> "Subscription"; RecurringKind.RENT -> "Rent"; RecurringKind.OTHER -> "Other"
}

/** Add / edit a monthly recurring item. [initial] with id 0 = new. */
@Composable
fun RecurringItemDialog(initial: RecurringEntity, onSave: (RecurringEntity) -> Unit, onDismiss: () -> Unit) {
    var label  by remember { mutableStateOf(initial.label) }
    var amount by remember { mutableStateOf(if (initial.expectedPaise > 0) Money.toPlainRupees(initial.expectedPaise) else "") }
    var day    by remember { mutableStateOf(initial.dayOfMonth.toString()) }
    var kind   by remember { mutableStateOf(initial.kind) }
    var exact  by remember { mutableStateOf(initial.tolerancePct == 0) }
    var months by remember { mutableStateOf(initial.monthsRemaining?.toString().orEmpty()) }

    val paise = Money.parseToPaise(amount)
    val dayN = day.toIntOrNull()
    val monthsN = months.toIntOrNull()
    val valid = label.isNotBlank() && paise != null && paise > 0 && dayN != null && dayN in 1..31 &&
        (kind != RecurringKind.EMI || (monthsN != null && monthsN > 0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Recurring payment" else "Edit ${initial.label}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' } }, label = { Text("Amount (₹)") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                    OutlinedTextField(day, { v -> day = v.filter { it.isDigit() }.take(2) }, label = { Text("Day") },
                        singleLine = true, isError = dayN == null || dayN !in 1..31,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.6f))
                }
                PickerField("Type", RecurringKind.entries, kind, ::kindLabel, { if (it != null) kind = it }, modifier = Modifier.fillMaxWidth())
                if (kind == RecurringKind.EMI) {
                    OutlinedTextField(months, { v -> months = v.filter { it.isDigit() }.take(3) }, label = { Text("Months remaining") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("Counts down each month a matching payment is found") })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Exact amount only", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(exact, { exact = it })
                }
                Text(if (exact) "Only a payment of exactly this amount counts as paid." else "Payments within 10% count as paid.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(initial.copy(
                    label = label.trim(),
                    merchantKey = initial.merchantKey.ifEmpty { RecurringDraft.keyFor(label) },
                    expectedPaise = paise!!, dayOfMonth = dayN!!, kind = kind,
                    tolerancePct = if (exact) 0 else 10,
                    monthsRemaining = if (kind == RecurringKind.EMI) monthsN else null,
                    // Months left are counted from now when the user (re)enters them.
                    createdAt = if (kind == RecurringKind.EMI && monthsN != initial.monthsRemaining) System.currentTimeMillis() else initial.createdAt
                ))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
