package com.expensetracker.ui.analytics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.data.insights.TrendBar
import com.expensetracker.ui.util.FormatUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ₹950, ₹45k, ₹1.2L, ₹3.4Cr: short enough to sit on a bar. */
fun shortRupees(paise: Long): String {
    val r = Math.abs(paise) / 100
    fun tenths(unit: Long, suffix: String): String {
        val t = r * 10 / unit
        return if (t % 10 == 0L || t >= 100) "${t / 10}$suffix" else "${t / 10}.${t % 10}$suffix"
    }
    val body = when {
        r >= 10_000_000 -> tenths(10_000_000, "Cr")
        r >= 100_000 -> tenths(100_000, "L")
        r >= 1_000 -> tenths(1_000, "k")
        else -> "$r"
    }
    return (if (paise < 0) "-₹" else "₹") + body
}

fun monthName(t: Long): String = SimpleDateFormat("MMM", Locale.ENGLISH).format(Date(t))

/** Running total: this period as a solid line, the previous one dashed. Touch to read a point. */
@Composable
fun PaceChart(current: List<Long>, previous: List<Long>, pointName: (Int) -> String, nowLabel: String, beforeLabel: String) {
    val size = maxOf(current.size, previous.size)
    if (size == 0) return
    var picked by remember(current, previous) { mutableStateOf<Int?>(null) }
    val main = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val top = maxOf(current.maxOrNull() ?: 0L, previous.maxOrNull() ?: 0L, 1L)

    fun indexAt(x: Float, width: Int) = Math.round(x / width * (size - 1)).coerceIn(0, size - 1)

    Canvas(
        Modifier.fillMaxWidth().height(140.dp)
            .semantics { contentDescription = "$nowLabel ${shortRupees(current.lastOrNull() ?: 0)}, $beforeLabel ${shortRupees(previous.lastOrNull() ?: 0)}" }
            .pointerInput(size) { detectTapGestures { picked = indexAt(it.x, this.size.width) } }
            .pointerInput(size) { detectHorizontalDragGestures { change, _ -> picked = indexAt(change.position.x, this.size.width) } }
    ) {
        val w = this.size.width
        val h = this.size.height - 4.dp.toPx()
        fun point(i: Int, v: Long) = Offset(
            if (size == 1) 0f else w * i / (size - 1),
            2.dp.toPx() + h - h * (v.coerceAtLeast(0).toFloat() / top.toFloat())
        )
        fun line(values: List<Long>) = Path().apply {
            values.forEachIndexed { i, v -> point(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
        }
        drawLine(grid, Offset(0f, this.size.height), Offset(w, this.size.height), 1.dp.toPx())
        drawPath(line(previous), muted, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
        drawPath(line(current), main, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        current.lastOrNull()?.let { drawCircle(main, 5.dp.toPx(), point(current.size - 1, it)) }
        picked?.let { i ->
            val x = point(i, 0).x
            drawLine(grid, Offset(x, 0f), Offset(x, this.size.height), 1.dp.toPx())
            current.getOrNull(i)?.let { drawCircle(main, 4.dp.toPx(), point(i, it)) }
            previous.getOrNull(i)?.let { drawCircle(muted, 4.dp.toPx(), point(i, it)) }
        }
    }
    val i = picked
    Text(
        if (i == null) "━ $nowLabel    ┄ $beforeLabel    Touch the chart for amounts"
        else listOfNotNull(
            "By ${pointName(i)}",
            current.getOrNull(i)?.let { "$nowLabel ${FormatUtils.formatInr(it)}" },
            previous.getOrNull(i)?.let { "$beforeLabel ${FormatUtils.formatInr(it)}" },
        ).joinToString(" · "),
        style = MaterialTheme.typography.labelSmall, color = muted
    )
}

/** Spend per month as bars, income as a tick on the same scale. Tap a month to see its payments. */
@Composable
fun TrendChart(bars: List<TrendBar>, selectedFrom: Long, onOpen: (TrendBar) -> Unit) {
    val top = bars.maxOfOrNull { maxOf(it.spend, it.income) }?.coerceAtLeast(1) ?: return
    val main = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val few = bars.size <= 6
    val height = 120.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (few) 8.dp else 2.dp)) {
        bars.forEach { bar ->
            val name = monthName(bar.cycle.end)
            Column(
                Modifier.weight(1f).clickable(onClickLabel = "Show payments") { onOpen(bar) }
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$name: spent ${shortRupees(bar.spend)}, received ${shortRupees(bar.income)}"
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (few) Text(shortRupees(bar.spend), style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1)
                Canvas(Modifier.fillMaxWidth().height(height)) {
                    val h = size.height - 2.dp.toPx()
                    val barH = h * (bar.spend.coerceAtLeast(0).toFloat() / top.toFloat())
                    val barW = minOf(size.width, 28.dp.toPx())
                    drawRoundRect(
                        if (bar.cycle.start >= selectedFrom) main else main.copy(alpha = 0.45f),
                        topLeft = Offset((size.width - barW) / 2, size.height - barH),
                        size = androidx.compose.ui.geometry.Size(barW, barH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                    )
                    if (bar.income > 0) {
                        val y = size.height - h * (bar.income.toFloat() / top.toFloat())
                        drawLine(ink, Offset((size.width - barW) / 2, y), Offset((size.width + barW) / 2, y), 2.dp.toPx())
                    }
                }
                Text(if (few) name else name.take(1), style = MaterialTheme.typography.labelSmall, color = muted,
                    textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
    Text("▮ spent    ─ income    Tap a month for its payments", style = MaterialTheme.typography.labelSmall, color = muted)
}

/** One line of a sorted bar list: name, amount, a bar to scale, and an optional change note. */
@Composable
fun BarRow(name: String, paise: Long, top: Long, color: Color, note: String? = null, noteColor: Color = Color.Unspecified, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Show payments", onClick = onClick).padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = noteColor)
            Text(FormatUtils.formatInr(paise), style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.fillMaxWidth((paise.toFloat() / top.coerceAtLeast(1).toFloat()).coerceIn(0.01f, 1f))
            .height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}
