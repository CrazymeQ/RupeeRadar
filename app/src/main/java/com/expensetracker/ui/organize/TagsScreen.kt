package com.expensetracker.ui.organize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.ui.util.FormatUtils

/** Total spend per tag (trips, events). Tap a tag for its transactions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(onBack: () -> Unit, vm: OrganizeViewModel = viewModel()) {
    val state by vm.tags.collectAsState()
    var open by remember { mutableStateOf<String?>(null) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Tags") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.tags.isEmpty()) item {
                Text("No tags yet. Add tags like \"goa-trip\" or \"wedding\" in a transaction's edit sheet, and their totals show here.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(state.tags, key = { it.name.lowercase() }) { t ->
                val key = t.name.lowercase()
                Card(Modifier.fillMaxWidth().clickable { open = if (open == key) null else key }) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("#${t.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(FormatUtils.formatInr(t.totalPaise), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text("${t.count} transaction${if (t.count == 1) "" else "s"} · last ${FormatUtils.formatFullDate(t.lastAt)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (open == key) {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            state.rowsByTag[key].orEmpty().forEach { r ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                    Text(r.merchant ?: "Unknown", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                    Text(FormatUtils.formatShortDate(r.occurredAt), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.width(10.dp))
                                    Text(FormatUtils.formatInr(r.amountPaise), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
