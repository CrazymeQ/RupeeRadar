package com.expensetracker.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.util.FormatUtils
import kotlin.math.atan2
import kotlin.math.hypot

data class DonutSlice(val label: String, val paise: Long, val color: Color)

/** Donut with the total (or the tapped slice) in the middle and a legend beside it. */
@Composable
fun SpendDonut(slices: List<DonutSlice>, modifier: Modifier = Modifier) {
    val shown = slices.filter { it.paise > 0 }
    if (shown.isEmpty()) return
    val total = shown.sumOf { it.paise }
    val values = shown.map { it.paise }
    val gap = MaterialTheme.colorScheme.surface
    var picked by remember(slices) { mutableStateOf<Int?>(null) }

    Row(modifier.fillMaxWidth().semantics {
        contentDescription = "Donut chart: " + shown.joinToString { "${it.label} ${ChartMath.percent(it.paise, total)}%" }
    }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().pointerInput(shown) {
                detectTapGestures { o ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = minOf(size.width, size.height) / 2f
                    val d = hypot(o.x - c.x, o.y - c.y)
                    if (d < r * 0.55f || d > r) { picked = null; return@detectTapGestures }
                    val deg = Math.toDegrees(atan2((o.y - c.y).toDouble(), (o.x - c.x).toDouble())).toFloat() + 90f
                    picked = ChartMath.sliceAt(deg, values).takeIf { it != picked }
                }
            }) {
                val stroke = size.minDimension * 0.2f
                val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                var start = -90f
                shown.forEachIndexed { i, s ->
                    val sweep = (s.paise.toDouble() / total * 360.0).toFloat()
                    val w = if (picked == i) stroke * 1.18f else stroke
                    drawArc(s.color, start, sweep, false, Offset(inset, inset), arc, style = Stroke(w))
                    if (shown.size > 1) drawArc(gap, start + sweep - 0.8f, 0.8f, false, Offset(inset, inset), arc, style = Stroke(stroke * 1.2f))
                    start += sweep
                }
            }
            val p = picked
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (p == null) "Total" else shown[p].label, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 90.dp))
                Text(FormatUtils.formatInrCompact(if (p == null) total else shown[p].paise), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                if (p != null) Text("${ChartMath.percent(shown[p].paise, total)}%", style = MaterialTheme.typography.labelSmall)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(s.color, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(s.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        fontWeight = if (picked == i) FontWeight.SemiBold else null)
                    Text("${ChartMath.percent(s.paise, total)}%", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
