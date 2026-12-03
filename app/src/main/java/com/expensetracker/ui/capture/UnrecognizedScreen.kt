package com.expensetracker.ui.capture

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.UnrecognizedMessageEntity
import com.expensetracker.parser.MessageTokens
import com.expensetracker.ui.util.FormatUtils

/**
 * Bank SMS the parser couldn't read. Tap one, mark the amount (and merchant),
 * pick money out / in → a pattern is saved for that sender and every waiting
 * message from it is read again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnrecognizedScreen(onBack: () -> Unit, vm: UnrecognizedViewModel = viewModel()) {
    val list by vm.messages.collectAsState()
    val templates by vm.templates.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var marking by remember { mutableStateOf<UnrecognizedMessageEntity?>(null) }
    LaunchedEffect(Unit) { vm.toast.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Unrecognized SMS") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        val open = list.orEmpty().filter { it.body != null }
        val expired = list.orEmpty().filter { it.body == null }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(if (list == null) "Loading…" else if (open.isEmpty()) "Nothing waiting — every bank SMS was understood."
                    else "Bank messages the app couldn't read. Tap one to show where the amount is; future messages in the same format are read automatically.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(open, key = { it.id }) { m ->
                OutlinedCard(Modifier.fillMaxWidth().clickable { marking = m }) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${m.sender ?: "Unknown"} · ${FormatUtils.formatFullDate(m.receivedAt)}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                        Text(m.body!!, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { vm.ignore(m) }) { Text("Not a transaction") }
                            TextButton(onClick = { marking = m }) { Text("Mark amount") }
                        }
                    }
                }
            }
            if (expired.isNotEmpty()) item {
                val bySender = expired.groupingBy { it.sender ?: "Unknown" }.eachCount()
                Text("Older than 30 days (text deleted): " + bySender.entries.joinToString { "${it.value} from ${it.key}" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            if (templates.isNotEmpty()) {
                item { Text("Saved patterns", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp)) }
                items(templates, key = { "t${it.id}" }) { t ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${t.senderCode} · ${if (t.direction == Direction.DEBIT) "money out" else "money in"} · used ${t.hitCount}×",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { vm.deleteTemplate(t) }) { Text("Remove") }
                    }
                }
            }
        }
    }
    marking?.let { m -> MarkSheet(m, onSave = { a, mer, d -> vm.teach(m, a, mer, d); marking = null }, onDismiss = { marking = null }) }
}

private enum class Step { AMOUNT, MERCHANT }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MarkSheet(msg: UnrecognizedMessageEntity, onSave: (IntRange, IntRange?, Direction) -> Unit, onDismiss: () -> Unit) {
    val body = msg.body ?: return
    val tokens = remember(body) { MessageTokens.tokens(body) }
    var step by remember { mutableStateOf(Step.AMOUNT) }
    var amountIdx by remember { mutableStateOf<Int?>(null) }
    var merchantFrom by remember { mutableStateOf<Int?>(null) }
    var merchantTo by remember { mutableStateOf<Int?>(null) }
    var direction by remember { mutableStateOf(Direction.DEBIT) }
    val merchantRange = merchantFrom?.let { MessageTokens.merchantRange(body, tokens, it, merchantTo ?: it) }
    val amountRange = amountIdx?.let { tokens[it].amountRange }
    val overlap = amountRange != null && merchantRange != null && !(merchantRange.last < amountRange.first || merchantRange.first > amountRange.last)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (step == Step.AMOUNT) "1. Tap the amount" else "2. Tap the first and last word of the merchant (optional)",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tokens.forEachIndexed { i, t ->
                    val inMerchant = merchantFrom != null && i in minOf(merchantFrom!!, merchantTo ?: merchantFrom!!)..maxOf(merchantFrom!!, merchantTo ?: merchantFrom!!)
                    val selected = i == amountIdx || inMerchant
                    val enabled = step == Step.MERCHANT || t.amountRange != null
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = when { i == amountIdx -> MaterialTheme.colorScheme.primaryContainer; inMerchant -> MaterialTheme.colorScheme.tertiaryContainer; else -> Color.Transparent },
                        border = BorderStroke(1.dp, if (selected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.clickable(enabled = enabled) {
                            if (step == Step.AMOUNT) { amountIdx = i; step = Step.MERCHANT }
                            else if (merchantFrom == null || merchantTo != null) { merchantFrom = i; merchantTo = null }
                            else merchantTo = i
                        }
                    ) {
                        Text(t.text, Modifier.padding(horizontal = 6.dp, vertical = 3.dp), style = MaterialTheme.typography.bodyMedium,
                            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    }
                }
            }
            amountRange?.let { Text("Amount: ₹" + body.substring(it), style = MaterialTheme.typography.bodyMedium) }
            merchantRange?.let { Text("Merchant: " + body.substring(it), style = MaterialTheme.typography.bodyMedium) }
            if (overlap) Text("Amount and merchant overlap — pick different words.", color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(direction == Direction.DEBIT, { direction = Direction.DEBIT }, { Text("Money out") })
                FilterChip(direction == Direction.CREDIT, { direction = Direction.CREDIT }, { Text("Money in") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { amountIdx = null; merchantFrom = null; merchantTo = null; step = Step.AMOUNT }, Modifier.weight(1f)) { Text("Start over") }
                Button(onClick = { onSave(amountRange!!, merchantRange, direction) }, enabled = amountRange != null && !overlap, modifier = Modifier.weight(1f)) {
                    Text("Save pattern")
                }
            }
            Text("Future SMS from ${msg.sender ?: "this sender"} in this format will be read automatically.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
