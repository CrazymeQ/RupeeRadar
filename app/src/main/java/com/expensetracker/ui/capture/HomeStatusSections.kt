package com.expensetracker.ui.capture

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.expensetracker.ui.theme.Space
import com.expensetracker.ui.util.FormatUtils

/** Capture warnings + "N bank SMS couldn't be read" — shown only when there is something to say. */
@Composable
fun CaptureStatusSection(vm: HomeStatusViewModel, onFix: () -> Unit, onOpenUnrecognized: () -> Unit) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    val issues by vm.issues.collectAsState()
    val unrec by vm.unrecognized.collectAsState()
    if (issues.isEmpty() && unrec == 0) return
    // Deliberately small (docs/UI_REQUIREMENTS.md): short labels, details live on the next screen.
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg),
        horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (issues.isNotEmpty()) StatusLink(Icons.Filled.Warning, SemDanger, "Capture needs fixing",
            issues.joinToString(" ") { CaptureHealth.message(it) }, onFix)
        if (unrec > 0) StatusLink(Icons.Filled.MarkEmailUnread, MaterialTheme.colorScheme.onSurfaceVariant,
            "$unrec unread SMS", "$unrec bank SMS couldn't be read. Help the app.", onOpenUnrecognized)
    }
}

@Composable
private fun StatusLink(icon: ImageVector, tint: Color, label: String, description: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .heightIn(min = 40.dp).padding(horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(Space.xs))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
