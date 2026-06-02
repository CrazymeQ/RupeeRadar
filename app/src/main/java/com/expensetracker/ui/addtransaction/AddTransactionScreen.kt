package com.expensetracker.ui.addtransaction

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.ui.util.FormatUtils
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionScreen(
    onBack: () -> Unit,
    vm: AddTransactionViewModel = viewModel()
) {
    val context      = LocalContext.current
    val categories   by vm.categories.collectAsState()

    // ── Date / time display ───────────────────────────────────────────────────
    val dateFmt = remember { SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()) }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val cal     = remember { Calendar.getInstance() }

    fun syncCalFromVm() { cal.timeInMillis = vm.occurredAt }

    fun openDatePicker() {
        syncCalFromVm()
        DatePickerDialog(
            context,
            { _, y, m, d ->
                cal.set(Calendar.YEAR, y)
                cal.set(Calendar.MONTH, m)
                cal.set(Calendar.DAY_OF_MONTH, d)
                vm.occurredAt = cal.timeInMillis
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fun openTimePicker() {
        syncCalFromVm()
        TimePickerDialog(
            context,
            { _, h, min ->
                cal.set(Calendar.HOUR_OF_DAY, h)
                cal.set(Calendar.MINUTE, min)
                vm.occurredAt = cal.timeInMillis
            },
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            false
        ).show()
    }

    // ── Category dropdown state ───────────────────────────────────────────────
    var catExpanded by remember { mutableStateOf(false) }
    val selectedCat = categories.firstOrNull { it.id == vm.categoryId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add Transaction") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            // ── Expense / Income toggle ───────────────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(
                        selected = vm.isExpense,
                        onClick  = { vm.isExpense = true },
                        shape    = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        colors   = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.errorContainer,
                            activeContentColor   = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) { Text("Expense") }
                    SegmentedButton(
                        selected = !vm.isExpense,
                        onClick  = { vm.isExpense = false },
                        shape    = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        colors   = SegmentedButtonDefaults.colors(
                            activeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            activeContentColor   = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    ) { Text("Income") }
                }
            }

            // ── Amount ────────────────────────────────────────────────────────
            OutlinedTextField(
                value         = vm.amountText,
                onValueChange = { vm.amountText = it.filter { c -> c.isDigit() || c == '.' } },
                label         = { Text("Amount (₹) *") },
                isError       = vm.amountError,
                supportingText = if (vm.amountError) ({ Text("Enter a valid amount") }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth(),
                leadingIcon   = {
                    Text(
                        "₹",
                        style    = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            )

            // ── Merchant / Description ────────────────────────────────────────
            OutlinedTextField(
                value         = vm.merchant,
                onValueChange = { vm.merchant = it },
                label         = { Text("Merchant / Description *") },
                singleLine    = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier      = Modifier.fillMaxWidth()
            )

            // ── Category ──────────────────────────────────────────────────────
            ExposedDropdownMenuBox(
                expanded        = catExpanded,
                onExpandedChange = { catExpanded = it },
                modifier        = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value         = selectedCat?.name ?: "None (needs review)",
                    onValueChange = {},
                    readOnly      = true,
                    label         = { Text("Category") },
                    trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catExpanded) },
                    modifier      = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded        = catExpanded,
                    onDismissRequest = { catExpanded = false }
                ) {
                    DropdownMenuItem(
                        text    = { Text("None (needs review)") },
                        onClick = { vm.categoryId = null; catExpanded = false }
                    )
                    categories.forEach { cat ->
                        DropdownMenuItem(
                            text    = { Text(cat.name) },
                            onClick = { vm.categoryId = cat.id; catExpanded = false }
                        )
                    }
                }
            }

            // ── Date & Time ───────────────────────────────────────────────────
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick   = { openDatePicker() },
                    modifier  = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.CalendarMonth, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(dateFmt.format(Date(vm.occurredAt)), maxLines = 1)
                }
                OutlinedButton(
                    onClick  = { openTimePicker() },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Schedule, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(timeFmt.format(Date(vm.occurredAt)), maxLines = 1)
                }
            }

            // ── Account (optional) ────────────────────────────────────────────
            OutlinedTextField(
                value         = vm.accountTail,
                onValueChange = { if (it.length <= 4) vm.accountTail = it.filter { c -> c.isDigit() } },
                label         = { Text("Last 4 digits of account (optional)") },
                placeholder   = { Text("e.g. 4321") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine    = true,
                modifier      = Modifier.fillMaxWidth()
            )

            // ── Notes (optional) ──────────────────────────────────────────────
            OutlinedTextField(
                value         = vm.notes,
                onValueChange = { vm.notes = it },
                label         = { Text("Notes (optional)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                maxLines      = 3,
                modifier      = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(4.dp))

            // ── Save button ───────────────────────────────────────────────────
            Button(
                onClick  = { vm.save(onBack) },
                enabled  = vm.isValid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("Save Transaction", style = MaterialTheme.typography.titleSmall)
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
