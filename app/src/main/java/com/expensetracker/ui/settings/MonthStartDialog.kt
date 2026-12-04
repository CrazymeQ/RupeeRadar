package com.expensetracker.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.cycle.SalaryDetector
import com.expensetracker.widget.WidgetFormat

/** "Usual salary day": the user's month runs from this day (spec Phase 6). 1 = calendar month. */
@Composable
fun MonthStartDialog(current: Int, salary: SalaryDetector.Salary?, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var day by remember { mutableIntStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Usual salary day") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your month, budgets and insights start on this day. If it's past the end of a short month, the last day is used.",
                    style = MaterialTheme.typography.bodySmall)
                if (salary != null) AssistChip(onClick = { day = salary.suggestedStartDay },
                    label = { Text("Suggested: ${MonthCycle.dayLabel(salary.suggestedStartDay)} — salary about ${WidgetFormat.rupees(salary.typicalPaise)}") })
                LazyVerticalGrid(GridCells.Fixed(7), Modifier.heightIn(max = 260.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items((1..31).toList()) { d ->
                        val selected = d == day
                        FilledTonalButton(onClick = { day = d }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(36.dp),
                            colors = if (selected) ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary) else ButtonDefaults.filledTonalButtonColors()) {
                            Text("$d", textAlign = TextAlign.Center)
                        }
                    }
                }
                Text(if (day == 1) "Calendar months (1st to last day)." else "Months run from the ${MonthCycle.dayLabel(day)} to the day before the next ${MonthCycle.dayLabel(day)}.",
                    style = MaterialTheme.typography.labelMedium)
            }
        },
        confirmButton = { TextButton(onClick = { onPick(day) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
