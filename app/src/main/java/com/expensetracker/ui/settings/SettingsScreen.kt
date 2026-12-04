package com.expensetracker.ui.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.security.BiometricHelper
import com.expensetracker.ui.nav.AppDestination

@Composable
fun SettingsScreen(
    onNavigate: (AppDestination) -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val state           by vm.uiState.collectAsState()
    val driveFolderUri  by vm.driveFolderUri.collectAsState()
    val driveState      by vm.driveBackupState.collectAsState()
    val context         = LocalContext.current
    var showWipeDialog   by remember { mutableStateOf(false) }
    val cycleDay         by com.expensetracker.data.cycle.MonthCycle.startDay.collectAsState()
    var monthDialog      by remember { mutableStateOf(false) }
    val salary           by vm.salary.collectAsState()
    val reportOn         by vm.reportCard.collectAsState()
    val reportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> vm.setReportCard(granted) }
    val canUseBiometrics = remember { BiometricHelper.canAuthenticate(context) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.READ_SMS] == true) {
            vm.rescanSmsInbox()
            onNavigate(AppDestination.HistoryScan)
        }
    }

    // Drive folder picker
    val driveFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) vm.onDriveFolderPicked(uri)
    }

    fun hasSmsPermission() = context.checkSelfPermission(Manifest.permission.READ_SMS) ==
            PackageManager.PERMISSION_GRANTED

    LazyColumn(
        modifier       = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item { SectionHeader("Categorisation") }
        item {
            SettingsItem(
                icon    = Icons.Filled.Category,
                title   = "Categories",
                summary = "${state.categories.size} categories",
                onClick = { onNavigate(AppDestination.CategoryList) }
            )
        }
        item {
            SettingsItem(
                icon    = Icons.Filled.Rule,
                title   = "Rules",
                summary = "${state.rules.size} rules",
                onClick = { onNavigate(AppDestination.RuleList) }
            )
        }

        item { SectionHeader("Organize") }
        item {
            SettingsItem(
                icon    = Icons.Filled.Sell,
                title   = "Tags",
                summary = "Total spend per tag — trips, events",
                onClick = { onNavigate(AppDestination.Tags) }
            )
        }
        item {
            SettingsItem(
                icon    = Icons.Filled.People,
                title   = "Lend & borrow",
                summary = "Who owes you, whom you owe",
                onClick = { onNavigate(AppDestination.Ledger) }
            )
        }
        item {
            SettingsItem(
                icon    = Icons.Filled.Savings,
                title   = "Savings goals",
                summary = "Targets with progress",
                onClick = { onNavigate(AppDestination.Goals) }
            )
        }

        item { SectionHeader("Budgets") }
        item {
            SettingsItem(
                icon    = Icons.Filled.AccountBalanceWallet,
                title   = "Monthly Budgets",
                summary = if (state.budgets.isEmpty()) "No budgets set" else "${state.budgets.size} budgets",
                onClick = { onNavigate(AppDestination.BudgetList) }
            )
        }

        item {
            SettingsItem(
                icon    = Icons.Filled.EventRepeat,
                title   = "Usual salary day",
                summary = "Month starts on the " + com.expensetracker.data.cycle.MonthCycle.dayLabel(cycleDay) +
                    (salary?.let { if (it.suggestedStartDay != cycleDay) " · suggested: ${it.suggestedStartDay}" else "" } ?: ""),
                onClick = { vm.loadSalary(); monthDialog = true }
            )
        }
        item {
            SettingsToggle(
                icon    = Icons.Filled.Assessment,
                title   = "Monthly report card",
                summary = "A notification with last month's summary when a new month starts",
                checked = reportOn,
                onCheckedChange = { on ->
                    if (on && android.os.Build.VERSION.SDK_INT >= 33 &&
                        !com.expensetracker.data.recurring.ReminderNotifier.canNotify(context))
                        reportLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else vm.setReportCard(on)
                }
            )
        }

        item { SectionHeader("Display") }
        item {
            val black by DisplayPrefs.pureBlack.collectAsState()
            SettingsToggle(
                icon    = Icons.Filled.DarkMode,
                title   = "Pure black dark mode",
                summary = "True black backgrounds when the phone is in dark mode (saves battery on OLED)",
                checked = black,
                onCheckedChange = { DisplayPrefs.setPureBlack(it) }
            )
        }
        item {
            val compact by DisplayPrefs.compactAmounts.collectAsState()
            SettingsToggle(
                icon    = Icons.Filled.Numbers,
                title   = "Short amounts (₹1.25L)",
                summary = "Lakh/crore for the big numbers on Home and the widget. Lists always show the full amount.",
                checked = compact,
                onCheckedChange = { DisplayPrefs.setCompact(it); com.expensetracker.widget.SpendWidgetProvider.refresh(context) }
            )
        }

        item { SectionHeader("Cards") }
        item {
            SettingsItem(
                icon    = Icons.Filled.CreditCard,
                title   = "Credit cards",
                summary = "Statement day, due day, limit · statements",
                onClick = { onNavigate(AppDestination.Cards) }
            )
        }

        item { SectionHeader("Recurring") }
        item {
            SettingsItem(
                icon    = Icons.Filled.Repeat,
                title   = "Recurring payments & reminders",
                summary = "SIPs, EMIs, bills, subscriptions · reminder notifications",
                onClick = { onNavigate(AppDestination.Recurring) }
            )
        }

        item { SectionHeader("Data Sources") }
        item {
            SettingsItem(
                icon    = Icons.Filled.MarkEmailUnread,
                title   = "Unrecognized SMS",
                summary = "Bank messages the app couldn't read · saved patterns",
                onClick = { onNavigate(AppDestination.Unrecognized) }
            )
        }
        item {
            SettingsItem(
                icon    = Icons.Filled.BatteryAlert,
                title   = "Keep capture running",
                summary = "Battery settings for your phone so SMS keep being read",
                onClick = { onNavigate(AppDestination.CaptureHelp) }
            )
        }
        item {
            SettingsItem(
                icon    = Icons.Filled.Notifications,
                title   = "Notification Sources",
                summary = "${state.allowedPackages.size} apps allowed",
                onClick = { onNavigate(AppDestination.NotifSources) }
            )
        }
        item {
            SettingsItem(
                icon    = Icons.Filled.Sync,
                title   = "Re-scan SMS Inbox",
                summary = "Import past bank SMS messages into the app",
                onClick = {
                    if (hasSmsPermission()) {
                        vm.rescanSmsInbox()
                        onNavigate(AppDestination.HistoryScan)
                    } else {
                        smsPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.RECEIVE_SMS
                            )
                        )
                    }
                }
            )
        }

        // ── Import Transactions ───────────────────────────────────────────────
        item { SectionHeader("Import Transactions") }
        item {
            SettingsItem(
                icon    = Icons.Filled.FileUpload,
                title   = "Import bank statement (CSV)",
                summary = "Map the columns; rows already in the app are skipped",
                onClick = { onNavigate(AppDestination.CsvImport) }
            )
        }

        // ── Drive Auto-backup ─────────────────────────────────────────────────
        item { SectionHeader("Cloud Backup (Google Drive / Dropbox)") }
        item {
            val folderSummary = if (driveFolderUri != null) {
                val lastMsg = vm.driveLastBackupMsg
                if (lastMsg.isNotBlank()) "Last backup: $lastMsg" else "Folder selected — backing up daily"
            } else {
                "Tap to choose a Drive or Dropbox folder"
            }
            SettingsItem(
                icon    = Icons.Filled.CloudUpload,
                title   = if (driveFolderUri != null) "Backup folder set" else "Configure backup folder",
                summary = folderSummary,
                onClick = { driveFolderLauncher.launch(null) }
            )
        }
        if (driveFolderUri != null) {
            item {
                SettingsItem(
                    icon    = Icons.Filled.Backup,
                    title   = "Back up now",
                    summary = when (driveState) {
                        is BackupUiState.Loading -> (driveState as BackupUiState.Loading).message
                        is BackupUiState.Success -> (driveState as BackupUiState.Success).message
                        is BackupUiState.Error   -> (driveState as BackupUiState.Error).message
                        else -> "Write snapshot to your chosen folder immediately"
                    },
                    onClick = { vm.backupToDriveNow() }
                )
            }
            item {
                SettingsItem(
                    icon       = Icons.Filled.FolderOff,
                    title      = "Remove backup folder",
                    summary    = "Stop auto-backup and forget the folder",
                    onClick    = { vm.removeDriveFolder() },
                    titleColor = MaterialTheme.colorScheme.error
                )
            }
        }

        item { SectionHeader("Security") }
        if (canUseBiometrics) {
            item {
                SettingsToggle(
                    icon    = Icons.Filled.Lock,
                    title   = "App Lock",
                    summary = "Require biometric or PIN to open the app",
                    checked = state.biometricLockEnabled,
                    onCheckedChange = { vm.setBiometricLock(it) }
                )
            }
        }

        item { SectionHeader("Backup & Restore") }
        item {
            SettingsItem(
                icon    = Icons.Filled.Backup,
                title   = "Backup & Restore",
                summary = "AES-256-GCM encrypted backup to a file",
                onClick = { onNavigate(AppDestination.BackupRestore) }
            )
        }

        item { SectionHeader("Data") }
        item {
            SettingsItem(
                icon    = Icons.Filled.DeleteForever,
                title   = "Wipe All Transactions",
                summary = "Permanently delete all captured transactions",
                onClick = { showWipeDialog = true },
                titleColor = MaterialTheme.colorScheme.error
            )
        }
    }


    if (monthDialog) MonthStartDialog(cycleDay, salary,
        onPick = { com.expensetracker.data.cycle.MonthCycle.set(context, it); monthDialog = false },
        onDismiss = { monthDialog = false })

    if (showWipeDialog) {
        AlertDialog(
            onDismissRequest = { showWipeDialog = false },
            title            = { Text("Wipe All Transactions?") },
            text             = {
                Text("This will permanently delete ALL transactions. " +
                     "Categories, rules, and budgets are preserved. This cannot be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.wipeAllData()
                    showWipeDialog = false
                }) {
                    Text("Wipe", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text     = title,
        style    = MaterialTheme.typography.labelMedium,
        color    = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SettingsItem(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        onClick  = onClick
    ) {
        Row(
            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
                Text(summary, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
        }
    }
    HorizontalDivider(
        modifier  = Modifier.padding(start = 56.dp),
        thickness = 0.5.dp,
        color     = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

@Composable
private fun SettingsToggle(
    icon: ImageVector,
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier          = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(summary, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
    HorizontalDivider(
        modifier  = Modifier.padding(start = 56.dp),
        thickness = 0.5.dp,
        color     = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}
