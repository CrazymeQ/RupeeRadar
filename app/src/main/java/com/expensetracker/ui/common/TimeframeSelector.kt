package com.expensetracker.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.expensetracker.ui.util.Timeframe

/**
 * Horizontally-scrollable row of timeframe chips.
 * Tapping "Custom" opens a Material3 DateRangePicker dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeframeSelector(
    /** Null = no period, i.e. "All dates" (only offered with [onAllDates]). */
    selected: Timeframe?,
    onSelect: (Timeframe) -> Unit,
    modifier: Modifier = Modifier,
    onAllDates: (() -> Unit)? = null
) {
    var showPicker by remember { mutableStateOf(false) }

    Row(
        modifier              = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (onAllDates != null) FilterChip(selected = selected == null, onClick = onAllDates, label = { Text("All dates") })
        Timeframe.presets.forEach { tf ->
            FilterChip(
                selected = selected == tf,
                onClick  = { onSelect(tf) },
                label    = { Text(tf.label) }
            )
        }
        FilterChip(
            selected = selected is Timeframe.Custom,
            onClick  = { showPicker = true },
            label    = {
                Text(
                    if (selected is Timeframe.Custom) selected.label else "Custom"
                )
            }
        )
    }

    if (showPicker) {
        val pickerState = rememberDateRangePickerState()
        Dialog(
            onDismissRequest = { showPicker = false },
            properties       = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier      = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                shape         = MaterialTheme.shapes.extraLarge,
                tonalElevation = 6.dp
            ) {
                Column {
                    DateRangePicker(
                        state    = pickerState,
                        modifier = Modifier.height(500.dp)
                    )
                    Row(
                        modifier              = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showPicker = false }) { Text("Cancel") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            val start = pickerState.selectedStartDateMillis
                            val end   = pickerState.selectedEndDateMillis
                                ?: pickerState.selectedStartDateMillis
                            if (start != null) {
                                onSelect(Timeframe.Custom(start, (end ?: start) + 86_399_999L))
                            }
                            showPicker = false
                        }) { Text("OK") }
                    }
                }
            }
        }
    }
}
