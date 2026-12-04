package com.expensetracker.ui.transactions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.SplitRules
import com.expensetracker.money.Money
import com.expensetracker.ui.common.PickerField
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels

/**
 * Edit sheet (replaces the read-only detail sheet). Field edits apply on Save
 * (which marks the row user-edited); Split / Exclude / Recurring / Link /
 * Delete act immediately. A category change on Save goes through the
 * "Always categorize?" prompt.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionEditSheet(
    tx: TransactionEntity,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    splitChildren: List<TransactionEntity>,
    linkedTx: TransactionEntity?,
    loadLinkCandidates: suspend () -> List<TransactionEntity>,
    loadDuplicateCandidates: suspend () -> List<TransactionEntity>,
    onMarkDuplicate: (TransactionEntity) -> Unit,
    onSave: (TransactionEntity) -> Unit,
    onSplit: (List<SplitRules.Part>) -> Unit,
    onRemoveSplit: () -> Unit,
    onSetExcluded: (Boolean) -> Unit,
    onMarkRecurring: (com.expensetracker.data.db.RecurringEntity) -> Unit,
    onUnmarkRecurring: () -> Unit,
    onLink: (TransactionEntity?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    owedBy: Map<Long, String> = emptyMap()
) {
    // Local edit state, reset only when a different transaction opens.
    var amountText by remember(tx.id) { mutableStateOf(Money.toPlainRupees(tx.amountPaise)) }
    var merchant   by remember(tx.id) { mutableStateOf(tx.merchant.orEmpty()) }
    var categoryId by remember(tx.id) { mutableStateOf(tx.categoryId) }
    var type       by remember(tx.id) { mutableStateOf(tx.type) }
    var method     by remember(tx.id) { mutableStateOf(tx.method) }
    var accountId  by remember(tx.id) { mutableStateOf(tx.accountId) }
    var occurredAt by remember(tx.id) { mutableStateOf(tx.occurredAt) }
    var note       by remember(tx.id) { mutableStateOf(tx.note.orEmpty()) }
    var tags       by remember(tx.id) { mutableStateOf(Labels.displayTags(tx.tags)) }

    var dialog by remember { mutableStateOf<String?>(null) }
    var candidates by remember { mutableStateOf<List<TransactionEntity>?>(null) }

    val isSplit = splitChildren.isNotEmpty()
    val amountPaise = Money.parseToPaise(amountText)
    val valid = amountPaise != null && amountPaise > 0

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Edit transaction", style = MaterialTheme.typography.titleLarge)
            Text(
                "Why this category? " + Labels.categoryReason(tx.categorizedBy, tx.confidence, tx.categoryId != null, tx.needsReview),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = amountText, onValueChange = { v -> amountText = v.filter { it.isDigit() || it == '.' } },
                label = { Text("Amount (₹)") }, singleLine = true, enabled = !isSplit, isError = !valid,
                supportingText = if (isSplit) ({ Text("Remove the split to change the amount") }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = merchant, onValueChange = { merchant = it }, label = { Text("Merchant") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            PickerField("Category", com.expensetracker.data.organize.CategoryTree.ordered(categories), categories.firstOrNull { it.id == categoryId },
                { com.expensetracker.data.organize.CategoryTree.displayName(it, categories) },
                { categoryId = it?.id }, noneLabel = "Uncategorised", modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PickerField("Type", TxnType.entries, type, Labels::type, { if (it != null) type = it },
                    modifier = Modifier.weight(1f))
                PickerField("Method", PaymentMethod.entries, method, Labels::method, { if (it != null) method = it },
                    modifier = Modifier.weight(1f))
            }
            PickerField("Account", accounts, accounts.firstOrNull { it.id == accountId },
                { a -> a.nickname ?: "${a.institution} ${if (a.last4.isNotEmpty()) "••${a.last4}" else ""}".trim() },
                { accountId = it?.id }, noneLabel = "None", modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(FormatUtils.formatFullDate(occurredAt), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { dialog = "date" }) { Text("Date") }
                OutlinedButton(onClick = { dialog = "time" }) { Text("Time") }
            }
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") },
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma-separated)") },
                singleLine = true, modifier = Modifier.fillMaxWidth())

            // ── Status lines ─────────────────────────────────────────────────
            if (isSplit) Text("Split into ${splitChildren.size}: " + splitChildren.joinToString(" + ") {
                FormatUtils.formatInr(it.amountPaise) + (categories.firstOrNull { c -> c.id == it.categoryId }?.let { c -> " ${c.name}" } ?: "")
            }, style = MaterialTheme.typography.bodySmall)
            if (linkedTx != null) Text("Linked to ${linkedTx.merchant ?: "transaction"} · " +
                FormatUtils.formatInr(linkedTx.amountPaise) + " · " + FormatUtils.formatFullDate(linkedTx.occurredAt),
                style = MaterialTheme.typography.bodySmall)
            if (tx.excludeFromStats) Text("Excluded from stats", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error)

            // ── Actions ──────────────────────────────────────────────────────
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionChip(Icons.Filled.CallSplit, if (isSplit) "Edit split" else "Split") { dialog = "split" }
                ActionChip(Icons.Filled.VisibilityOff, if (tx.excludeFromStats) "Include in stats" else "Exclude from stats") {
                    onSetExcluded(!tx.excludeFromStats)
                }
                ActionChip(Icons.Filled.Repeat, if (tx.recurringId != null) "Not recurring" else "Mark as recurring") {
                    if (tx.recurringId != null) onUnmarkRecurring() else dialog = "recurring"
                }
                ActionChip(Icons.Filled.Link, if (linkedTx != null) "Change link" else "Link to transaction") {
                    candidates = null; dialog = "link"
                }
                ActionChip(Icons.Filled.ContentCopy, "These are duplicates") { candidates = null; dialog = "dup" }
                ActionChip(Icons.Filled.Delete, "Delete", error = true) { onDelete() }
            }

            OriginalMessage(tx.rawBody)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    onClick = {
                        onSave(tx.copy(
                            amountPaise = if (isSplit) tx.amountPaise else amountPaise!!,
                            merchant    = merchant.trim().ifEmpty { null },
                            categoryId  = categoryId,
                            type        = type,
                            method      = method,
                            accountId   = accountId,
                            occurredAt  = occurredAt,
                            note        = note.trim().ifEmpty { null },
                            tags        = Labels.normalizeTags(tags)
                        ))
                    },
                    enabled = valid, modifier = Modifier.weight(1f)
                ) { Text("Save") }
            }
        }
    }

    when (dialog) {
        "date"  -> DateDialog(occurredAt, { occurredAt = it }, { dialog = null })
        "time"  -> TimeDialog(occurredAt, { occurredAt = it }, { dialog = null })
        "split" -> SplitDialog(
            parent = tx, existing = splitChildren, categories = categories,
            onSave = { onSplit(it); dialog = null },
            onRemoveSplit = if (isSplit) ({ onRemoveSplit(); dialog = null }) else null,
            onDismiss = { dialog = null },
            owedBy = owedBy
        )
        "link"  -> {
            LaunchedEffect(tx.id) { candidates = loadLinkCandidates() }
            LinkDialog(candidates, tx.linkedTxnId, { onLink(it); dialog = null }, { dialog = null })
        }
        "recurring" -> com.expensetracker.ui.recurring.RecurringItemDialog(
            initial = com.expensetracker.data.recurring.RecurringDraft.from(tx),
            onSave = { onMarkRecurring(it); dialog = null },
            onDismiss = { dialog = null }
        )
        "dup"   -> {
            LaunchedEffect(tx.id, "dup") { candidates = loadDuplicateCandidates() }
            LinkDialog(
                candidates = candidates, currentLinkId = null,
                onPick = { other -> if (other != null) onMarkDuplicate(other); dialog = null },
                onDismiss = { dialog = null },
                title = "Duplicate of…",
                emptyText = "No other transaction of this amount within a day.",
                hint = "Pick the copy to remove. This one is kept."
            )
        }
    }
}

@Composable
private fun ActionChip(icon: ImageVector, label: String, error: Boolean = false, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) },
        leadingIcon = { Icon(icon, null, Modifier.size(18.dp),
            tint = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
    )
}

@Composable
private fun OriginalMessage(body: String) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp)) {
        Text(if (open) "Hide original message" else "Show original message")
    }
    if (open) Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
