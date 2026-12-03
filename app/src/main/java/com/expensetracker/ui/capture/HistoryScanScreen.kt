package com.expensetracker.ui.capture

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.expensetracker.capture.SmsBackfillWorker as W

/** SMS history scan: live progress, then "N transactions across M accounts". */
@Composable
fun HistoryScanScreen(onDone: () -> Unit, onOpenUnrecognized: () -> Unit) {
    val context = LocalContext.current
    val infos by remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(W.WORK_NAME) }
        .collectAsState(initial = null)
    val info = infos?.lastOrNull()

    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            infos == null -> CircularProgressIndicator()
            info == null || info.state == WorkInfo.State.CANCELLED || info.state == WorkInfo.State.FAILED -> {
                Text(if (info?.state == WorkInfo.State.FAILED) "The scan stopped with an error." else "No scan is running.",
                    style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(24.dp)); Button(onClick = onDone) { Text("Continue") }
            }
            info.state == WorkInfo.State.SUCCEEDED -> Summary(info, onDone, onOpenUnrecognized)
            else -> {
                val scanned = info.progress.getInt(W.KEY_SCANNED, 0)
                val total = info.progress.getInt(W.KEY_TOTAL, 0)
                val found = info.progress.getInt(W.KEY_FOUND, 0)
                Text("Reading your SMS history", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(24.dp))
                if (total > 0) LinearProgressIndicator(progress = { scanned.toFloat() / total }, Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Text(if (total > 0) "$scanned of $total messages · $found transactions found" else "Starting…",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text("Everything stays on this phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(32.dp)); TextButton(onClick = onDone) { Text("Continue in background") }
            }
        }
    }
}

@Composable
private fun Summary(info: WorkInfo, onDone: () -> Unit, onOpenUnrecognized: () -> Unit) {
    val o = info.outputData
    if (o.getBoolean(W.KEY_SKIPPED, false)) {
        Text("SMS permission isn't granted, so nothing was read.", textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp)); Button(onClick = onDone) { Text("Continue") }; return
    }
    val total = o.getInt(W.KEY_TOTAL_TX, 0); val accounts = o.getInt(W.KEY_ACCOUNTS, 0)
    val new = o.getInt(W.KEY_FOUND, 0); val unrec = o.getInt(W.KEY_UNRECOGNIZED, 0)
    Text("Done", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(12.dp))
    Text("%,d transactions across %d account%s".format(total, accounts, if (accounts == 1) "" else "s"),
        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Text("$new new from ${o.getInt(W.KEY_SCANNED, 0)} messages read", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (unrec > 0) {
        Spacer(Modifier.height(16.dp))
        Text("$unrec bank message${if (unrec == 1) "" else "s"} couldn't be read automatically.", textAlign = TextAlign.Center)
        TextButton(onClick = onOpenUnrecognized) { Text("Show me") }
    }
    Spacer(Modifier.height(24.dp)); Button(onClick = onDone) { Text("Go to Home") }
}
