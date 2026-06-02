package com.expensetracker.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Rounded corner system — RupeeRadar uses generous radii for a friendly,
 * premium feel. NO sharp corners anywhere. NO 4-dp Material defaults.
 *
 *   xs (8)    chips, badges, small pills
 *   sm (12)   icon containers, small buttons
 *   md (16)   stat cards, list rows
 *   lg (20)   large cards, sheets
 *   xl (24)   hero card
 *   2xl(28)   bottom sheet top
 *   pill      fully rounded
 */
val RupeeRadarShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small      = RoundedCornerShape(12.dp),
    medium     = RoundedCornerShape(16.dp),
    large      = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

object RupeeShape {
    val xs       = RoundedCornerShape(8.dp)
    val sm       = RoundedCornerShape(12.dp)
    val md       = RoundedCornerShape(16.dp)
    val lg       = RoundedCornerShape(20.dp)
    val xl       = RoundedCornerShape(24.dp)
    val xxl      = RoundedCornerShape(28.dp)
    val pill     = RoundedCornerShape(percent = 50)
    val sheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}
