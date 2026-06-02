package com.expensetracker.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Gradients — the visual signature of RupeeRadar.
 *
 * IMPORTANT: All gradients defined here use linear/radial Brushes that
 * Compose can animate cheaply. Do not bake gradients into PNGs — it kills
 * dark mode and theming.
 *
 * The hero gradient is THE design element. It appears on:
 *   • Dashboard hero card
 *   • Add Transaction screen header
 *   • Onboarding splash
 *   • FAB (compressed version)
 */

// ── HERO BRUSHES ──────────────────────────────────────────────────────
/** The signature 4-stop diagonal gradient. Use on the hero card. */
val HeroBrush: Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.00f to BrandViolet,
        0.35f to BrandMagenta,
        0.75f to BrandCoral,
        1.00f to BrandAmber,
    ),
    start = Offset(0f, 0f),
    end   = Offset.Infinite,
)

/** Compact 2-stop version — for FAB, primary buttons, save bars. */
val PrimaryActionBrush: Brush = Brush.linearGradient(
    colors = listOf(BrandViolet, BrandCoral)
)

/** Indigo→Violet — quieter, used on segmented active states & toggles. */
val SubtleBrandBrush: Brush = Brush.linearGradient(
    colors = listOf(BrandViolet, BrandIndigo)
)

/** Coral→Amber — used on "Needs Review" banner & over-budget bars. */
val UrgentBrush: Brush = Brush.linearGradient(
    colors = listOf(BrandCoral, BrandAmber)
)

/** Bar-chart fill — vertical (top-bright, bottom-fade). */
val BarChartBrush: Brush = Brush.verticalGradient(
    colors = listOf(BrandViolet, BrandIndigo)
)

/** Bar-chart fill for "today" — replaces the violet for emphasis. */
val BarChartTodayBrush: Brush = Brush.verticalGradient(
    colors = listOf(BrandCoral, BrandAmber)
)

// ── CATEGORY BRUSHES ──────────────────────────────────────────────────
/**
 * Build a soft 2-stop gradient for a category. Used as the strip
 * background in the Transaction Detail sheet header, and on the
 * highlighted cell in the category picker grid.
 *
 * Result: `categoryColor @ 20%` → `categoryColor @ 6%`
 */
fun categoryGradient(color: Color): Brush = Brush.linearGradient(
    colors = listOf(
        color.copy(alpha = 0.20f),
        color.copy(alpha = 0.06f),
    )
)

// ── BACKGROUND BRUSHES (subtle ambient color) ─────────────────────────
/**
 * Optional ambient background for screens that should feel atmospheric
 * (Onboarding, Add Transaction). Very subtle in dark mode.
 */
@Composable
fun ambientBackgroundBrush(): Brush {
    return remember {
        Brush.radialGradient(
            colors = listOf(
                Color(0x267C3AED),   // violet @ ~15%
                Color(0x00000000),
            ),
            center = Offset(200f, 100f),
            radius = 800f,
        )
    }
}

// ── HELPER: applies gradient as a Modifier in one line ────────────────
fun Modifier.heroBackground(): Modifier = background(HeroBrush)
fun Modifier.primaryActionBackground(): Modifier = background(PrimaryActionBrush)
fun Modifier.urgentBackground(): Modifier = background(UrgentBrush)
