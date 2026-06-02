package com.expensetracker.ui.debug

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.BuildConfig
import com.expensetracker.capture.ExpenseNotificationListener
import com.expensetracker.data.db.TransactionEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Step 4 debug verification screen.
 *
 * Shows:
 *  1. Capture status: SMS permission + Notification listener enabled?
 *  2. Scrollable list of all captured raw transactions with source badges.
 *
 * This screen is shown from [MainActivity] in debug builds only and is
 * entirely replaced by the production navigation graph in Step 6.
 */
@Composable
fun DebugCaptureScreen(
    vm: DebugCaptureViewModel = viewModel()
) {
    val context      = LocalContext.current
    val transactions by vm.transactions.collectAsState(initial = emptyList())
    val reviewCount  by vm.reviewCount.collectAsState(initial = 0)

    val smsGranted  = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                      PackageManager.PERMISSION_GRANTED
    val notifEnabled = isNotificationListenerEnabled(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ── Header ──────────────────────────────────────────────────────────
        Surface(
            color     = MaterialTheme.colorScheme.primaryContainer,
            modifier  = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text  = "Capture Debug",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(8.dp))
                StatusRow("READ_SMS permission",        smsGranted)
                StatusRow("Notification listener",      notifEnabled)
                StatusRow(
                    label  = "Transactions captured",
                    ok     = transactions.isNotEmpty(),
                    detail = "${transactions.size} total, $reviewCount need review"
                )
            }
        }

        // ── Transaction list ─────────────────────────────────────────────────
        if (transactions.isEmpty()) {
            Box(
                modifier         = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No transactions captured yet", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text  = if (!smsGranted) "Grant READ_SMS permission and open the app again."
                                else "Send yourself a bank debit SMS to test.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(transactions, key = { it.id }) { tx ->
                    CaptureCard(tx)
                }
            }
        }
    }
}

// ── Sub-composables ───────────────────────────────────────────────────────────

@Composable
private fun StatusRow(label: String, ok: Boolean, detail: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier.padding(vertical = 2.dp)
    ) {
        Text(
            text  = if (ok) "✓" else "✗",
            color = if (ok) Color(0xFF06A77D) else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold,
            modifier   = Modifier.width(24.dp)
        )
        Text(
            text  = if (detail != null) "$label — $detail" else label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun CaptureCard(tx: TransactionEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(12.dp),
        colors   = CardDefaults.cardColors(
            containerColor = if (tx.isExpense)
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.15f)
            else
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.2f)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier            = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment   = Alignment.CenterVertically
            ) {
                // Source badge
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = sourceBadgeColor(tx.rawSource)
                ) {
                    Text(
                        text     = tx.rawSource,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style    = MaterialTheme.typography.labelMedium,
                        color    = Color.White
                    )
                }

                // Amount
                Text(
                    text       = "${if (tx.isExpense) "−" else "+"}₹${"%.2f".format(tx.amount)}",
                    fontWeight = FontWeight.Bold,
                    color      = if (tx.isExpense) MaterialTheme.colorScheme.error
                                 else              Color(0xFF06A77D)
                )
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text  = tx.merchant ?: "(merchant unknown)",
                style = MaterialTheme.typography.bodyLarge,
                color = if (tx.merchant != null) MaterialTheme.colorScheme.onSurface
                        else                     MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text  = formatEpoch(tx.occurredAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text  = "conf=%.1f%s".format(
                        tx.confidence * 100,
                        if (tx.needsReview) " ⚑" else ""
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (tx.needsReview) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Raw body visible in debug builds only (§9.7)
            if (BuildConfig.DEBUG && tx.rawBody.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(4.dp))
                Text(
                    text       = tx.rawBody,
                    style      = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color      = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines   = 3,
                    fontSize   = 10.sp
                )
            }
        }
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

private fun sourceBadgeColor(source: String): Color = when (source) {
    "SMS"          -> Color(0xFF457B9D)
    "NOTIFICATION" -> Color(0xFF9C6644)
    "MANUAL"       -> Color(0xFF06A77D)
    else           -> Color(0xFF6C757D)
}

private fun formatEpoch(millis: Long): String =
    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(millis))

private fun isNotificationListenerEnabled(context: Context): Boolean {
    val componentName = ComponentName(context, ExpenseNotificationListener::class.java)
    val flat = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ) ?: return false
    return flat.contains(componentName.flattenToString())
}
