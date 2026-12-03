package com.expensetracker.ui.capture

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.expensetracker.capture.CaptureHealth
import com.expensetracker.capture.CaptureHealthStore

/** Why capture can stop, and the battery settings to change on this phone's brand. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureHelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val issues = CaptureHealthStore.issues(context)
    Scaffold(topBar = {
        TopAppBar(title = { Text("Keep capture running") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (issues.isEmpty()) Text("Capture looks healthy.", style = MaterialTheme.typography.titleMedium)
            issues.forEach { Text("• " + CaptureHealth.message(it), color = MaterialTheme.colorScheme.error) }
            Text("Phone makers stop apps in the background to save battery. The app then misses SMS until you open it again. " +
                "Allow it to run without restrictions:", style = MaterialTheme.typography.bodyMedium)
            Text(oemSteps(Build.MANUFACTURER), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { open(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }, Modifier.fillMaxWidth()) {
                Text("Open battery optimisation")
            }
            OutlinedButton(onClick = {
                open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }, Modifier.fillMaxWidth()) { Text("Open this app's settings") }
            OutlinedButton(onClick = { open(context, Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }, Modifier.fillMaxWidth()) {
                Text("Notification access")
            }
        }
    }
}

private fun open(context: android.content.Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Per-brand steps (spec: per-OEM battery-optimisation help). */
fun oemSteps(manufacturer: String): String = when (manufacturer.lowercase()) {
    "oneplus", "oppo", "realme" ->
        "${manufacturer.replaceFirstChar { it.uppercase() }}: Settings → Apps → Expense Tracker → Battery → \"Allow background activity\" on, and " +
        "battery usage \"Unrestricted\". In Recent apps, lock the app (pull down on its card) so it isn't cleared."
    "xiaomi", "redmi", "poco" ->
        "Xiaomi / Redmi / POCO: Settings → Apps → Manage apps → Expense Tracker → Autostart ON, and Battery saver → \"No restrictions\"."
    "samsung" ->
        "Samsung: Settings → Battery → Background usage limits → remove Expense Tracker from \"Sleeping apps\" and \"Deep sleeping apps\"; " +
        "app battery setting \"Unrestricted\"."
    "vivo", "iqoo" ->
        "vivo / iQOO: Settings → Battery → Background power consumption → Expense Tracker → allow; also enable Autostart in i Manager."
    "huawei", "honor" ->
        "Huawei / Honor: Settings → Battery → App launch → Expense Tracker → Manage manually, all three switches on."
    else ->
        "Settings → Apps → Expense Tracker → Battery → \"Unrestricted\" (or \"Don't optimise\")."
}
