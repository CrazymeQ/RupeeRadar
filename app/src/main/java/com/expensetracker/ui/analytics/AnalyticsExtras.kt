package com.expensetracker.ui.analytics

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.insights.Heatmap
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.transactions.DateDialog
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.widget.WidgetFormat
import java.util.Calendar

private val inr = WidgetFormat::rupees

/** Calendar heatmap of daily spend, one month (cycle) at a time. Tap a day for its total. */
@Composable
fun SpendHeatmap(vm: AnalyticsExtrasViewModel) {
    val s by vm.heatmap.collectAsState()
    val state = s ?: return
    var picked by remember(state.cycle.start) { mutableStateOf<Heatmap.Cell?>(null) }
    val primary = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Spending calendar", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.shiftHeatmap(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
            Text("${FormatUtils.formatShortDate(state.cycle.start)} – ${FormatUtils.formatShortDate(state.cycle.end)}", style = MaterialTheme.typography.labelMedium)
            IconButton(onClick = { vm.shiftHeatmap(1) }, enabled = state.offset < 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        state.weeks.forEach { week ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { cell ->
                    val color = when (cell.level) { 0 -> empty; else -> primary.copy(alpha = 0.2f + 0.2f * cell.level) }
                    Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(6.dp))
                        .background(if (cell.dayStart == null) androidx.compose.ui.graphics.Color.Transparent else color)
                        .then(if (cell.dayStart != null) Modifier.clickable { picked = cell }
                            .semantics(mergeDescendants = true) { contentDescription = "${FormatUtils.formatShortDate(cell.dayStart)}, ${FormatUtils.formatInr(cell.paise)}" }
                        else Modifier),
                        contentAlignment = Alignment.Center) {
                        cell.dayStart?.let { d ->
                            Text("${Calendar.getInstance().apply { timeInMillis = d }.get(Calendar.DAY_OF_MONTH)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (cell.level >= 3) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        Text(picked?.let { "${FormatUtils.formatFullDate(it.dayStart!!)}: ${inr(it.paise)}" } ?: "Month total ${inr(state.total)} · tap a day",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}

/** This vs last month by default; or any two date ranges. */
@Composable
fun PeriodComparison(vm: AnalyticsExtrasViewModel, categories: Map<Long, CategoryEntity>) {
    val s by vm.compare.collectAsState()
    val st = s ?: return
    var dialog by remember { mutableStateOf<String?>(null) }
    val r = st.ranges
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Compare", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!r.custom, { vm.setCustom(null) }, { Text("This vs last month") })
            FilterChip(r.custom, { if (!r.custom) vm.setCustom(r.copy(custom = true)) }, { Text("Custom") })
        }
        if (r.custom) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("A", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { dialog = "aFrom" }) { Text(FormatUtils.formatShortDate(r.aFrom)) }
                Text("–"); OutlinedButton(onClick = { dialog = "aTo" }) { Text(FormatUtils.formatShortDate(r.aTo)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("B", fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { dialog = "bFrom" }) { Text(FormatUtils.formatShortDate(r.bFrom)) }
                Text("–"); OutlinedButton(onClick = { dialog = "bTo" }) { Text(FormatUtils.formatShortDate(r.bTo)) }
            }
        }
        val aLabel = if (r.custom) "A" else "This"; val bLabel = if (r.custom) "B" else "Last"
        CompareRow("Total", inr(st.aTotal), inr(st.bTotal), pct(st.aTotal, st.bTotal), bold = true, aLabel = aLabel, bLabel = bLabel, header = true)
        st.rows.take(12).forEach { row ->
            CompareRow(row.categoryId?.let { categories[it]?.name } ?: "Uncategorised", inr(row.aPaise), inr(row.bPaise), row.pct)
        }
    }
    fun day(ms: Long, end: Boolean) = Calendar.getInstance().apply {
        timeInMillis = ms; set(Calendar.HOUR_OF_DAY, if (end) 23 else 0); set(Calendar.MINUTE, if (end) 59 else 0)
        set(Calendar.SECOND, if (end) 59 else 0); set(Calendar.MILLISECOND, if (end) 999 else 0)
    }.timeInMillis
    when (dialog) {
        "aFrom" -> DateDialog(r.aFrom, { vm.setCustom(r.copy(aFrom = day(it, false))) }, { dialog = null })
        "aTo"   -> DateDialog(r.aTo, { vm.setCustom(r.copy(aTo = day(it, true))) }, { dialog = null })
        "bFrom" -> DateDialog(r.bFrom, { vm.setCustom(r.copy(bFrom = day(it, false))) }, { dialog = null })
        "bTo"   -> DateDialog(r.bTo, { vm.setCustom(r.copy(bTo = day(it, true))) }, { dialog = null })
    }
}

private fun pct(a: Long, b: Long): Int? = if (b <= 0) null else ((a - b) * 100 / b).toInt()

@Composable
private fun CompareRow(name: String, a: String, b: String, pct: Int?, bold: Boolean = false,
                       aLabel: String = "", bLabel: String = "", header: Boolean = false) {
    if (header) Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1.4f))
        Text(aLabel, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
        Text(bLabel, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.weight(0.7f))
    }
    val w = if (bold) FontWeight.SemiBold else FontWeight.Normal
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1.4f), fontWeight = w, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        Text(a, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = w, style = MaterialTheme.typography.bodySmall)
        Text(b, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = w, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(pct?.let { if (it > 0) "+$it%" else "$it%" } ?: "new", Modifier.weight(0.7f), textAlign = TextAlign.End,
            style = MaterialTheme.typography.labelSmall,
            color = when { pct == null -> MaterialTheme.colorScheme.onSurfaceVariant; pct > 0 -> SemDanger; else -> MaterialTheme.colorScheme.primary })
    }
}
