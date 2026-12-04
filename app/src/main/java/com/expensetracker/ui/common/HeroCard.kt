package com.expensetracker.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.expensetracker.ui.theme.HeroBrush
import com.expensetracker.ui.theme.RupeeShape
import com.expensetracker.ui.theme.RupeeText
import com.expensetracker.ui.theme.Size
import com.expensetracker.ui.theme.Space

/**
 * The hero card. THE most important visual element on the Dashboard.
 *
 *   - Always uses the signature 4-stop HeroBrush gradient.
 *   - Two decorative blob circles in the corners give it depth.
 *   - The amount uses RupeeText.displayHero (44sp, tight tracking).
 *   - A small "↑12%" pill in the top-right shows trend vs prev period.
 *   - 4-segment progress bar at the bottom hints at month progress.
 *
 * Usage:
 *   HeroCard(
 *       eyebrow   = "THIS MONTH · TOTAL SPENT",
 *       amountInr = "₹ 18,420",
 *       subtitle  = "across 47 transactions",
 *       trendPct  = +12,
 *       monthProgress = 0.27f,
 *   )
 */
@Composable
fun HeroCard(
    eyebrow: String,
    amountInr: String,
    subtitle: String,
    trendPct: Int? = null,
    monthProgress: Float? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Size.heroMinHeight)
            .clip(RupeeShape.xl)
            .background(HeroBrush)
            .padding(Space.xl),
    ) {
        // Decorative blobs (purely visual depth - no semantic meaning)
        Box(
            Modifier
                .size(140.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .align(Alignment.TopEnd)
        )

        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text  = eyebrow,
                    color = Color.White.copy(alpha = 0.85f),
                    style = RupeeText.eyebrow,
                    modifier = Modifier.weight(1f).padding(end = Space.sm),
                )
                trendPct?.let {
                    TrendPill(it)
                }
            }

            Spacer(Modifier.height(Space.lg))

            FitText(
                text  = amountInr,
                color = Color.White,
                style = RupeeText.displayHero.capFontScale(),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(Space.xs))

            Text(
                text  = subtitle,
                color = Color.White.copy(alpha = 0.85f),
                style = RupeeText.amountMedium,
            )

            monthProgress?.let { progress ->
                Spacer(Modifier.height(Space.lg))
                MonthProgressBar(progress)
            }
        }
    }
}

@Composable
private fun TrendPill(pct: Int) {
    val sign = if (pct >= 0) "+" else ""
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .clip(RupeeShape.pill)
            .background(Color.White.copy(alpha = 0.22f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Icon(
            Icons.AutoMirrored.Filled.TrendingUp,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(11.dp),
        )
        Text(
            "$sign$pct%",
            color = Color.White,
            softWrap = false,
            style = RupeeText.eyebrow.copy(letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
        )
    }
}

@Composable
private fun MonthProgressBar(progress: Float) {
    val segments = 4
    val filled = (progress * segments).toInt().coerceAtMost(segments)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(segments) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RupeeShape.pill)
                    .background(
                        if (index < filled) Color.White
                        else Color.White.copy(alpha = 0.30f)
                    )
            )
        }
    }
}
