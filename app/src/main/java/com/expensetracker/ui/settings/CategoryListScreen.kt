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
    var moving by remember { mutableStateOf<CategoryEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.categoryError.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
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
            items(com.expensetracker.data.organize.CategoryTree.ordered(state.categories), key = { it.id }) { cat ->
                CategoryRow(
                    cat      = cat,
                    onDelete = if (!cat.isSystem) ({ vm.deleteCategory(cat.id) }) else null,
                    onMove   = { moving = cat }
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
            parents   = state.categories.filter { it.parentId == null },
            onDismiss = { showAddSheet = false },
            onAdd     = { name, iconKey, colorHex, parentId ->
                vm.addCategory(name, iconKey, colorHex, parentId)
                showAddSheet = false
            }
        )
    }
    moving?.let { cat ->
        val options = state.categories.filter { com.expensetracker.data.organize.CategoryTree.moveError(cat.id, it.id, state.categories) == null }
        AlertDialog(
            onDismissRequest = { moving = null },
            title = { Text("Move ${cat.name}") },
            text = {
                Column {
                    if (com.expensetracker.data.organize.CategoryTree.hasChildren(cat.id, state.categories))
                        Text("It has sub-categories, so it stays top-level.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.moveCategory(cat.id, null); moving = null }) { Text("Top level") }
                    options.forEach { p ->
                        TextButton(onClick = { vm.moveCategory(cat.id, p.id); moving = null }) { Text("Under ${p.name}") }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { moving = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CategoryRow(cat: CategoryEntity, onDelete: (() -> Unit)?, onMove: () -> Unit) {
    val ui = categoryUi(cat.iconKey, cat.colorHex)
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(start = if (cat.parentId != null) 48.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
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
            if (cat.isSystem || cat.parentId != null) {
                Text(listOfNotNull("System".takeIf { cat.isSystem }, "Sub-category".takeIf { cat.parentId != null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onClick = onMove) { Text("Move") }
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
    parents: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onAdd: (name: String, iconKey: String, colorHex: String, parentId: Long?) -> Unit
) {
    var name     by remember { mutableStateOf("") }
    var parent   by remember { mutableStateOf<CategoryEntity?>(null) }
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
            com.expensetracker.ui.common.PickerField("Inside (optional)", parents.sortedBy { it.name.lowercase() }, parent, { it.name },
                { parent = it }, Modifier.fillMaxWidth(), noneLabel = "Top level")
            Button(
                onClick  = { if (name.isNotBlank()) onAdd(name.trim(), parent?.iconKey ?: "other", colorHex, parent?.id) },
                enabled  = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add Category")
            }
        }
    }
}
