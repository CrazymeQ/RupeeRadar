package com.expensetracker.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.util.FormatUtils

/** A point on the line: x label (e.g. "04") and its value. */
data class LinePoint(val label: String, val paise: Long, val tip: String = label)

/** Line + soft fill, three gridlines with ₹ labels, tap a point for its value. */
@Composable
fun SpendLineChart(points: List<LinePoint>, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 200.dp) {
    if (points.isEmpty()) return
    val top = ChartMath.niceCeiling(points.maxOf { it.paise })
    val ticks = ChartMath.ticks(top)
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val total = points.sumOf { it.paise }
    val peak = points.maxBy { it.paise }

    Column(modifier.semantics {
        contentDescription = "Line chart, ${points.size} days, total ${FormatUtils.formatInr(total)}, " +
            "highest ${FormatUtils.formatInr(peak.paise)} on ${peak.tip}"
    }) {
        Row(Modifier.height(height)) {
            Column(Modifier.fillMaxHeight().padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                ticks.reversed().forEach { Text(FormatUtils.formatInrCompact(it), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Canvas(Modifier.fillMaxSize().padding(vertical = 7.dp).pointerInput(points) {
                    detectTapGestures { o -> picked = ChartMath.nearestIndex(o.x, size.width.toFloat(), points.size).takeIf { it != picked } }
                }) {
                    ticks.forEach { t ->
                        val y = size.height * (1f - ChartMath.fraction(t, top))
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                    val step = if (points.size > 1) size.width / (points.size - 1) else 0f
                    val xy = points.mapIndexed { i, p -> Offset(if (points.size > 1) i * step else size.width / 2, size.height * (1f - ChartMath.fraction(p.paise, top))) }
                    val path = Path().apply { xy.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                    val fill = Path().apply { addPath(path); lineTo(xy.last().x, size.height); lineTo(xy.first().x, size.height); close() }
                    drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), line.copy(alpha = 0.02f))))
                    drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (points.size <= 40) xy.forEach { drawCircle(line, 2.5.dp.toPx(), it) }
                    picked?.let { i ->
                        drawLine(line.copy(alpha = 0.5f), Offset(xy[i].x, 0f), Offset(xy[i].x, size.height), strokeWidth = 1.dp.toPx())
                        drawCircle(line, 5.dp.toPx(), xy[i])
                    }
                }
                picked?.let { i -> ValueTip("${points[i].tip} · ${FormatUtils.formatInr(points[i].paise)}", Modifier.align(Alignment.TopEnd)) }
            }
        }
        // x labels: first, middle, last
        Row(Modifier.fillMaxWidth().padding(start = 40.dp, top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, points.size / 2, points.lastIndex).distinct().forEach {
                Text(points[it].label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
