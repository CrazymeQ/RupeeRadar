package com.expensetracker.ui.analytics

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.filter.SpendDrill
import com.expensetracker.data.insights.AnalyticsReport
import com.expensetracker.data.insights.ReportUnit
import com.expensetracker.data.insights.ReportWindow
import com.expensetracker.money.Money
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.HomePeriod
import com.expensetracker.ui.util.PeriodUnit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Four questions: how fast, how it compares by month, where it went, who was paid. */
@Composable
fun AnalyticsScreen(
    onOpenTags: () -> Unit = {},
    onShowTransactions: (SpendDrill) -> Unit = {},
    vm: AnalyticsViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val window = state.window
    val report = state.report
    if (window == null || report == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val byId = state.categories.associateBy { it.id }
    fun categoryName(id: Long) = byId[id]?.name ?: "Uncategorised"
    val label = periodLabel(state, window)
    val year = state.unit == ReportUnit.YEAR
    val thisName = if (window.isCurrent) (if (year) "Last 12 months" else "This month") else "Shown"
    val beforeName = if (year) "Year before" else "Month before"
    fun open(title: String, categories: Set<Long>? = null, from: Long = window.from, to: Long = window.to) =
        onShowTransactions(SpendDrill(from, to, title, categories))

    // The period rows stay put; only what they control scrolls.
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReportUnit.entries.forEach { unit ->
                    FilterChip(state.unit == unit, { vm.setUnit(unit) }, { Text(unit.label) }, Modifier.padding(end = 8.dp))
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { exportCsv(context, report, ::categoryName) }) { Icon(Icons.Filled.Share, "Export CSV") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier") }
                Text(label, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { vm.shift(1) }, enabled = state.offset < 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later")
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. How fast: the running total, then what that compares with.
            item(key = "pace") {
                val pointName = { i: Int ->
                    if (year) window.current.getOrNull(i)?.let { monthName(it.end) } ?: "" else "day ${i + 1}"
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaceChart(
                        report.running, report.previousRunning, report.forecast, report.previousSpend,
                        pointName = pointName, nowLabel = thisName, beforeLabel = beforeName
                    )
                    Text(headline(report, window, year), style = MaterialTheme.typography.bodyMedium)
                }
            }

            // On trial beside the line graph, until one of them is chosen.
            item(key = "bars_trial") {
                Section(if (year) "Alternative: month by month" else "Alternative: day by day") {
                    DailyBarsChart(
                        report.running, report.previousRunning.size,
                        pointName = { i ->
                            if (year) window.current.getOrNull(i)?.let { monthName(it.end) } ?: "" else "day ${i + 1}"
                        },
                        unit = if (year) "month" else "day"
                    )
                }
            }

            // 2. Money in against money out, month by month.
            item(key = "trend") {
                Section("Money in and out") {
                    val left = report.income - report.spend
                    Text(
                        if (report.income == 0L) "No income recorded in this period."
                        else "Received ${FormatUtils.formatInr(report.income)} · " +
                            if (left >= 0) "${FormatUtils.formatInr(left)} left over" else "${FormatUtils.formatInr(-left)} more spent than received",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TrendChart(report.trend, window.from) { bar ->
                        open("Spending · ${monthName(bar.cycle.end)}", from = bar.cycle.start, to = bar.cycle.end)
                    }
                    if (report.bills > 0 && report.spend > 0) Text(
                        "Recurring bills ${FormatUtils.formatInr(report.bills)} · everything else " +
                            FormatUtils.formatInr(report.spend - report.bills),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // 3. Where it went, and what changed.
            item(key = "categories") {
                Section("Where it went") {
                    if (report.categories.isEmpty()) Muted("No spending in this period.")
                    val top = report.categories.firstOrNull()?.paise ?: 1L
                    Column {
                        report.categories.forEach { line ->
                            val change = line.paise - line.previousPaise
                            BarRow(
                                categoryName(line.id), line.paise, top,
                                color = byId[line.id]?.let { com.expensetracker.ui.common.categoryUi(it.iconKey, it.colorHex).color } ?: Color.Gray,
                                note = when {
                                    line.previousPaise <= 0 -> "new"
                                    change > 0 -> "▲ ${shortRupees(change)}"
                                    change < 0 -> "▼ ${shortRupees(-change)}"
                                    else -> null
                                },
                                noteColor = if (change > 0 && line.previousPaise > 0) SemDanger else MaterialTheme.colorScheme.onSurfaceVariant
                            ) { open("${categoryName(line.id)} · $label", setOf(line.id)) }
                        }
                    }
                    if (report.categories.isNotEmpty()) Muted("▲▼ against the ${beforeName.lowercase()}" +
                        if (window.isCurrent) " by the same date" else "")
                }
            }

            // 4. Who was paid the most.
            if (report.merchants.isNotEmpty()) item(key = "merchants") {
                Section("Paid the most to") {
                    val top = report.merchants.first().paise
                    Column {
                        report.merchants.forEach { m ->
                            BarRow(m.name, m.paise, top, MaterialTheme.colorScheme.primary) {
                                onShowTransactions(SpendDrill(window.from, window.to, "${m.name} · $label", ids = m.rowIds))
                            }
                        }
                    }
                }
            }

            item(key = "tags") { TextButton(onClick = onOpenTags) { Text("Spend by tag ›") } }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private fun headline(report: AnalyticsReport, window: ReportWindow, year: Boolean): String {
    val before = if (year) "the year before" else "the month before"
    if (report.previousSpend <= 0) return "Nothing to compare with in $before."
    val diff = report.spend - report.previousSpend
    val at = if (window.isCurrent) " by this date" else ""
    return when {
        diff > 0 -> "${FormatUtils.formatInr(diff)} more than $before$at."
        diff < 0 -> "${FormatUtils.formatInr(-diff)} less than $before$at."
        else -> "Same as $before$at."
    }
}

private fun periodLabel(state: AnalyticsUiState, window: ReportWindow): String {
    if (state.unit == ReportUnit.MONTH) {
        return HomePeriod(PeriodUnit.MONTH, state.offset).label(System.currentTimeMillis(), state.monthStartDay)
    }
    val f = SimpleDateFormat("MMM yyyy", Locale.ENGLISH)
    return "${f.format(Date(window.current.first().end))} – ${f.format(Date(window.current.last().end))}"
}

private fun exportCsv(context: Context, report: AnalyticsReport, name: (Long) -> String) {
    try {
        val file = File(context.cacheDir, "expense_breakdown.csv")
        file.writeText("Category,Amount\n" + report.categories.joinToString("") { "${name(it.id)},${Money.toPlainRupees(it.paise)}\n" })
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export breakdown"))
    } catch (_: Exception) {
        android.widget.Toast.makeText(context, "Could not export", android.widget.Toast.LENGTH_SHORT).show()
    }
}
