package com.expensetracker.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

/** Read-only exposed dropdown: [options] shown with [label]; [selected] may be null ("None"). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> PickerField(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
    noneLabel: String? = null,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded && enabled, onExpandedChange = { if (enabled) expanded = !expanded }, modifier = modifier) {
        OutlinedTextField(
            value         = selected?.let(label) ?: noneLabel ?: "Select",
            onValueChange = {},
            readOnly      = true,
            enabled       = enabled,
            singleLine    = true,
            label         = { Text(title) },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier      = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (noneLabel != null) {
                DropdownMenuItem(text = { Text(noneLabel) }, onClick = { onSelect(null); expanded = false })
            }
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(label(opt)) }, onClick = { onSelect(opt); expanded = false })
            }
        }
    }
}
