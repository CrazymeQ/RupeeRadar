package com.expensetracker.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/** Shared motion values. UI motion stays under 300 ms and starts fast. */
object Motion {
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    const val SCREEN_IN_MS = 200
    const val SCREEN_OUT_MS = 120
    const val VALUE_MS = 250
    const val PRESS_MS = 120
}
