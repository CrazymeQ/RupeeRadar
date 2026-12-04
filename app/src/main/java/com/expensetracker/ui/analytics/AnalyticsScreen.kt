package com.expensetracker.ui.analytics

import com.expensetracker.money.Money
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategorySum
import com.expensetracker.data.db.DailySpend
import com.expensetracker.ui.common.TimeframeSelector
import com.expensetracker.ui.util.FormatUtils
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.*
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import java.io.File
import java.io.FileWriter

@Composable
fun AnalyticsScreen(
    onOpenTags: () -> Unit = {},
    vm: AnalyticsViewModel = viewModel(),
    extras: AnalyticsExtrasViewModel = viewModel(),
    insightsVm: com.expensetracker.ui.insights.InsightsViewModel = viewModel()
) {
    val state   by vm.uiState.collectAsState()
    val context = LocalContext.current
    val catById = state.categories.associateBy { it.id }
    var drill by remember { mutableStateOf<Long?>(null) }

    if (state.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    LazyColumn(
        modifier       = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // ── Timeframe selector ────────────────────────────────────────────────
        item(key = "timeframe_selector") {
            TimeframeSelector(
                selected = state.timeframe,
                onSelect = { vm.setTimeframe(it) },
                modifier = Modifier.fillMaxWidth()
            )
        }

        // ── Surge badges ──────────────────────────────────────────────────────
        if (state.surges.isNotEmpty()) {
            item(key = "surge_title") {
                Text("Spending Surges",
                    style    = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
            }
            item(key = "surge_chips") {
                Row(
                    modifier  = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.surges.forEach { surge ->
                        AssistChip(
                            onClick      = {},
                            label        = { Text("${surge.categoryName} +${surge.pctIncrease}%") },
                            leadingIcon  = {
                                Icon(Icons.Filled.TrendingUp, null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp))
                            },
                            colors       = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                labelColor     = MaterialTheme.colorScheme.onErrorContainer
                            )
                        )
                    }
                }
            }
        }

        // ── Phase 6: insights, calendar, comparison ──────────────────────────
        item(key = "insights") { com.expensetracker.ui.insights.InsightCards(insightsVm, "Insights this month") }
        item(key = "heatmap") { SpendHeatmap(extras) }
        item(key = "compare") { PeriodComparison(extras, catById) }
        item(key = "tags_link") {
            TextButton(onClick = onOpenTags, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Spend by tag (trips, events) ›") }
        }

        // ── Daily trend line chart ─────────────────────────────────────────────
        item(key = "trend_chart") {
            SectionTitle("Daily Spend Trend")
            if (state.dailySpend.isEmpty()) {
                EmptyChart("No spend data for ${state.timeframe.label}")
            } else {
                TrendLineChart(state.dailySpend)
            }
        }

        // ── Pie chart ─────────────────────────────────────────────────────────
        item(key = "pie_chart") {
            SectionTitle("Spend by Category")
            if (state.categorySpend.isEmpty()) {
                EmptyChart("No category data for ${state.timeframe.label}")
            } else {
                SpendPieChart(state.categorySpend, catById)
            }
        }

        // ── Horizontal bar chart ──────────────────────────────────────────────
        item(key = "bar_chart") {
            SectionTitle("Category Breakdown")
            if (state.categorySpend.isEmpty()) {
                EmptyChart("")
            } else {
                SpendBarChart(state.categorySpend, catById)
            }
        }

        // ── Tabular view ──────────────────────────────────────────────────────
        item(key = "breakdown_header") {
            Row(
                modifier              = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment     = Alignment.CenterVertically
            ) {
                Text("Breakdown", style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = { exportCsv(context, state.categorySpend, catById) }) {
                    Icon(Icons.Filled.Share, "Export CSV")
                }
            }
        }
        item(key = "breakdown_col_header") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)) {
                Text("Category", Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium)
                Text("Amount",
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        items(state.categorySpend, key = { "cat_breakdown_${it.categoryId}" }) { sum ->
            val cat = catById[sum.categoryId]
            val hasKids = cat != null && com.expensetracker.data.organize.CategoryTree.hasChildren(cat.id, state.categories)
            Row(
                Modifier.fillMaxWidth()
                    .then(if (hasKids) Modifier.clickable { drill = cat!!.id } else Modifier)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text((cat?.name ?: "Unknown") + if (hasKids) "  ›" else "",
                    style    = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f))
                Text(FormatUtils.formatInr(sum.total),
                    style      = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
            }
            HorizontalDivider(thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        if (state.categorySpend.isNotEmpty()) {
            item(key = "breakdown_total") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total", style = MaterialTheme.typography.titleSmall)
                    Text(FormatUtils.formatInr(state.totalSpend),
                        style      = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    drill?.let { DrillDownDialog(it, state.rawCategorySpend, state.categories) { drill = null } }
}

@Composable
private fun DrillDownDialog(parentId: Long, raw: Map<Long?, Long>, cats: List<com.expensetracker.data.db.CategoryEntity>, onDismiss: () -> Unit) {
    val rows = com.expensetracker.data.organize.CategoryTree.drillDown(parentId, raw, com.expensetracker.data.organize.CategoryTree.parentMap(cats))
    val byId = cats.associateBy { it.id }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(byId[parentId]?.name ?: "Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows.forEach { (id, v) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(if (id == parentId) "${byId[id]?.name} (not in a sub-category)" else byId[id]?.name ?: "?", Modifier.weight(1f))
                        Text(FormatUtils.formatInr(v), fontWeight = FontWeight.Medium)
                    }
                }
                if (rows.isEmpty()) Text("No spend in this period.")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

// ── MPAndroidChart composables ────────────────────────────────────────────────

@Composable
private fun TrendLineChart(data: List<DailySpend>) {
    val primaryColor  = MaterialTheme.colorScheme.primary.toArgb()
    val onSurface     = MaterialTheme.colorScheme.onSurface.toArgb()
    var highlightedLabel by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            factory = { ctx ->
                LineChart(ctx).apply {
                    description.isEnabled = false
                    legend.isEnabled      = false
                    setTouchEnabled(true)
                    setDrawGridBackground(false)
                    xAxis.apply {
                        position           = XAxis.XAxisPosition.BOTTOM
                        granularity        = 1f
                        setDrawGridLines(false)
                        labelRotationAngle = -45f
                        textSize           = 11f
                        textColor          = onSurface
                    }
                    axisLeft.apply {
                        setDrawGridLines(true)
                        textSize  = 11f
                        textColor = onSurface
                        valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
                            override fun getFormattedValue(value: Float) =
                                if (value >= 1000f) "₹${(value / 1000).toInt()}k" else "₹${value.toInt()}"
                        }
                    }
                    axisRight.isEnabled = false
                    setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                            if (e != null) {
                                val idx = e.x.toInt().coerceIn(0, data.lastIndex)
                                highlightedLabel = "${FormatUtils.formatInr(data[idx].total)}  ${data[idx].day.substring(5)}"
                            }
                        }
                        override fun onNothingSelected() { highlightedLabel = null }
                    })
                }
            },
            update = { chart ->
                val entries = data.mapIndexed { i, d -> Entry(i.toFloat(), Money.toChartValue(d.total)) }
                val ds = LineDataSet(entries, "").apply {
                    color             = primaryColor
                    lineWidth         = 2f
                    setDrawCircles(true)
                    circleRadius      = 3f
                    circleColors      = listOf(primaryColor)
                    setDrawFilled(true)
                    fillAlpha         = 40
                    fillColor         = primaryColor
                    mode              = LineDataSet.Mode.CUBIC_BEZIER
                    setDrawValues(false)
                    highLightColor    = primaryColor
                }
                chart.xAxis.valueFormatter = IndexAxisValueFormatter(
                    data.map { it.day.substring(8) } // "DD"
                )
                chart.data = LineData(ds)
                chart.invalidate()
            }
        )

        // Highlight overlay
        highlightedLabel?.let { label ->
            Surface(
                modifier      = Modifier.align(Alignment.TopEnd).padding(top = 4.dp),
                shape         = MaterialTheme.shapes.small,
                color         = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 4.dp
            ) {
                Text(
                    text     = label,
                    style    = MaterialTheme.typography.labelMedium,
                    color    = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SpendPieChart(
    data: List<CategorySum>,
    catById: Map<Long, CategoryEntity>
) {
    val onSurface = MaterialTheme.colorScheme.onSurface.toArgb()
    var highlightedLabel by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp),
            factory = { ctx ->
                PieChart(ctx).apply {
                    description.isEnabled = false
                    legend.apply {
                        isEnabled   = true
                        textSize    = 12f
                        textColor   = onSurface
                    }
                    isDrawHoleEnabled     = true
                    holeRadius            = 40f
                    setUsePercentValues(true)
                    setEntryLabelTextSize(11f)
                    setEntryLabelColor(AndroidColor.WHITE)
                    setHoleColor(AndroidColor.TRANSPARENT)
                    setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                            if (e is PieEntry) {
                                highlightedLabel = "${e.label}: ${FormatUtils.formatInr(
                                    data.firstOrNull { catById[it.categoryId]?.name == e.label }?.total ?: 0L
                                )}"
                            }
                        }
                        override fun onNothingSelected() { highlightedLabel = null }
                    })
                }
            },
            update = { chart ->
                val entries = data.mapNotNull { sum ->
                    val cat = catById[sum.categoryId] ?: return@mapNotNull null
                    PieEntry(Money.toChartValue(sum.total), cat.name)
                }
                val colors = data.mapNotNull { sum ->
                    val cat = catById[sum.categoryId] ?: return@mapNotNull null
                    runCatching { AndroidColor.parseColor(cat.colorHex) }.getOrDefault(AndroidColor.GRAY)
                }
                val ds = PieDataSet(entries, "").apply {
                    setColors(colors)
                    valueTextSize  = 11f
                    valueTextColor = AndroidColor.WHITE
                    setDrawValues(true)
                    valueFormatter = com.github.mikephil.charting.formatter.PercentFormatter(chart)
                }
                chart.legend.textColor = onSurface
                chart.data = PieData(ds)
                chart.invalidate()
            }
        )

        highlightedLabel?.let { label ->
            Surface(
                modifier      = Modifier.align(Alignment.TopEnd).padding(top = 4.dp),
                shape         = MaterialTheme.shapes.small,
                color         = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 4.dp
            ) {
                Text(
                    text     = label,
                    style    = MaterialTheme.typography.labelMedium,
                    color    = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SpendBarChart(
    data: List<CategorySum>,
    catById: Map<Long, CategoryEntity>
) {
    val onSurface = MaterialTheme.colorScheme.onSurface.toArgb()
    var highlightedLabel by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .height((data.size * 44 + 60).coerceAtLeast(140).dp),
            factory = { ctx ->
                BarChart(ctx).apply {
                    description.isEnabled = false
                    legend.isEnabled      = false
                    setDrawGridBackground(false)
                    setDrawValueAboveBar(true)
                    xAxis.apply {
                        position    = XAxis.XAxisPosition.BOTTOM
                        setDrawGridLines(false)
                        granularity = 1f
                        textSize    = 11f
                        textColor   = onSurface
                        labelRotationAngle = -30f
                    }
                    axisLeft.apply {
                        textSize  = 11f
                        textColor = onSurface
                        valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
                            override fun getFormattedValue(value: Float) =
                                if (value >= 1000f) "₹${(value / 1000).toInt()}k" else "₹${value.toInt()}"
                        }
                    }
                    axisRight.isEnabled = false
                    setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                        override fun onValueSelected(e: Entry?, h: Highlight?) {
                            if (e is BarEntry) {
                                val idx = e.x.toInt().coerceIn(0, data.lastIndex)
                                val cat = catById[data[idx].categoryId]?.name ?: ""
                                highlightedLabel = "$cat: ${FormatUtils.formatInr(data[idx].total)}"
                            }
                        }
                        override fun onNothingSelected() { highlightedLabel = null }
                    })
                }
            },
            update = { chart ->
                val entries = data.mapIndexed { i, sum -> BarEntry(i.toFloat(), Money.toChartValue(sum.total)) }
                val colors  = data.mapNotNull { sum ->
                    val cat = catById[sum.categoryId] ?: return@mapNotNull AndroidColor.GRAY
                    runCatching { AndroidColor.parseColor(cat.colorHex) }.getOrDefault(AndroidColor.GRAY)
                }
                val ds = BarDataSet(entries, "").apply {
                    setColors(colors)
                    setDrawValues(true)
                    valueTextSize  = 10f
                    valueTextColor = onSurface
                    valueFormatter = object : com.github.mikephil.charting.formatter.ValueFormatter() {
                        override fun getFormattedValue(value: Float) =
                            if (value >= 1000f) "₹${(value / 1000).toInt()}k" else "₹${value.toInt()}"
                    }
                }
                chart.xAxis.valueFormatter = IndexAxisValueFormatter(
                    data.map { catById[it.categoryId]?.name ?: "" }
                )
                chart.xAxis.textColor = onSurface
                chart.axisLeft.textColor = onSurface
                chart.data = BarData(ds).apply { barWidth = 0.6f }
                chart.invalidate()
            }
        )

        highlightedLabel?.let { label ->
            Surface(
                modifier      = Modifier.align(Alignment.TopEnd).padding(top = 4.dp),
                shape         = MaterialTheme.shapes.small,
                color         = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 4.dp
            ) {
                Text(
                    text     = label,
                    style    = MaterialTheme.typography.labelMedium,
                    color    = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

// ── CSV export ────────────────────────────────────────────────────────────────

private fun exportCsv(
    context: Context,
    data: List<CategorySum>,
    catById: Map<Long, CategoryEntity>
) {
    try {
        val file = File(context.cacheDir, "expense_breakdown.csv")
        FileWriter(file).use { w ->
            w.write("Category,Amount\n")
            data.forEach { sum ->
                val name = catById[sum.categoryId]?.name ?: "Unknown"
                w.write("$name,${Money.toPlainRupees(sum.total)}\n")
            }
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export breakdown"))
    } catch (_: Exception) {
        // Silently ignore if FileProvider not yet configured
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

@Composable
private fun SectionTitle(text: String) {
    Text(
        text     = text,
        style    = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
    )
}

@Composable
private fun EmptyChart(msg: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(80.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(msg, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)
    }
}
