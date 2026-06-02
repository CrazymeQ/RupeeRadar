package com.expensetracker.ui.theme

import androidx.compose.ui.unit.dp

/**
 * Spacing scale — 4dp baseline grid. Use these constants instead of
 * arbitrary `.dp` values to keep rhythm consistent across screens.
 */
object Space {
    val xxs = 2.dp
    val xs  = 4.dp
    val sm  = 8.dp
    val md  = 12.dp
    val lg  = 16.dp
    val xl  = 20.dp
    val xxl = 24.dp
    val xxxl= 32.dp
    val huge= 48.dp
}

/**
 * Sizes — common width/height constants.
 */
object Size {
    // Icon containers (the colored squircle behind a category icon)
    val iconBoxSm   = 32.dp     // dense lists
    val iconBoxMd   = 40.dp     // transaction rows
    val iconBoxLg   = 56.dp     // detail header

    // FAB
    val fabSize     = 56.dp
    val fabIcon     = 24.dp

    // Bottom nav
    val bottomNavHeight = 80.dp

    // Hero card
    val heroMinHeight = 160.dp

    // Stat card height
    val statCardHeight = 76.dp
}

/**
 * Elevations — RupeeRadar prefers SOFT colored glow over hard shadow.
 * On dark surfaces, shadows are barely visible — use these for emphasis.
 */
object Elevation {
    val none = 0.dp
    val card = 1.dp     // subtle lift
    val sheet = 8.dp    // bottom sheets
    val fab = 12.dp     // FAB has a colored glow effect; see FabGlow modifier
}
