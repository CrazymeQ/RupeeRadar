package com.expensetracker.ui.common

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.expensetracker.data.usecase.LearnCategoryUseCase

/**
 * "Always categorize {Merchant} as {Category}? Applies to N past transactions".
 * Checked by default, except for person-to-person payees.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LearnRuleSheet(
    preview: LearnCategoryUseCase.Preview,
    onSave: (learn: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var learn by remember(preview) { mutableStateOf(preview.learnByDefault) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Move to ${preview.categoryName}", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = learn, onCheckedChange = { learn = it })
                Column {
                    Text("Always categorize ${preview.merchantName} as ${preview.categoryName}?",
                        style = MaterialTheme.typography.bodyMedium)
                    val n = preview.matchCount
                    Text(
                        when (n) {
                            0    -> "Applies to future transactions"
                            1    -> "Applies to 1 past transaction"
                            else -> "Applies to $n past transactions"
                        } + " · your manual edits are kept",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (preview.isP2p) {
                        Text("This looks like a person, so it's off by default.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = { onSave(learn) }, modifier = Modifier.weight(1f)) { Text("Save") }
            }
        }
    }
}

/** Collects [CategoryChangeFlow.done] into snackbars with an Undo action. */
@Composable
fun CategoryChangeEffects(flow: CategoryChangeFlow, snackbar: SnackbarHostState) {
    val pending by flow.pending.collectAsState()
    pending?.let { p ->
        LearnRuleSheet(p.preview, onSave = flow::confirm, onDismiss = flow::cancel)
    }
    LaunchedEffect(flow) {
        flow.done.collect { done ->
            val r = snackbar.showSnackbar(done.message, actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) flow.undo(done.undo)
        }
    }
}
