package com.expensetracker.ui.cards

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.data.card.CardSummary
import com.expensetracker.data.card.StatementPdf
import com.expensetracker.data.db.isDebit
import com.expensetracker.money.Money
import com.expensetracker.ui.common.TypeBadge
import com.expensetracker.ui.util.FormatUtils
import com.expensetracker.ui.util.Labels
import com.expensetracker.ui.util.ShareFile
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One card: cycle picker, billed / unbilled, utilisation, due date, payments, app vs bank, items, export. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardStatementScreen(accountId: Long, onBack: () -> Unit, vm: CardsViewModel = viewModel()) {
    LaunchedEffect(accountId) { vm.open(accountId) }
    val state by vm.statement.collectAsState()
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val card = state.card
    val s = state.summary
    val dayFmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
    val fullFmt = remember { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()) }

    fun export(pdf: Boolean) {
        if (card == null || s == null) return
        val name = "card_${card.last4}_${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(s.cycle.endInclusive))}"
        val file = File(context.cacheDir, if (pdf) "$name.pdf" else "$name.csv")
        if (pdf) StatementPdf.write(file, cardName(card), s) { fullFmt.format(Date(it)) }
        else file.writeText(CardSummary.toCsv(s) { fullFmt.format(Date(it)) })
        ShareFile.share(context, file, if (pdf) "application/pdf" else "text/csv", "Share statement")
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(card?.let(::cardName) ?: "Card") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } },
            actions = {
                IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, "Card settings") }
                IconButton(onClick = { export(false) }) { Icon(Icons.Filled.TableChart, "Export CSV") }
                IconButton(onClick = { export(true) }) { Icon(Icons.Filled.PictureAsPdf, "Export PDF") }
            }
        )
    }) { pad ->
        if (card == null || s == null) {
            Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = vm::previousCycle) { Icon(Icons.Filled.ChevronLeft, "Previous cycle") }
                    Text("${dayFmt.format(Date(s.cycle.start))} – ${dayFmt.format(Date(s.cycle.endInclusive))}",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = vm::nextCycle, enabled = !state.isCurrent) { Icon(Icons.Filled.ChevronRight, "Next cycle") }
                }
                if (card.billingDay == null) Text("Set the statement day (✎) to match your bank's cycles. Showing the calendar month.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { SummaryCard(s, state.isCurrent, dueDate(card.dueDay, s.cycle.endInclusive, s.bankStatement?.dueDate)?.let { fullFmt.format(Date(it)) }) }
            if (s.items.isEmpty()) item {
                Text("No card transactions in this cycle.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(s.items, key = { it.id }) { t ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t.merchant ?: "Unknown", maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                            Labels.badge(t.type, t.status)?.let { TypeBadge(it) }
                        }
                        Text(FormatUtils.formatFullDate(t.occurredAt), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (t.isDebit) "" else "− ") + Money.format(t.amountPaise))
                }
            }
        }
    }
    if (editing && card != null) CardSetupDialog(card, onSave = { vm.saveCard(it); editing = false }, onDismiss = { editing = false })
}

@Composable
private fun SummaryCard(s: CardSummary, isCurrent: Boolean, due: String?) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AmountLine(if (isCurrent) "Unbilled so far" else "Billed", s.billedPaise, bold = true)
            if (s.creditsPaise > 0) AmountLine("Includes refunds / credits", -s.creditsPaise)
            s.utilization?.let { u ->
                LinearProgressIndicator(progress = { u.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    color = if (u > 0.8f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Text("${(u * 100).toInt()}% of limit used", style = MaterialTheme.typography.bodySmall)
            }
            if (!isCurrent) {
                due?.let { Text("Due $it", style = MaterialTheme.typography.bodyMedium) }
                AmountLine("Payments received", s.paymentsPaise)
                s.bankStatement?.let { b ->
                    HorizontalDivider()
                    AmountLine("Bank statement total", b.totalDuePaise)
                    AmountLine("App total", s.billedPaise)
                    val diff = s.mismatchPaise ?: 0L
                    if (diff != 0L) Text(
                        "Difference ${Money.format(kotlin.math.abs(diff))} — " +
                        (if (diff > 0) "the bank shows more; some card SMS may be missing." else "the app shows more; check for duplicates."),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
                    ) else Text("Matches the bank ✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                } ?: Text("No statement SMS for this cycle yet.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AmountLine(label: String, paise: Long, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), fontWeight = if (bold) FontWeight.SemiBold else null)
        Text((if (paise < 0) "− " else "") + Money.format(kotlin.math.abs(paise)), fontWeight = if (bold) FontWeight.SemiBold else null)
    }
}

/** Bank's due date when known, else the card's due day in the month after the cycle ends. */
private fun dueDate(dueDay: Int?, cycleEnd: Long, bankDue: Long?): Long? {
    if (bankDue != null) return bankDue
    val d = dueDay ?: return null
    val c = Calendar.getInstance().apply { timeInMillis = cycleEnd }
    if (d <= c.get(Calendar.DAY_OF_MONTH)) c.add(Calendar.MONTH, 1)
    c.set(Calendar.DAY_OF_MONTH, d.coerceAtMost(c.getActualMaximum(Calendar.DAY_OF_MONTH)))
    return c.timeInMillis
}
