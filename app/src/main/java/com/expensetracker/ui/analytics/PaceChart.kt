package com.expensetracker.ui.analytics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.theme.Motion
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.theme.SemSuccess
import com.expensetracker.ui.util.FormatUtils

/** 0 → 1 once for each new [key]; stays at 1 when scrolled away and back. */
@Composable
private fun entrance(key: Int, millis: Int): State<Float> {
    var played by rememberSaveable { mutableStateOf<Int?>(null) }
    val t = remember(key) { Animatable(if (played == key) 1f else 0f) }
    LaunchedEffect(key) {
        t.animateTo(1f, tween(millis, easing = Motion.EaseOut))
        played = key
    }
    return t.asState()
}

/** Tap or drag across a chart of [size] points, with a tick under the finger. */
@Composable
private fun Modifier.scrub(size: Int, picked: Int?, onPick: (Int) -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(picked)
    fun pick(x: Float, width: Int) {
        val i = (x / width * size).toInt().coerceIn(0, size - 1)
        if (i != current) {
            onPick(i)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    return pointerInput(size) { detectTapGestures { pick(it.x, this.size.width) } }
        .pointerInput(size) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, this.size.width) } }
}

/**
 * Running total as a shaded curve: green when behind the previous period (dashed), red when
 * ahead. On arrival the amount counts up while a dot draws the line, then the dotted run to
 * the likely total appears. Touch and drag to read any point.
 */
