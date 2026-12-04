package com.expensetracker.ui.organize

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.GoalContributionEntity
import com.expensetracker.data.db.SavingsGoalEntity
import com.expensetracker.data.organize.GoalMath
import com.expensetracker.money.Money
import com.expensetracker.ui.util.FormatUtils

/** Savings goals (spec Phase 6): target, manual contributions, progress bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsScreen(onBack: () -> Unit, vm: OrganizeViewModel = viewModel()) {
    val goals by vm.goals.collectAsState()
    val contributions by vm.contributions.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var contributeTo by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var deleting by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    val byGoal = contributions.groupBy { it.goalId }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Savings goals") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
        floatingActionButton = { FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add goal") } }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (goals.isEmpty()) item {
                Text("Set a goal (a trip, a phone, an emergency fund) and add money to it as you save.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(goals, key = { it.id }) { g ->
                GoalCard(g, byGoal[g.id].orEmpty(), onContribute = { contributeTo = g },
                    onArchive = { vm.setArchived(g, !g.archived) }, onDelete = { deleting = g },
                    onDeleteContribution = { vm.deleteContribution(it) })
            }
        }
    }
    if (adding) AmountDialog("New goal", nameLabel = "Goal name", amountLabel = "Target (₹)",
        onSave = { name, paise -> vm.addGoal(name!!, paise); adding = false }, onDismiss = { adding = false })
    contributeTo?.let { g ->
        AmountDialog("Add to ${g.name}", nameLabel = "Note (optional)", nameRequired = false, amountLabel = "Amount (₹)",
            onSave = { note, paise -> vm.contribute(g.id, paise, note); contributeTo = null }, onDismiss = { contributeTo = null })
    }
    deleting?.let { g ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${g.name}?") },
            text = { Text("Its contributions are deleted too. Your transactions aren't affected.") },
            confirmButton = { TextButton(onClick = { vm.deleteGoal(g); deleting = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@Composable
private fun GoalCard(g: SavingsGoalEntity, list: List<GoalContributionEntity>, onContribute: () -> Unit, onArchive: () -> Unit,
                     onDelete: () -> Unit, onDeleteContribution: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val saved = GoalMath.saved(list.map { it.amountPaise })
    val pct = GoalMath.percent(saved, g.targetPaise)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.name + if (g.archived) " (archived)" else "", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("$pct%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp))
            Text("${FormatUtils.formatInr(saved)} of ${FormatUtils.formatInr(g.targetPaise)}" +
                (GoalMath.remaining(saved, g.targetPaise).takeIf { it > 0 }?.let { " · ${FormatUtils.formatInr(it)} to go" } ?: " · reached 🎉"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onContribute) { Text("Add money") }
                TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "History (${list.size})") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onArchive) { Text(if (g.archived) "Unarchive" else "Archive") }
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
            if (open) list.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(FormatUtils.formatShortDate(c.at) + (c.note?.let { " · $it" } ?: ""), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(FormatUtils.formatInr(c.amountPaise), style = MaterialTheme.typography.bodySmall)
                    IconButton(onClick = { onDeleteContribution(c.id) }) { Icon(Icons.Filled.Close, "Remove", Modifier.size(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun AmountDialog(title: String, nameLabel: String, amountLabel: String, nameRequired: Boolean = true,
                         onSave: (String?, Long) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    val paise = Money.parseToPaise(amount)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text(nameLabel) }, singleLine = true)
                OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() || it == '.' } }, label = { Text(amountLabel) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim().ifEmpty { null }, paise!!) },
            enabled = (paise ?: 0) > 0 && (!nameRequired || name.isNotBlank())) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
