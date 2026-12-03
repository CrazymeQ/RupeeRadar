package com.expensetracker.ui.recurring

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.recurring.RecurringDraft
import com.expensetracker.ui.util.FormatUtils

/** Settings → Recurring payments (and Home "See all"): suggestions, tracked items, add, reminders toggle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringScreen(onBack: () -> Unit, vm: RecurringViewModel = viewModel()) {
    val s by vm.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<RecurringEntity?>(null) }
    val setReminders = rememberReminderSetter(vm)
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Recurring payments") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { IconButton(onClick = { vm.findNew() }) { Icon(Icons.Filled.Refresh, "Look for recurring payments") } }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { editing = RecurringDraft.blank(System.currentTimeMillis()) },
                icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") })
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Payment reminders", style = MaterialTheme.typography.bodyLarge)
                        Text("3 days before bills, EMIs, SIPs and card dues — and payments you made around this date last month",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(s.remindersEnabled, { setReminders(it) })
                }
            }
            if (s.billsPerMonthPaise > 0 || s.investPerMonthPaise > 0) item {
                Text("Bills & EMIs ${FormatUtils.formatInr(s.billsPerMonthPaise)}/mo · Investments ${FormatUtils.formatInr(s.investPerMonthPaise)}/mo",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
            }

            if (s.suggestions.isNotEmpty()) {
                item { Header("Suggested (${s.suggestions.size})", "Found in your history. Confirm to track, dismiss to never see it again.") }
                items(s.suggestions, key = { "s${it.id}" }) { item ->
                    ItemCard(item, null) {
                        TextButton(onClick = { vm.dismiss(item) }) { Text("Dismiss") }
                        TextButton(onClick = { editing = item }) { Text("Edit") }
                        Button(onClick = { vm.confirm(item) }) { Text("Confirm") }
                    }
                }
            }

            item { Header("Tracking (${s.confirmed.size})", if (s.confirmed.isEmpty()) "Nothing yet — confirm a suggestion or tap Add." else null) }
            items(s.confirmed, key = { "c${it.id}" }) { item ->
                val due = s.commitments.firstOrNull { it.recurringId == item.id }
                ItemCard(item, s.monthsLeft[item.id], due?.let { if (it.paid) "Paid this month ✓" else dueText(it.daysUntilDue) }) {
                    TextButton(onClick = { vm.stopTracking(item) }) { Text("Stop tracking", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { editing = item }) { Text("Edit") }
                }
            }
        }
    }

    editing?.let { item ->
        RecurringItemDialog(item, onSave = { vm.save(it); editing = null }, onDismiss = { editing = null })
    }
}

@Composable
private fun Header(title: String, hint: String?) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ItemCard(item: RecurringEntity, monthsLeft: Int?, status: String? = null, actions: @Composable RowScope.() -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        listOfNotNull(kindLabel(item.kind), "monthly on the ${ordinal(item.dayOfMonth)}",
                            monthsLeft?.let { "$it months left" }, status).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(FormatUtils.formatInr(item.expectedPaise), style = MaterialTheme.typography.titleMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

private fun ordinal(d: Int) = d.toString() + when {
    d in 11..13 -> "th"; d % 10 == 1 -> "st"; d % 10 == 2 -> "nd"; d % 10 == 3 -> "rd"; else -> "th"
}
