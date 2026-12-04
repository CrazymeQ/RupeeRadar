package com.expensetracker.ui.charts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.util.FormatUtils

/** One row of a chart's "view as list" form. */
data class ChartRow(val label: String, val paise: Long, val note: String? = null)

/**
 * Title + chart, with a "View as list" switch that shows the same numbers as
 * plain rows (for screen readers, large fonts, or just reading exact values).
 */
@Composable
fun ChartFrame(title: String, rows: List<ChartRow>, modifier: Modifier = Modifier, chart: @Composable () -> Unit) {
    var asList by rememberSaveable(title) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { asList = !asList }) { Text(if (asList) "View as chart" else "View as list") }
        }
        if (!asList) chart()
        else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEach { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    r.note?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(FormatUtils.formatInr(r.paise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** Small pill showing the tapped value. */
@Composable
internal fun ValueTip(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 4.dp) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}
