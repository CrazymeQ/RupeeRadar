package com.expensetracker.ui.transactions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEditSheet(
    tx: TransactionEntity,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    splitChildren: List<TransactionEntity>,
    linkedTx: TransactionEntity?,
    loadLinkCandidates: suspend () -> List<TransactionEntity>,
    onSave: (TransactionEntity) -> Unit,
    onSplit: (List<SplitRules.Part>) -> Unit,
    onRemoveSplit: () -> Unit,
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
    var excluded   by remember(tx.id) { mutableStateOf(tx.excludeFromStats) }
    var more       by remember(tx.id) { mutableStateOf(false) }
    var showMessage by remember(tx.id) { mutableStateOf(false) }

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
            // ── What, how much, when: edited in place ────────────────────────
            val amountStyle = MaterialTheme.typography.displaySmall.copy(
                color = if (valid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("₹", style = amountStyle)
                InlineField(amountText, { v -> amountText = v.filter { it.isDigit() || it == '.' } }, amountStyle, "Amount",
                    Modifier.weight(1f), enabled = !isSplit, keyboardType = KeyboardType.Decimal)
                if (!isSplit) Icon(Icons.Filled.Edit, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            InlineField(merchant, { merchant = it }, MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                "Merchant", Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val date = FormatUtils.formatFullDate(occurredAt).substringBefore(',')
                SmallLink(date) { dialog = "date" }
                Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                SmallLink(FormatUtils.formatTime(occurredAt)) { dialog = "time" }
                Spacer(Modifier.weight(1f))
                PaidBy(method) { method = it }
            }
            if (isSplit) Text("Split into ${splitChildren.size}: " + splitChildren.joinToString(" + ") {
                FormatUtils.formatInr(it.amountPaise) + (categories.firstOrNull { c -> c.id == it.categoryId }?.let { c -> " ${c.name}" } ?: "")
            } + ". Remove the split to change the amount.", style = MaterialTheme.typography.bodySmall)
            if (excluded) Text("Not counted in totals", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PickerField("Category", com.expensetracker.data.organize.CategoryTree.ordered(categories), categories.firstOrNull { it.id == categoryId },
                    { com.expensetracker.data.organize.CategoryTree.displayName(it, categories) },
                    { categoryId = it?.id }, noneLabel = "Uncategorised", modifier = Modifier.weight(1f))
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, singleLine = true,
                    modifier = Modifier.weight(1f))
            }

            // Small links, not buttons: split on the left, the bank's message on the right.
            val hasMessage = tx.rawBody.isNotBlank()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SmallLink(if (isSplit) "Edit split" else "Split payment") { dialog = "split" }
                if (hasMessage) SmallLink(if (showMessage) "Hide message" else "Show full message") { showMessage = !showMessage }
            }
            if (hasMessage && showMessage) Text(tx.rawBody, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (more) {
                PickerField("Type", TxnType.entries, type, Labels::type, { if (it != null) type = it }, modifier = Modifier.fillMaxWidth())
                // Each account once, as in the filter; the stored row is kept unless another is picked.
                val choices = com.expensetracker.data.filter.AccountChoices.of(accounts)
                PickerField("Account", choices, choices.firstOrNull { accountId in it.ids }, { it.label },
                    { c -> accountId = c?.let { if (accountId in it.ids) accountId else it.ids.first() } },
                    noneLabel = "None", modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma-separated)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().toggleable(excluded, role = Role.Switch) { excluded = it }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Exclude from totals", Modifier.weight(1f))
                    Switch(checked = excluded, onCheckedChange = null)
                }
                if (type == TxnType.REFUND || linkedTx != null) {
                    if (linkedTx != null) Text("Linked to ${linkedTx.merchant ?: "transaction"} · " +
                        FormatUtils.formatInr(linkedTx.amountPaise) + " · " + FormatUtils.formatFullDate(linkedTx.occurredAt),
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { candidates = null; dialog = "link" }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (linkedTx != null) "Change link" else "Link to the original purchase")
                    }
                }
            }

            // One line: Delete, the quiet More link, Save.
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { more = !more }) {
                    val muted = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(if (more) "Less" else "More", style = MaterialTheme.typography.labelMedium, color = muted)
                    Icon(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(16.dp), tint = muted)
                }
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
                            tags        = Labels.normalizeTags(tags),
                            excludeFromStats = excluded
                        ))
                    },
                    enabled = valid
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
    }
}

/** Text that is edited where it stands. */
@Composable
private fun InlineField(
    value: String, onValueChange: (String) -> Unit, style: TextStyle, hint: String, modifier: Modifier,
    enabled: Boolean = true, keyboardType: KeyboardType = KeyboardType.Text,
) {
    BasicTextField(
        value = value, onValueChange = onValueChange, enabled = enabled, singleLine = true, textStyle = style,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.heightIn(min = 40.dp).semantics { contentDescription = hint },
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                field()
            }
        }
    )
}

/** How it was paid, as a small list beside the date. */
@Composable
private fun PaidBy(method: PaymentMethod, onPick: (PaymentMethod) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, contentPadding = PaddingValues(0.dp)) {
            Text(if (method == PaymentMethod.UNKNOWN) "Paid by" else Labels.method(method), maxLines = 1)
            Icon(Icons.Filled.ArrowDropDown, "Choose how it was paid")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PaymentMethod.entries.forEach { m ->
                DropdownMenuItem(text = { Text(Labels.method(m)) }, onClick = { onPick(m); open = false })
            }
        }
    }
}

/** A tappable word in the same small type as "Cash" beside the date. */
@Composable
private fun SmallLink(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) { Text(text, maxLines = 1) }
}