@Composable
fun PaceChart(
    current: List<Long>, previous: List<Long>, forecast: Long?, comparedWith: Long,
    pointName: (Int) -> String, nowLabel: String, beforeLabel: String,
) {
    val size = maxOf(current.size, previous.size)
    if (size == 0) return
    var picked by remember(current, previous) { mutableStateOf<Int?>(null) }
    val spent = current.lastOrNull() ?: 0L
    val diff = spent - comparedWith
    val tone = when {
        comparedWith <= 0 -> MaterialTheme.colorScheme.primary
        diff > 0 -> SemDanger
        else -> SemSuccess
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val card = MaterialTheme.colorScheme.surfaceVariant
    val top = maxOf(current.maxOrNull() ?: 0L, previous.maxOrNull() ?: 0L, forecast ?: 0L, 1L)
    val key = 31 * current.hashCode() + previous.hashCode()
    val progress by entrance(key, 1_100)
    val pulse = remember(key) { Animatable(0f) }
    val done = progress >= 1f
    LaunchedEffect(done) {
        if (done) repeat(3) { pulse.snapTo(0f); pulse.animateTo(1f, tween(900, easing = Motion.EaseOut)) }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card.copy(alpha = 0.45f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // The same two lines whether touched or not, so nothing jumps while dragging.
        val i = picked
        Text(if (i == null) "Spent · $nowLabel" else "Spent by ${pointName(i)}",
            style = MaterialTheme.typography.labelMedium, color = muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (i == null) FormatUtils.formatInr(if (done) spent else spent / 1000 * (progress * 1000).toLong())
                else current.getOrNull(i)?.let { FormatUtils.formatInr(it) } ?: "—",
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold
            )
            val before = if (i == null) comparedWith else previous.getOrNull(i) ?: 0L
            val gap = (if (i == null) spent else current.getOrNull(i))?.minus(before)
            if (before > 0 && gap != null) {
                val pill = if (gap > 0) SemDanger else SemSuccess
                Text(
                    (if (gap > 0) "▲ " else "▼ ") + shortRupees(Math.abs(gap)),
                    Modifier.clip(RoundedCornerShape(50)).background(pill.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge, color = pill
                )
            }
        }

        Canvas(
            Modifier.fillMaxWidth().height(180.dp)
                .semantics { contentDescription = "$nowLabel ${shortRupees(spent)}, $beforeLabel ${shortRupees(previous.lastOrNull() ?: 0)}" }
                .scrub(size, picked) { picked = it }
        ) {
            val inset = 10.dp.toPx()
            val w = this.size.width - inset * 2
            val h = this.size.height - inset * 2
            val floor = this.size.height - inset
            fun point(index: Int, v: Long) = Offset(
                inset + if (size == 1) 0f else w * index / (size - 1),
                floor - h * (v.coerceAtLeast(0).toFloat() / top.toFloat())
            )
            // Level control points keep the curve from dipping below or overshooting the real totals.
            fun curve(values: List<Long>) = Path().apply {
                values.forEachIndexed { index, v ->
                    val to = point(index, v)
                    if (index == 0) moveTo(to.x, to.y) else {
                        val from = point(index - 1, values[index - 1])
                        val mid = (from.x + to.x) / 2
                        cubicTo(mid, from.y, mid, to.y, to.x, to.y)
                    }
                }
            }
            for (step in 0..2) {
                val y = inset + h * step / 2
                drawLine(grid.copy(alpha = 0.35f), Offset(inset, y), Offset(inset + w, y), 1.dp.toPx())
            }
            drawPath(curve(previous), muted.copy(alpha = 0.7f * minOf(1f, progress * 3)),
                style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
            if (current.isEmpty()) return@Canvas

            val line = curve(current)
            val measure = PathMeasure().apply { setPath(line, false) }
            val shown = Path().also { measure.getSegment(0f, measure.length * progress, it, true) }
            val tip = if (measure.length > 0f) measure.getPosition(measure.length * progress) else point(0, current.first())
            val area = curve(current).apply { lineTo(point(current.size - 1, 0).x, floor); lineTo(inset, floor); close() }
            clipRect(right = tip.x) {
                drawPath(area, Brush.verticalGradient(listOf(tone.copy(alpha = 0.40f), tone.copy(alpha = 0f)), endY = floor))
            }
            drawPath(shown, tone.copy(alpha = 0.25f), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            drawPath(shown, tone, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))

            if (done && forecast != null && current.size < size) {
                val target = point(size - 1, forecast)
                drawLine(tone.copy(alpha = 0.8f), tip, target, 2.dp.toPx(), StrokeCap.Round,
                    PathEffect.dashPathEffect(floatArrayOf(2f, 14f)))
                drawCircle(tone, 4.dp.toPx(), target, style = Stroke(2.dp.toPx()))
            }
            // "You are here", pulsing a few times on arrival.
            if (done && pulse.value < 1f) drawCircle(tone.copy(alpha = 0.45f * (1f - pulse.value)), 6.dp.toPx() + 14.dp.toPx() * pulse.value, tip)
            drawCircle(tone.copy(alpha = 0.3f), 9.dp.toPx(), tip)
            drawCircle(Color.White, 5.dp.toPx(), tip)
            drawCircle(tone, 3.dp.toPx(), tip)

            picked?.let { index ->
                val x = point(index, 0).x
                drawLine(muted, Offset(x, inset), Offset(x, floor), 1.dp.toPx())
                previous.getOrNull(index)?.let { drawCircle(muted, 4.dp.toPx(), point(index, it)) }
                current.getOrNull(index)?.let {
                    drawCircle(Color.White, 7.dp.toPx(), point(index, it))
                    drawCircle(tone, 5.dp.toPx(), point(index, it))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, (size - 1) / 2, size - 1).forEach {
                Text(pointName(it), style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("● $nowLabel", style = MaterialTheme.typography.labelSmall, color = tone)
            Text("┄ $beforeLabel", style = MaterialTheme.typography.labelSmall, color = muted)
            if (forecast != null) Text("◌ likely ${shortRupees(forecast)}", style = MaterialTheme.typography.labelSmall, color = muted)
        }
    }
}

/** The alternative on trial: what each day (or month) cost, the biggest one standing out. */
@Composable
fun DailyBarsChart(running: List<Long>, slots: Int, pointName: (Int) -> String, unit: String) {
    if (running.isEmpty()) return
    val amounts = running.mapIndexed { i, v -> v - if (i == 0) 0L else running[i - 1] }
    val size = maxOf(slots, amounts.size)
    var picked by remember(running) { mutableStateOf<Int?>(null) }
    val top = (amounts.maxOrNull() ?: 0L).coerceAtLeast(1)
    val biggest = amounts.indexOf(amounts.maxOrNull())
    val average = running.last() / amounts.size
    val progress by entrance(running.hashCode(), 900)
    val main = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val i = picked ?: biggest

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(if (picked == null) "Biggest $unit · ${pointName(i)}" else pointName(i),
            style = MaterialTheme.typography.labelMedium, color = muted)
        Text(amounts.getOrNull(i)?.let { FormatUtils.formatInr(it) } ?: "—",
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Canvas(
            Modifier.fillMaxWidth().height(140.dp)
                .semantics { contentDescription = "Biggest $unit ${shortRupees(top)}, average ${shortRupees(average)}" }
                .scrub(size, picked) { picked = it }
        ) {
            val slot = this.size.width / size
            val width = slot * 0.65f
            amounts.forEachIndexed { index, v ->
                // Bars rise one after another, left to right.
                val rise = ((progress * 2f) - index.toFloat() / size).coerceIn(0f, 1f)
                val height = this.size.height * (v.coerceAtLeast(0).toFloat() / top.toFloat()) * rise
                val color = when {
                    picked == index -> Color.White
                    index == biggest -> SemDanger
                    v > average -> main
                    else -> main.copy(alpha = 0.45f)
                }
                drawRoundRect(color, Offset(slot * index + (slot - width) / 2, this.size.height - height),
                    Size(width, height), CornerRadius(width / 2))
            }
            val y = this.size.height - this.size.height * (average.coerceAtLeast(0).toFloat() / top.toFloat())
            drawLine(muted, Offset(0f, y), Offset(this.size.width, y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, (size - 1) / 2, size - 1).forEach {
                Text(pointName(it), style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
        Text("┄ average $unit ${shortRupees(average)}", style = MaterialTheme.typography.labelSmall, color = muted)
    }
}
