package com.expensetracker.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.expensetracker.capture.NotificationPackages

private data class AppEntry(val packageName: String, val label: String)

private val KNOWN_APPS = listOf(
    AppEntry("com.google.android.apps.nbu.paisa.user", "Google Pay"),
    AppEntry("net.one97.paytm",                         "Paytm"),
    AppEntry("com.phonepe.app",                         "PhonePe"),
    AppEntry("in.org.npci.upiapp",                      "BHIM"),
    AppEntry("com.amazon.mShop.android.shopping",       "Amazon Pay"),
    AppEntry("com.freecharge.android",                  "FreeCharge"),
    AppEntry("com.mobikwik_new",                        "MobiKwik"),
    AppEntry("com.csam.icici.bank.imobile",             "ICICI iMobile"),
    AppEntry("com.sbi.SBIFreedomPlus",                  "SBI YONO"),
    AppEntry("com.snapwork.hdfc",                        "HDFC MobileBanking"),
    AppEntry("com.axis.mobile",                          "Axis Mobile"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSourcesScreen(
    onBack: () -> Unit,
    vm: SettingsViewModel = viewModel()
) {
    val state   by vm.uiState.collectAsState()
    var allowed by remember(state.allowedPackages) { mutableStateOf(state.allowedPackages) }

    Scaffold(
        topBar = {
            TopAppBar(
                title          = { Text("Notification Sources") },
                navigationIcon = {
                    IconButton(onClick = {
                        vm.setAllowedPackages(allowed)
                        onBack()
                    }) {
                        Icon(Icons.Filled.ArrowBack, "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier       = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item {
                Text(
                    "Allow the app to read transaction notifications from these apps.",
                    style    = MaterialTheme.typography.bodyMedium,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            items(KNOWN_APPS, key = { it.packageName }) { app ->
                val isEnabled = app.packageName in allowed
                Row(
                    modifier          = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked         = isEnabled,
                        onCheckedChange = { on ->
                            allowed = if (on) allowed + app.packageName
                                      else  allowed - app.packageName
                            vm.setAllowedPackages(allowed)
                        }
                    )
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}
