package com.expensetracker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * RupeeRadar uses a custom palette — we deliberately do NOT use Material You
 * dynamic color, because the brand identity (violet/coral/amber) is core to
 * the product feel.
 */
private val DarkColors = darkColorScheme(
    primary             = BrandViolet,
    onPrimary           = DarkOnSurface,
    primaryContainer    = BrandIndigo,
    onPrimaryContainer  = DarkOnSurface,

    secondary           = BrandCoral,
    onSecondary         = DarkOnSurface,
    secondaryContainer  = SemDangerSoft,
    onSecondaryContainer= BrandCoral,

    tertiary            = BrandAmber,
    onTertiary          = DarkBg,
    tertiaryContainer   = SemWarningSoft,
    onTertiaryContainer = BrandAmber,

    background          = DarkBg,
    onBackground        = DarkOnSurface,

    surface             = DarkBg,
    onSurface           = DarkOnSurface,
    surfaceVariant      = DarkSurfaceVariant,
    onSurfaceVariant    = DarkOnSurfaceMuted,

    surfaceContainerLowest  = DarkBg,
    surfaceContainerLow     = DarkSurfaceVariant,
    surfaceContainer        = DarkSurface,
    surfaceContainerHigh    = DarkSurfaceVariantHi,
    surfaceContainerHighest = DarkSurfaceVariantHi,

    outline             = DarkOutline,
    outlineVariant      = DarkOutlineStrong,

    error               = SemDanger,
    onError             = DarkOnSurface,
    errorContainer      = SemDangerSoft,
    onErrorContainer    = SemDanger,
)

private val LightColors = lightColorScheme(
    primary             = BrandViolet,
    onPrimary           = LightSurface,
    primaryContainer    = Color(0xFFEFE8FE),
    onPrimaryContainer  = BrandViolet,

    secondary           = BrandCoral,
    onSecondary         = LightSurface,
    secondaryContainer  = Color(0xFFFFE2E2),
    onSecondaryContainer= BrandCoral,

    tertiary            = BrandAmber,
    onTertiary          = LightOnSurface,
    tertiaryContainer   = Color(0xFFFFEBC9),
    onTertiaryContainer = Color(0xFF8A4A00),

    background          = LightBg,
    onBackground        = LightOnSurface,

    surface             = LightSurface,
    onSurface           = LightOnSurface,
    surfaceVariant      = LightSurfaceVariant,
    onSurfaceVariant    = LightOnSurfaceMuted,

    surfaceContainerLowest  = LightSurface,
    surfaceContainerLow     = LightSurfaceVariant,
    surfaceContainer        = LightSurfaceVariant,
    surfaceContainerHigh    = LightSurfaceVariantHi,
    surfaceContainerHighest = LightSurfaceVariantHi,

    outline             = LightOutline,
    outlineVariant      = LightOutlineStrong,

    error               = SemDanger,
    onError             = LightSurface,
    errorContainer      = Color(0xFFFFE2E2),
    onErrorContainer    = SemDanger,
)

@Composable
fun RupeeRadarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    /** OLED option: true-black backgrounds in dark mode (Phase 7). */
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = when {
        !darkTheme -> LightColors
        pureBlack  -> DarkColors.copy(
            background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0B0B0F), surfaceContainer = Color(0xFF111116),
            surfaceVariant = Color(0xFF15151B),
        )
        else       -> DarkColors
    }
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography  = RupeeRadarTypography,
        shapes      = RupeeRadarShapes,
        content     = content,
    )
}
