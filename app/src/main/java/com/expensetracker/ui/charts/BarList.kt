package com.expensetracker.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.util.FormatUtils

data class Bar(val label: String, val paise: Long, val color: Color)

/** Horizontal bars, one row per item: label, bar scaled to the largest, amount. Rows read as one sentence. */
@Composable
fun SpendBars(bars: List<Bar>, modifier: Modifier = Modifier, onClick: ((Int) -> Unit)? = null) {
    if (bars.isEmpty()) return
    val top = bars.maxOf { it.paise }
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        bars.forEachIndexed { i, b ->
            Column(Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable { onClick(i) } else Modifier)
                .semantics(mergeDescendants = true) { contentDescription = "${b.label}, ${FormatUtils.formatInr(b.paise)}" }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(b.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    Text(FormatUtils.formatInr(b.paise), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                }
                Canvas(Modifier.fillMaxWidth().height(8.dp).padding(top = 2.dp)) {
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(track, cornerRadius = r)
                    val w = size.width * ChartMath.fraction(b.paise, top)
                    if (w > 0f) drawRoundRect(b.color, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = r)
                }
            }
        }
    }
}
