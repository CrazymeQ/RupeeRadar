package com.expensetracker.ui.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.money.Money

/** Settings → Credit cards: list, per-card setup, tap for the statement. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardsScreen(onBack: () -> Unit, onOpenCard: (Long) -> Unit, vm: CardsViewModel = viewModel()) {
    val cards by vm.cardList.collectAsState()
    var editing by remember { mutableStateOf<AccountEntity?>(null) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Credit cards") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } })
    }) { pad ->
        if (cards.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(24.dp), Alignment.Center) {
                Text("No credit cards yet. They appear here once a card SMS has been read.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad)) {
            items(cards, key = { it.id }) { card ->
                ListItem(
                    modifier = Modifier.clickable { onOpenCard(card.id) },
                    leadingContent = { Icon(Icons.Filled.CreditCard, null) },
                    headlineContent = { Text(cardName(card)) },
                    supportingContent = {
                        Text(listOfNotNull(
                            card.billingDay?.let { "Statement on day $it" } ?: "Billing day not set",
                            card.dueDay?.let { "due day $it" },
                            card.creditLimitPaise?.let { "limit ${Money.format(it)}" }
                        ).joinToString(" · "))
                    },
                    trailingContent = { IconButton(onClick = { editing = card }) { Icon(Icons.Filled.Edit, "Edit card") } }
                )
            }
        }
    }
    editing?.let { card -> CardSetupDialog(card, onSave = { vm.saveCard(it); editing = null }, onDismiss = { editing = null }) }
}

fun cardName(card: AccountEntity): String =
    card.nickname ?: "${card.institution} ••${card.last4}"

/** Billing day, due day, limit and nickname — all optional. */
@Composable
fun CardSetupDialog(card: AccountEntity, onSave: (AccountEntity) -> Unit, onDismiss: () -> Unit) {
    var nickname by remember { mutableStateOf(card.nickname.orEmpty()) }
    var billing  by remember { mutableStateOf(card.billingDay?.toString().orEmpty()) }
    var due      by remember { mutableStateOf(card.dueDay?.toString().orEmpty()) }
    var limit    by remember { mutableStateOf(card.creditLimitPaise?.let(Money::toPlainRupees).orEmpty()) }

    val billingDay = billing.toIntOrNull()
    val dueDay = due.toIntOrNull()
    val limitPaise = if (limit.isBlank()) null else Money.parseToPaise(limit)
    val valid = (billing.isBlank() || billingDay in 1..31) && (due.isBlank() || dueDay in 1..31) &&
                (limit.isBlank() || (limitPaise != null && limitPaise > 0))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${card.institution} ••${card.last4}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nickname, { nickname = it }, label = { Text("Name (optional)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(billing, { v -> billing = v.filter(Char::isDigit).take(2) }, label = { Text("Statement day") },
                        singleLine = true, modifier = Modifier.weight(1f), isError = billing.isNotBlank() && billingDay !in 1..31,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(due, { v -> due = v.filter(Char::isDigit).take(2) }, label = { Text("Due day") },
                        singleLine = true, modifier = Modifier.weight(1f), isError = due.isNotBlank() && dueDay !in 1..31,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                OutlinedTextField(limit, { v -> limit = v.filter { it.isDigit() || it == '.' } }, label = { Text("Credit limit (₹)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(card.copy(nickname = nickname.trim().ifEmpty { null }, billingDay = billingDay,
                                 dueDay = dueDay, creditLimitPaise = limitPaise))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
