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
    val importState     by vm.importState.collectAsState()
    val csvImportState  by vm.csvImportState.collectAsState()
    val driveFolderUri  by vm.driveFolderUri.collectAsState()
    val driveState      by vm.driveBackupState.collectAsState()
    val context         = LocalContext.current
    var showWipeDialog   by remember { mutableStateOf(false) }
    var showRescanToast  by remember { mutableStateOf(false) }
    var showCsvResult    by remember { mutableStateOf(false) }
    val canUseBiometrics = remember { BiometricHelper.canAuthenticate(context) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.READ_SMS] == true) {
            vm.rescanSmsInbox()
            showRescanToast = true
        }
    }

    // CSV file picker
    val csvPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            vm.importCsv(uri)
            showCsvResult = true
        }
    }

    // Drive folder picker
    val driveFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) vm.onDriveFolderPicked(uri)
    }

    // Show CSV result dialog when import completes
    LaunchedEffect(csvImportState) {
        if (csvImportState is ImportUiState.Success || csvImportState is ImportUiState.Error) {
            showCsvResult = true
        }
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

        item { SectionHeader("Budgets") }
        item {
            SettingsItem(
                icon    = Icons.Filled.AccountBalanceWallet,
                title   = "Monthly Budgets",
                summary = if (state.budgets.isEmpty()) "No budgets set" else "${state.budgets.size} budgets",
                onClick = { onNavigate(AppDestination.BudgetList) }
            )
        }

        item { SectionHeader("Data Sources") }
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
                        showRescanToast = true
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

        item {
            val (summary, enabled) = when (importState) {
                is ImportUiState.Loading ->
                    "Importing…" to false
                is ImportUiState.Success ->
                    (importState as ImportUiState.Success).message to true
                is ImportUiState.Error ->
                    "Error: ${(importState as ImportUiState.Error).message}" to true
                else ->
                    "Run tools/sms_classify.py, then tap here" to true
            }
            SettingsItem(
                icon    = Icons.Filled.AutoAwesome,
                title   = "Import AI Classifications",
                summary = summary,
                onClick = {
                    if (enabled) {
                        vm.importOllamaClassifications()
                    }
                }
            )
        }

        // ── Import Transactions ───────────────────────────────────────────────
        item { SectionHeader("Import Transactions") }
        item {
            val csvSummary = when (csvImportState) {
                is ImportUiState.Loading -> "Importing…"
                is ImportUiState.Success -> (csvImportState as ImportUiState.Success).message
                is ImportUiState.Error   -> "Error — tap to retry"
                else -> "Import a CSV file with your transactions"
            }
            SettingsItem(
                icon    = Icons.Filled.FileUpload,
                title   = "Import from CSV",
                summary = csvSummary,
                onClick = {
                    vm.clearCsvImportState()
                    csvPickerLauncher.launch("text/*")
                }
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

    // CSV import result dialog
    if (showCsvResult && csvImportState !is ImportUiState.Idle && csvImportState !is ImportUiState.Loading) {
        AlertDialog(
            onDismissRequest = { showCsvResult = false; vm.clearCsvImportState() },
            title = {
                Text(if (csvImportState is ImportUiState.Success) "Import Complete" else "Import Error")
            },
            text = {
                when (csvImportState) {
                    is ImportUiState.Success ->
                        Text((csvImportState as ImportUiState.Success).message)
                    is ImportUiState.Error ->
                        Text((csvImportState as ImportUiState.Error).message)
                    else -> {}
                }
            },
            confirmButton = {
                TextButton(onClick = { showCsvResult = false; vm.clearCsvImportState() }) {
                    Text("OK")
                }
            }
        )
    }

    if (showRescanToast) {
        AlertDialog(
            onDismissRequest = { showRescanToast = false },
            title = { Text("Re-scan started") },
            text  = { Text("SMS inbox scan is running in the background. New transactions will appear shortly.") },
            confirmButton = {
                TextButton(onClick = { showRescanToast = false }) { Text("OK") }
            }
        )
    }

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
