package com.expensetracker.ui.addtransaction

import com.expensetracker.ui.common.FitText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalView
import android.view.HapticFeedbackConstants
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.ui.common.PickerField
import com.expensetracker.ui.transactions.DateDialog
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels

/** Cash entry (spec Phase 5): calculator keypad, recent-category chips, "same as last time". */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTransactionScreen(onBack: () -> Unit, vm: AddTransactionViewModel = viewModel()) {
    val categories by vm.categories.collectAsState()
    var dateOpen by remember { mutableStateOf(false) }
    val catById = categories.associateBy { it.id }
    val view = LocalView.current

    Scaffold(topBar = {
        TopAppBar(title = { Text(if (vm.isExpense) "Add expense" else "Add income") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Amount + expression
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                    FitText(vm.amountPaise?.let { FormatUtils.formatInr(it) } ?: "₹0",
                        style = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface)
                    if (vm.expr.any { it in "+−×÷" }) Text(vm.expr, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(vm.isExpense, { vm.isExpense = true }, { Text("Expense") })
                    FilterChip(!vm.isExpense, { vm.isExpense = false }, { Text("Income") })
                    Spacer(Modifier.weight(1f))
                    AssistChip(onClick = { dateOpen = true }, label = { Text(FormatUtils.formatFullDate(vm.occurredAt)) })
                }
                OutlinedTextField(vm.merchant, vm::onMerchant, label = { Text(if (vm.isExpense) "Paid to" else "Received from") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (vm.merchantSuggestions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.merchantSuggestions.forEach { m -> SuggestionChip(onClick = { vm.onMerchant(m) }, label = { Text(m) }) }
                }
                vm.lastHint?.let { h ->
                    TextButton(onClick = { vm.useLastAmount() }, contentPadding = PaddingValues(0.dp)) {
                        Text("Last time: ${FormatUtils.formatInr(h.amountPaise)}" + (h.categoryId?.let { catById[it]?.name }?.let { " · $it" } ?: "") + " — use amount")
                    }
                }
                if (vm.recentCategoryIds.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.recentCategoryIds.mapNotNull { catById[it] }.forEach { cat ->
                        FilterChip(vm.categoryId == cat.id, { vm.pickCategory(if (vm.categoryId == cat.id) null else cat.id) }, { Text(cat.name) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerField("Category", categories, catById[vm.categoryId], { it.name }, { vm.pickCategory(it?.id) },
                        Modifier.weight(1f), noneLabel = "Uncategorised")
                    PickerField("Method", PaymentMethod.entries, vm.method, Labels::method, { if (it != null) vm.method = it }, Modifier.weight(1f))
                }
                OutlinedTextField(vm.notes, { vm.notes = it }, label = { Text("Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            Keypad(vm)
            Button(onClick = {
                view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
                vm.save(onBack)
            }, enabled = vm.isValid, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) {
                Text(if (vm.merchant.isBlank()) "Enter who it was paid to" else "Save")
            }
        }
    }
    if (dateOpen) DateDialog(vm.occurredAt, { vm.occurredAt = it }, { dateOpen = false })
}

@Composable
private fun Keypad(vm: AddTransactionViewModel) {
    val view = LocalView.current
    val rows = listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"), listOf("1", "2", "3", "−"), listOf(".", "0", "⌫", "+"))
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                r.forEach { k ->
                    val op = k in "÷×−+"
                    FilledTonalButton(
                        onClick = {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            if (k == "⌫") vm.backspace() else vm.press(k)
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = if (op) ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                                 else ButtonDefaults.filledTonalButtonColors()
                    ) {
                        if (k == "⌫") Icon(Icons.AutoMirrored.Filled.Backspace, "Delete")
                        else Text(k, fontSize = 22.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = vm::clear, modifier = Modifier.weight(1f).height(44.dp)) { Text("C") }
            OutlinedButton(onClick = vm::equals, modifier = Modifier.weight(3f).height(44.dp)) { Text("=") }
        }
    }
}
