package com.expensetracker.ui.transactions

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Swipe left = delete (the screen shows Undo), swipe right = exclude/include
 * in stats. The row springs back; the data change removes or restyles it.
 * A haptic tick fires when the swipe passes the point where it will act.
 * TalkBack gets the same two actions as custom actions.
 */
@Composable
fun SwipeRow(
    excluded: Boolean,
    enabled: Boolean,
    onDelete: () -> Unit,
    onToggleExclude: () -> Unit,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    // The swipe state is created once per row and keeps its first callback, so read
    // the actions through updated state. Otherwise a second swipe repeats the first
    // ("exclude" again) instead of toggling back.
    val delete by rememberUpdatedState(onDelete)
    val toggleExclude by rememberUpdatedState(onToggleExclude)
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.EndToStart -> delete()
            SwipeToDismissBoxValue.StartToEnd -> toggleExclude()
            SwipeToDismissBoxValue.Settled -> Unit
        }
        false   // always spring back
    })
    LaunchedEffect(state.targetValue) {
        if (state.targetValue != SwipeToDismissBoxValue.Settled)
            view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                                       else HapticFeedbackConstants.CLOCK_TICK)
    }
    val excludeLabel = if (excluded) "Include in stats" else "Exclude from stats"
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = enabled,
        enableDismissFromEndToStart = enabled,
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction("Delete") { onDelete(); true },
                CustomAccessibilityAction(excludeLabel) { onToggleExclude(); true },
            )
        },
        backgroundContent = {
            val dir = state.dismissDirection
            // Muted until releasing would act; then the action's colour, on the same frame as the haptic.
            val armed = state.targetValue != SwipeToDismissBoxValue.Settled
            val (bg, fg) = when {
                !armed -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                dir == SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
            }
            Row(Modifier.fillMaxSize().background(bg).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (dir == SwipeToDismissBoxValue.EndToStart) Arrangement.End else Arrangement.Start) {
                if (dir == SwipeToDismissBoxValue.EndToStart) {
                    Text("Delete", color = fg, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.Delete, null, tint = fg)
                } else if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    Icon(if (excluded) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, null, tint = fg)
                    Spacer(Modifier.width(8.dp)); Text(excludeLabel, color = fg, style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) { Box(Modifier.background(MaterialTheme.colorScheme.background)) { content() } }
}
