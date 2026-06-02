package com.expensetracker.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_USER_TAUGHT

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleListScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val catById = state.categories.associateBy { it.id }

    Scaffold(
        topBar = {
            TopAppBar(
                title          = { Text("Category Rules") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } }
            )
        }
    ) { innerPadding ->
        if (state.rules.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("No rules yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            // Group: user-taught first, then seeds
            val (userRules, seedRules) = state.rules.partition { it.source == SOURCE_USER_TAUGHT }

            if (userRules.isNotEmpty()) {
                item {
                    Text("Your Rules",
                        style    = MaterialTheme.typography.labelMedium,
                        color    = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
                }
                items(userRules, key = { it.id }) { rule ->
                    RuleRow(rule, catById[rule.categoryId]?.name, onDelete = { vm.deleteRule(rule.id) })
                    HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }

            if (seedRules.isNotEmpty()) {
                item {
                    Text("Default Rules",
                        style    = MaterialTheme.typography.labelMedium,
                        color    = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                }
                items(seedRules, key = { it.id }) { rule ->
                    RuleRow(rule, catById[rule.categoryId]?.name, onDelete = null)
                    HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun RuleRow(
    rule: CategoryRuleEntity,
    categoryName: String?,
    onDelete: (() -> Unit)?
) {
    Row(
        modifier          = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(rule.pattern,
                style      = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge { Text(rule.matchType.replace("_", " ").lowercase()) }
                if (categoryName != null) {
                    Text("→ $categoryName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "Delete rule",
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                    modifier = Modifier.size(20.dp))
            }
        }
    }
}
