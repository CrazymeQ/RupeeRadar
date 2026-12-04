package com.expensetracker.ui.settings

import androidx.compose.material.icons.filled.Savings
import com.expensetracker.money.Money
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.BudgetEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.ui.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetListScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    var showAddSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title          = { Text("Monthly Budgets") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } },
                actions        = {
                    IconButton(onClick = { showAddSheet = true }) {
                        Icon(Icons.Filled.Add, "Add budget")
                    }
                }
            )
        }
    ) { innerPadding ->
        val catById = state.categories.associateBy { it.id }

        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (state.budgets.isEmpty()) {
                item {
                    com.expensetracker.ui.common.EmptyState(
                        icon  = Icons.Filled.Savings,
                        title = "No budgets yet",
                        body  = "Tap + to set a monthly limit for all spending or for one category. " +
                                "Without one, Home uses your usual month (last 3 months) for safe-to-spend."
                    )
                }
            } else {
                items(state.budgets, key = { it.id }) { budget ->
                    BudgetRow(
                        budget   = budget,
                        catName  = catById[budget.categoryId]?.name ?: "Total Spend",
                        onDelete = { vm.deleteBudget(budget.id) }
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }

    if (showAddSheet) {
        AddBudgetSheet(
            categories = state.categories,
            onDismiss  = { showAddSheet = false },
            onAdd      = { catId, limit ->
                vm.upsertBudget(catId, limit)
                showAddSheet = false
            }
        )
    }
}

@Composable
private fun BudgetRow(budget: BudgetEntity, catName: String, onDelete: () -> Unit) {
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(catName, style = MaterialTheme.typography.bodyLarge)
            Text("${FormatUtils.formatInr(budget.monthlyLimitPaise)} / month",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, "Delete budget",
                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddBudgetSheet(
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onAdd: (categoryId: Long?, limitPaise: Long) -> Unit
) {
    var selectedCat  by remember { mutableStateOf<CategoryEntity?>(null) }
    var limitText    by remember { mutableStateOf("") }
    var expanded     by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Set Monthly Budget", style = MaterialTheme.typography.titleMedium)

            ExposedDropdownMenuBox(
                expanded         = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value         = selectedCat?.name ?: "Total Spend",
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
                    DropdownMenuItem(
                        text    = { Text("Total Spend") },
                        onClick = { selectedCat = null; expanded = false }
                    )
                    categories.forEach { cat ->
                        DropdownMenuItem(
                            text    = { Text(cat.name) },
                            onClick = { selectedCat = cat; expanded = false }
                        )
                    }
                }
            }

            OutlinedTextField(
                value         = limitText,
                onValueChange = { limitText = it.filter { c -> c.isDigit() || c == '.' } },
                label         = { Text("Monthly limit (₹)") },
                modifier      = Modifier.fillMaxWidth(),
                singleLine    = true
            )

            Button(
                onClick  = {
                    val limitPaise = Money.parseToPaise(limitText) ?: return@Button
                    onAdd(selectedCat?.id, limitPaise)
                },
                enabled  = (Money.parseToPaise(limitText) ?: 0L) > 0L,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Budget")
            }
        }
    }
}
