package com.expensetracker.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/** True when system text is so large that a name and an amount no longer fit side by side. */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale >= 1.5f
