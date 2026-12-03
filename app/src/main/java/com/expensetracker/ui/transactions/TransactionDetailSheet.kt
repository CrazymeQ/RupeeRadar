package com.expensetracker.ui.transactions

import com.expensetracker.data.db.isDebit
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.ui.common.categoryUi
import com.expensetracker.ui.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailSheet(
    tx: TransactionEntity,
    category: CategoryEntity?,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onRecategorize: (categoryId: Long, learnRule: Boolean) -> Unit
) {
    var showDeleteConfirm   by remember { mutableStateOf(false) }
    var showCategoryPicker  by remember { mutableStateOf(false) }
    var pickedCategoryId    by remember { mutableStateOf(tx.categoryId) }
    var learnRule           by remember { mutableStateOf(true) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            // ── Header ────────────────────────────────────────────────────────
            val currentCat = categories.firstOrNull { it.id == pickedCategoryId } ?: category
            val ui = currentCat?.let { categoryUi(it.iconKey, it.colorHex) }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui != null) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(ui.color.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(ui.icon, null, tint = ui.color, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Column {
                    Text(
                        tx.merchant ?: "Unknown Merchant",
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        currentCat?.name ?: "Uncategorised",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider()

            // ── Transaction details ───────────────────────────────────────────
            DetailRow("Amount",
                (if (tx.isDebit) "- " else "+ ") + FormatUtils.formatInr(tx.amountPaise))
            DetailRow("Date", FormatUtils.formatFullDate(tx.occurredAt))
            if (tx.accountTail != null) DetailRow("Account", "…${tx.accountTail}")
            DetailRow("Source", tx.rawSource)
            if (tx.rawSender != null) DetailRow("Sender", tx.rawSender)

            Spacer(Modifier.height(4.dp))

            // ── Change category section ───────────────────────────────────────
            if (!showCategoryPicker) {
                OutlinedButton(
                    onClick  = { showCategoryPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Edit, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Change category")
                }
            } else {
                // Category grid
                Text(
                    "Select category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyVerticalGrid(
                    columns            = GridCells.Fixed(3),
                    modifier           = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement   = Arrangement.spacedBy(8.dp),
                    contentPadding        = PaddingValues(vertical = 4.dp)
                ) {
                    items(categories, key = { it.id }) { cat ->
                        val catUi    = categoryUi(cat.iconKey, cat.colorHex)
                        val selected = cat.id == pickedCategoryId
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) catUi.color
                                            else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .background(
                                    if (selected) catUi.color.copy(alpha = 0.12f)
                                    else Color.Transparent
                                )
                                .clickable { pickedCategoryId = cat.id }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(catUi.color.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Filled.Check, null,
                                        tint     = catUi.color,
                                        modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(catUi.icon, null,
                                        tint     = catUi.color,
                                        modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(
                                cat.name,
                                style    = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color    = if (selected) catUi.color
                                           else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // "Always remember" toggle
                if (tx.merchant != null) {
                    Row(
                        modifier          = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Always categorise \"${tx.merchant}\" this way",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Updates similar existing transactions too",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked         = learnRule,
                            onCheckedChange = { learnRule = it }
                        )
                    }
                }

                // Save / Cancel row
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick  = { showCategoryPicker = false; pickedCategoryId = tx.categoryId },
                        modifier = Modifier.weight(1f)
                    ) { Text("Cancel") }

                    Button(
                        onClick  = {
                            pickedCategoryId?.let { catId ->
                                onRecategorize(catId, learnRule)
                            }
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                        enabled  = pickedCategoryId != null && pickedCategoryId != tx.categoryId
                    ) { Text("Save") }
                }
            }

            HorizontalDivider()

            // ── Delete ────────────────────────────────────────────────────────
            OutlinedButton(
                onClick  = { showDeleteConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                colors   = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(Icons.Filled.Delete, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete transaction")
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title            = { Text("Delete Transaction") },
            text             = { Text("This will permanently delete the transaction.") },
            confirmButton    = {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton    = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier              = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.Top
    ) {
        Text(
            label,
            style    = MaterialTheme.typography.bodySmall,
            color    = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            value,
            style      = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier   = Modifier.weight(0.6f)
        )
    }
}
