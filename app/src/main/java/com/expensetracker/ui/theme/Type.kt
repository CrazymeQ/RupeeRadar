package com.expensetracker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Typography
 *
 *  - Plus Jakarta Sans for everything (modern, premium, slightly more
 *    geometric than Inter — feels right next to ₹ amounts).
 *  - If you don't want to ship the font assets, drop the `fontFamily =` lines
 *    and Compose will fall back to the system default (Roboto), which still
 *    looks fine.
 *
 *  Usage of the custom `Display` styles:
 *    - `displayHero`     → the giant ₹ on the dashboard hero card
 *    - `displayAmount`   → big amounts in transaction detail header
 *    - `amountLarge`     → row amounts (red/green) in transaction list
 *
 *  Place font files at:  app/src/main/res/font/plus_jakarta_sans_*.ttf
 *  (Or fetch from Google Fonts via the downloadable-fonts API; up to you.)
 */

private val Jakarta = FontFamily(
    Font(resId = com.expensetracker.R.font.plus_jakarta_sans_regular,  weight = FontWeight.Normal),
    Font(resId = com.expensetracker.R.font.plus_jakarta_sans_medium,   weight = FontWeight.Medium),
    Font(resId = com.expensetracker.R.font.plus_jakarta_sans_semibold, weight = FontWeight.SemiBold),
    Font(resId = com.expensetracker.R.font.plus_jakarta_sans_bold,     weight = FontWeight.Bold),
)

val RupeeRadarTypography = Typography(
    // ── HERO / DISPLAY ────────────────────────────────────────────────
    displayLarge = TextStyle(
        fontFamily = Jakarta,
        fontWeight = FontWeight.Bold,
        fontSize   = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.5).sp,        // tight tracking for premium feel
    ),
    displayMedium = TextStyle(
        fontFamily = Jakarta,
        fontWeight = FontWeight.Bold,
        fontSize   = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = Jakarta,
        fontWeight = FontWeight.SemiBold,
        fontSize   = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp,
    ),

    // ── HEADLINE (screen titles) ──────────────────────────────────────
    headlineLarge = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp, lineHeight = 28.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp, lineHeight = 26.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Medium,
        fontSize = 18.sp, lineHeight = 24.sp,
    ),

    // ── TITLE (cards, sections) ───────────────────────────────────────
    titleLarge = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp, lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Medium,
        fontSize = 15.sp, lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    ),

    // ── BODY ──────────────────────────────────────────────────────────
    bodyLarge = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Normal,
        fontSize = 11.sp, lineHeight = 16.sp,
    ),

    // ── LABEL (chips, captions, eyebrows) ─────────────────────────────
    labelLarge = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 18.sp,
        letterSpacing = 0.3.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Jakarta, fontWeight = FontWeight.Medium,
        fontSize = 11.sp, lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        // EYEBROW style — uppercase, spaced. Use e.g. "THIS MONTH · TOTAL SPENT"
        fontFamily = Jakarta, fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp, lineHeight = 14.sp,
        letterSpacing = 1.2.sp,
    ),
)

/**
 * Custom amount styles — pulled into your composables explicitly,
 * not via `MaterialTheme.typography` (Material 3 doesn't expose extras).
 */
object RupeeText {
    /** Equal-width digits, so amounts line up in columns. */
    private const val TABULAR = "tnum"

    val displayHero = TextStyle(
        fontFeatureSettings = TABULAR,
        fontFamily = Jakarta,
        fontWeight = FontWeight.Bold,
        fontSize   = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.5).sp,
    )

    val displayAmount = TextStyle(
        fontFeatureSettings = TABULAR,
        fontFamily = Jakarta,
        fontWeight = FontWeight.SemiBold,
        fontSize   = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.5).sp,
    )

    val amountLarge = TextStyle(
        fontFeatureSettings = TABULAR,
        fontFamily = Jakarta,
        fontWeight = FontWeight.SemiBold,
        fontSize   = 16.sp,
        lineHeight = 20.sp,
    )

    val amountMedium = TextStyle(
        fontFeatureSettings = TABULAR,
        fontFamily = Jakarta,
        fontWeight = FontWeight.Medium,
        fontSize   = 14.sp,
        lineHeight = 18.sp,
    )

    val eyebrow = TextStyle(
        fontFamily = Jakarta,
        fontWeight = FontWeight.SemiBold,
        fontSize   = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.2.sp,
    )
}
