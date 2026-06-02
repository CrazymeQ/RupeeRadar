package com.expensetracker.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.ui.common.categoryUi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryListScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    var showAddSheet by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title             = { Text("Categories") },
                navigationIcon    = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } },
                actions           = {
                    IconButton(onClick = { showAddSheet = true }) {
                        Icon(Icons.Filled.Add, "Add category")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            items(state.categories, key = { it.id }) { cat ->
                CategoryRow(
                    cat      = cat,
                    onDelete = if (!cat.isSystem) ({ vm.deleteCategory(cat.id) }) else null
                )
                HorizontalDivider(
                    modifier  = Modifier.padding(start = 64.dp),
                    thickness = 0.5.dp,
                    color     = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
            }
        }
    }

    if (showAddSheet) {
        AddCategorySheet(
            onDismiss = { showAddSheet = false },
            onAdd     = { name, iconKey, colorHex ->
                vm.addCategory(name, iconKey, colorHex)
                showAddSheet = false
            }
        )
    }
}

@Composable
private fun CategoryRow(cat: CategoryEntity, onDelete: (() -> Unit)?) {
    val ui = categoryUi(cat.iconKey, cat.colorHex)
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier         = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(ui.color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(ui.icon, null, tint = ui.color, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(cat.name, style = MaterialTheme.typography.bodyLarge)
            if (cat.isSystem) {
                Text("System", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Delete",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCategorySheet(
    onDismiss: () -> Unit,
    onAdd: (name: String, iconKey: String, colorHex: String) -> Unit
) {
    var name     by remember { mutableStateOf("") }
    var colorHex by remember { mutableStateOf("#6C757D") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("New Category", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value         = name,
                onValueChange = { name = it },
                label         = { Text("Category name") },
                modifier      = Modifier.fillMaxWidth(),
                singleLine    = true
            )
            OutlinedTextField(
                value         = colorHex,
                onValueChange = { colorHex = it },
                label         = { Text("Colour hex (e.g. #FF5722)") },
                modifier      = Modifier.fillMaxWidth(),
                singleLine    = true
            )
            Button(
                onClick  = { if (name.isNotBlank()) onAdd(name.trim(), "other", colorHex) },
                enabled  = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add Category")
            }
        }
    }
}
