package com.expensetracker.ui.dashboard

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.common.FitText
import com.expensetracker.ui.common.capFontScale
import com.expensetracker.ui.theme.*
import com.expensetracker.ui.util.PeriodUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One category on the ring. */
data class RingSlice(val key: Long, val name: String, val color: Color, val paise: Long)

private val RingSize = 300.dp
private val RingStroke = 30.dp

/**
 * Home's spend graph (docs/UI_REQUIREMENTS.md): Day / Week / Month switch, a 270° ring of
 * colour-coded categories with the total in the middle. Touch a category for its spend,
 * double tap it for its transactions.
 * Swipe anywhere on it right for the previous period (like ‹), left for the next (like ›).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PeriodRing(
    unit: PeriodUnit,
    dateLabel: String,
    totalPaise: Long,
    caption: String,
    footnote: String?,
    slices: List<RingSlice>,
    /** Key of the picked category; the owner keeps it, and clears it when the period changes. */
    picked: Long?,
    onPick: (Long?) -> Unit,
    money: (Long) -> String,
    canGoNext: Boolean,
    onUnit: (PeriodUnit) -> Unit,
    onShift: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Double tap: show the transactions behind a category ([null] = the whole period). */
    onOpen: (Long?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val x = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    var dragged by remember { mutableFloatStateOf(0f) }
    var motion by remember { mutableStateOf<Job?>(null) }
    val nextAllowed by rememberUpdatedState(canGoNext)
    val shift by rememberUpdatedState(onShift)

    val current by rememberUpdatedState(picked) // read inside the long-lived tap detector
    val choose by rememberUpdatedState(onPick)
    val selected = slices.firstOrNull { it.key == picked }
    val open by rememberUpdatedState(onOpen)
    val doubleTapMillis = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTap by remember(unit, dateLabel) { mutableStateOf<Pair<Long?, Long>?>(null) }
    /**
     * A tap on a category, or on the middle ([key] null). The first tap acts at once;
     * a second on the same spot within the double-tap time opens its transactions.
     */
    fun tapped(key: Long?) {
        val now = SystemClock.uptimeMillis()
        val last = lastTap
        if (last != null && last.first == key && now - last.second <= doubleTapMillis) {
            lastTap = null
            choose(key)
            open(key)
        } else {
            lastTap = key to now
            choose(if (key == current) null else key)
        }
    }

    /** The one way to change period, shared by swipes, arrows and accessibility actions. */
    fun go(delta: Int) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        shift(delta) // at once, so quick repeats are never lost
        motion?.cancel()
        motion = scope.launch {
            x.snapTo(delta * width * 0.35f) // previous arrives from the left, next from the right
            x.animateTo(0f, tween(Motion.VALUE_MS, easing = Motion.EaseOut))
        }
    }
    val drag = rememberDraggableState { d ->
        dragged += d
        // Resist when pulling towards a period that doesn't exist yet.
        val shown = if (!nextAllowed && dragged < 0) dragged * 0.25f else dragged
        motion?.cancel()
        motion = scope.launch { x.snapTo(shown) }
    }
    val unitName = unit.label.lowercase()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface

    Column(
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .onSizeChanged { width = it.width }
            .draggable(drag, Orientation.Horizontal, onDragStarted = { dragged = 0f }, onDragStopped = { velocity ->
                val step = RingMath.swipeStep(
                    dragged, velocity,
                    far = with(density) { 48.dp.toPx() }, fast = with(density) { 300.dp.toPx() },
                    canGoNext = nextAllowed,
                )
                if (step != 0) go(step) else {
                    motion?.cancel()
                    motion = scope.launch { x.animateTo(0f, tween(Motion.SCREEN_IN_MS, easing = Motion.EaseOut)) }
                }
            })
            .semantics {
                customActions = buildList {
                    add(CustomAccessibilityAction("Show transactions") { open(selected?.key); true })
                    add(CustomAccessibilityAction("Previous $unitName") { go(-1); true })
                    if (canGoNext) add(CustomAccessibilityAction("Next $unitName") { go(+1); true })
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg).clip(RupeeShape.pill).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
            PeriodUnit.entries.forEach { u ->
                val on = u == unit
                Box(
                    Modifier.weight(1f).clip(RupeeShape.pill)
                        .background(if (on) BrandViolet else Color.Transparent)
                        .selectable(on, role = Role.Tab) { onUnit(u) }
                        .heightIn(min = 40.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(u.label, style = RupeeText.amountMedium.capFontScale(), color = if (on) Color.White else muted, maxLines = 1) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ go(-1) }) { Icon(Icons.Filled.ChevronLeft, "Previous $unitName", tint = ink) }
            Text(dateLabel.uppercase(), Modifier.weight(1f), textAlign = TextAlign.Center, style = RupeeText.eyebrow, color = muted)
            IconButton({ go(+1) }, enabled = canGoNext) {
                Icon(Icons.Filled.ChevronRight, "Next $unitName", tint = ink.copy(alpha = if (canGoNext) 1f else 0.3f))
            }
        }

        Column(
            Modifier.fillMaxWidth().graphicsLayer {
                translationX = x.value
                alpha = 1f - (abs(x.value) / width).coerceAtMost(0.7f)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val arcs = remember(slices) { RingMath.arcs(slices.map { it.paise }) }
            val track = MaterialTheme.colorScheme.surfaceVariant
            val dim = slices.map { s ->
                key(s.key) { animateFloatAsState(if (selected == null || selected.key == s.key) 1f else 0.25f, tween(Motion.PRESS_MS, easing = Motion.EaseOut), label = "slice") }
            }
            Box(Modifier.size(RingSize), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.fillMaxSize()
                        .semantics { contentDescription = "Spending by category ring" }
                        .pointerInput(arcs, slices, unit, dateLabel) {
                            detectTapGestures { tap ->
                                val stroke = RingStroke.toPx()
                                when (val hit = RingMath.hit(
                                    tap.x - size.width / 2f, tap.y - size.height / 2f,
                                    radius = size.width / 2f - stroke * 0.7f, stroke = stroke, slack = 12.dp.toPx(), arcs = arcs,
                                )) {
                                    is RingMath.Hit.Segment -> tapped(slices[hit.index].key)
                                    RingMath.Hit.Centre -> tapped(null)
                                    RingMath.Hit.Nothing -> Unit
                                }
                            }
                        }
                ) {
                    val stroke = RingStroke.toPx()
                    val radius = size.width / 2f - stroke * 0.7f
                    val topLeft = Offset(center.x - radius, center.y - radius)
                    val box = Size(radius * 2, radius * 2)
                    if (arcs.isEmpty()) drawArc(track, RingMath.START, RingMath.SWEEP, false, topLeft, box, style = Stroke(stroke))
                    arcs.forEachIndexed { i, arc ->
                        val on = slices[i].key == selected?.key
                        drawArc(slices[i].color.copy(alpha = dim[i].value), arc.start, arc.sweep, false, topLeft, box,
                            style = Stroke(if (on) stroke * 1.35f else stroke))
                    }
                }
                Column(Modifier.width(RingSize - RingStroke * 3.4f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text((selected?.name ?: "Spent").uppercase(), style = RupeeText.eyebrow.capFontScale(), color = muted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FitText(money(selected?.paise ?: totalPaise), RupeeText.displayHero.capFontScale().copy(textAlign = TextAlign.Center), ink, Modifier.fillMaxWidth())
                    val share = selected?.let { s -> s.paise * 100 / slices.sumOf { it.paise } }
                    Text(share?.let { if (it < 1) "under 1% of spend" else "$it% of spend" } ?: caption,
                        style = RupeeText.amountMedium.capFontScale(), color = muted, textAlign = TextAlign.Center, maxLines = 2)
                }
                footnote?.let {
                    Text(it, Modifier.align(Alignment.BottomCenter).padding(bottom = Space.sm),
                        style = RupeeText.amountMedium.capFontScale(), color = SemSuccess, maxLines = 1)
                }
            }
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = Space.md), horizontalArrangement = Arrangement.Center) {
                slices.forEach { s ->
                    val on = s.key == selected?.key
                    Row(
                        Modifier.clip(RupeeShape.pill)
                            .background(if (on) s.color.copy(alpha = 0.18f) else Color.Transparent)
                            .selectable(on) { tapped(s.key) }
                            .semantics {
                                contentDescription = "${s.name}, ${money(s.paise)}"
                                customActions = listOf(CustomAccessibilityAction("Show transactions") { open(s.key); true })
                            }
                            .heightIn(min = 40.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(s.color))
                        Text(s.name, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = ink,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
