package com.expensetracker.ui.review

import com.expensetracker.data.db.isDebit
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.ui.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onBack: () -> Unit,
    vm: ReviewViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Needs Review (${state.pending.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        if (state.pending.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("All caught up!", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text("No transactions need review.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            return@Scaffold
        }
        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(state.pending, key = { it.id }) { tx ->
                ReviewCard(
                    tx         = tx,
                    categories = state.categories,
                    onAssign   = { catId, createRule ->
                        vm.assignCategory(tx.id, catId, tx.merchant, createRule)
                    },
                    onSkip     = { vm.skipTransaction(tx.id) }
                )
            }
        }
    }
}

@Composable
private fun ReviewCard(
    tx: TransactionEntity,
    categories: List<CategoryEntity>,
    onAssign: (Long, Boolean) -> Unit,
    onSkip: () -> Unit
) {
    var expanded    by remember { mutableStateOf(false) }
    var createRule  by remember { mutableStateOf(true) }
    var selectedCat by remember { mutableStateOf<CategoryEntity?>(null) }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        tx.merchant ?: "Unknown",
                        style      = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        FormatUtils.formatFullDate(tx.occurredAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    (if (tx.isDebit) "- " else "+ ") + FormatUtils.formatInr(tx.amountPaise),
                    style      = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color      = if (tx.isDebit) MaterialTheme.colorScheme.error
                                 else MaterialTheme.colorScheme.tertiary
                )
            }

            Spacer(Modifier.height(12.dp))

            // Category picker (exposed dropdown)
            ExposedDropdownMenuBox(
                expanded         = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value         = selectedCat?.name ?: "Select category",
                    onValueChange = {},
                    readOnly      = true,
                    label         = { Text("Category") },
                    trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier      = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded         = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    categories.forEach { cat ->
                        DropdownMenuItem(
                            text    = { Text(cat.name) },
                            onClick = {
                                selectedCat = cat
                                expanded    = false
                            }
                        )
                    }
                }
            }

            if (tx.merchant != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier          = Modifier.padding(top = 8.dp)
                ) {
                    Checkbox(
                        checked         = createRule,
                        onCheckedChange = { createRule = it }
                    )
                    Text(
                        "Always categorise \"${tx.merchant}\" this way",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick  = onSkip,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.SkipNext, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Skip")
                }
                Button(
                    onClick  = { selectedCat?.let { onAssign(it.id, createRule) } },
                    enabled  = selectedCat != null,
                    modifier = Modifier.weight(2f)
                ) {
                    Text("Confirm")
                }
            }
        }
    }
}
