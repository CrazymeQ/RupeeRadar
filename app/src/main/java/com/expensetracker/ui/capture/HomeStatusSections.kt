package com.expensetracker.ui.capture

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.expensetracker.capture.CaptureHealth
import com.expensetracker.ui.theme.SemDanger
import com.expensetracker.ui.theme.SemWarningSoft
import com.expensetracker.ui.theme.Space
import com.expensetracker.ui.util.FormatUtils

/** Capture warnings + "N bank SMS couldn't be read" — shown only when there is something to say. */
@Composable
fun CaptureStatusSection(vm: HomeStatusViewModel, onFix: () -> Unit, onOpenUnrecognized: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    val issues by vm.issues.collectAsState()
    val unrec by vm.unrecognized.collectAsState()
    if (issues.isEmpty() && unrec == 0) return
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.xs), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (issues.isNotEmpty()) Surface(shape = RoundedCornerShape(12.dp), color = SemWarningSoft, onClick = onFix, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = SemDanger, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.sm))
                Column(Modifier.weight(1f)) {
                    issues.forEach { Text(CaptureHealth.message(it), style = MaterialTheme.typography.bodySmall) }
                }
                Text("Fix", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (unrec > 0) AssistChip(onClick = onOpenUnrecognized,
            label = { Text("$unrec bank SMS couldn't be read — help the app") },
            leadingIcon = { Icon(Icons.Filled.MarkEmailUnread, null, Modifier.size(18.dp)) })
    }
}

/** Accounts card: last balance quoted by each bank, and when. */
@Composable
fun AccountsCard(vm: HomeStatusViewModel) {
    val list by vm.balances.collectAsState()
    if (list.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = Space.xl, start = Space.lg, end = Space.lg)) {
        Text("Accounts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(Space.sm))
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                list.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.nickname ?: "${a.institution} ••${a.last4}", style = MaterialTheme.typography.bodyMedium)
                            a.balanceAsOf?.let { Text("as of " + FormatUtils.formatFullDate(it), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        val b = a.lastKnownBalancePaise!!
                        Text((if (b < 0) "- " else "") + FormatUtils.formatInr(kotlin.math.abs(b)), style = MaterialTheme.typography.titleMedium,
                            color = if (b < 0) SemDanger else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text("From the balance your bank quotes in its SMS.", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
