package com.expensetracker.ui.analytics

import com.expensetracker.money.Money
import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategorySum
import com.expensetracker.ui.common.TimeframeSelector
import com.expensetracker.ui.util.FormatUtils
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
        contentPadding = PaddingValues(bottom = 96.dp)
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

        // ── Charts (Compose Canvas, Phase 7) ──────────────────────────────────
        item(key = "trend_chart") {
            val pts = state.dailySpend.map { com.expensetracker.ui.charts.LinePoint(it.day.substring(8), it.total, dayTip(it.day)) }
            com.expensetracker.ui.charts.ChartFrame("Daily spend", pts.map { com.expensetracker.ui.charts.ChartRow(it.tip, it.paise) }) {
                if (pts.isEmpty()) EmptyChart("No spend data for ${state.timeframe.label}")
                else com.expensetracker.ui.charts.SpendLineChart(pts)
            }
        }
        item(key = "pie_chart") {
            val slices = com.expensetracker.ui.charts.ChartMath.slices(state.categorySpend.map { it.total }).map { sl ->
                val cat = sl.index?.let { catById[state.categorySpend[it].categoryId] }
                com.expensetracker.ui.charts.DonutSlice(
                    if (sl.index == null) "Other" else cat?.name ?: "Uncategorised", sl.value,
                    cat?.let { com.expensetracker.ui.common.categoryUi(it.iconKey, it.colorHex).color } ?: Color.Gray)
            }
            com.expensetracker.ui.charts.ChartFrame("Spend by category",
                slices.map { com.expensetracker.ui.charts.ChartRow(it.label, it.paise, "${com.expensetracker.ui.charts.ChartMath.percent(it.paise, state.totalSpend)}%") }) {
                if (slices.isEmpty()) EmptyChart("No category data for ${state.timeframe.label}")
                else com.expensetracker.ui.charts.SpendDonut(slices)
            }
        }
        item(key = "bar_chart") {
            val bars = state.categorySpend.map { sum ->
                val cat = catById[sum.categoryId]
                com.expensetracker.ui.charts.Bar(cat?.name ?: "Uncategorised", sum.total,
                    cat?.let { com.expensetracker.ui.common.categoryUi(it.iconKey, it.colorHex).color } ?: Color.Gray)
            }
            if (bars.isNotEmpty()) com.expensetracker.ui.charts.ChartFrame("Category breakdown",
                bars.map { com.expensetracker.ui.charts.ChartRow(it.label, it.paise) }) {
                com.expensetracker.ui.charts.SpendBars(bars) { i ->
                    val id = state.categorySpend[i].categoryId
                    if (id != null && com.expensetracker.data.organize.CategoryTree.hasChildren(id, state.categories)) drill = id
                }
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

/** "2026-12-04" → "4 Dec". */
private fun dayTip(iso: String): String {
    val m = listOf("Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec")
    return runCatching { "${iso.substring(8).toInt()} ${m[iso.substring(5, 7).toInt() - 1]}" }.getOrDefault(iso)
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
