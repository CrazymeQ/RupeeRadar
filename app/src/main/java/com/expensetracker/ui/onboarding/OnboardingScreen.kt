package com.expensetracker.ui.onboarding

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

private data class OnboardPage(
    val icon: ImageVector,
    val title: String,
    val body: String
)

private val pages = listOf(
    OnboardPage(
        icon  = Icons.Filled.Analytics,
        title = "Effortless Expense Tracking",
        body  = "Expense Tracker automatically reads your bank SMS messages and UPI " +
                "app notifications to record every transaction — no manual entry needed."
    ),
    OnboardPage(
        icon  = Icons.Filled.Sms,
        title = "What the App Reads",
        body  = "Only bank transaction alerts (HDFC, SBI, ICICI, Axis, Kotak…) and " +
                "payment app notifications (GPay, PhonePe, Paytm…) are processed. " +
                "Personal messages are never read or stored."
    ),
    OnboardPage(
        icon  = Icons.Filled.Lock,
        title = "Private by Design",
        body  = "All data stays on your device — no internet, no cloud, no ads. " +
                "Grant SMS and notification access below so the app can start tracking."
    )
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    vm: OnboardingViewModel = viewModel()
) {
    val context     = LocalContext.current
    val pagerState  = rememberPagerState { pages.size }
    val scope       = rememberCoroutineScope()
    val isLastPage  = pagerState.currentPage == pages.lastIndex

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        // Trigger backfill only if READ_SMS was actually granted — otherwise
        // SmsBackfill.run() would skip anyway and waste a work slot.
        val readSmsGranted = permissions[Manifest.permission.READ_SMS] == true
        if (readSmsGranted) vm.triggerBackfill()
        vm.markOnboardingDone()
        onFinished()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* POST_NOTIFICATIONS — proceed regardless; notification display is optional */ }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))

            HorizontalPager(
                state    = pagerState,
                modifier = Modifier.weight(6f)
            ) { index ->
                OnboardPageContent(pages[index])
            }

            // Dot indicators
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 24.dp)
            ) {
                repeat(pages.size) { i ->
                    val selected = pagerState.currentPage == i
                    Surface(
                        modifier = Modifier.size(if (selected) 10.dp else 8.dp),
                        shape    = MaterialTheme.shapes.small,
                        color    = if (selected) MaterialTheme.colorScheme.primary
                                   else MaterialTheme.colorScheme.outlineVariant
                    ) {}
                }
            }

            // CTA button
            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                onClick = {
                    if (isLastPage) {
                        // Request POST_NOTIFICATIONS first (Android 13+) — non-blocking
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        // Open notification listener settings — user may grant or skip
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        )
                        // SMS permission dialog: markOnboardingDone + onFinished are
                        // called inside the smsLauncher result callback after the user
                        // responds, so we never navigate away before the dialog appears.
                        smsLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.RECEIVE_SMS
                            )
                        )
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                }
            ) {
                Text(if (isLastPage) "Grant Access & Start" else "Next")
            }

            TextButton(
                onClick = {
                    vm.markOnboardingDone()
                    onFinished()
                },
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Text("Skip for now", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OnboardPageContent(page: OnboardPage) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize()
    ) {
        Icon(
            imageVector        = page.icon,
            contentDescription = null,
            modifier           = Modifier.size(96.dp),
            tint               = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(32.dp))
        Text(
            text      = page.title,
            style     = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text      = page.body,
            style     = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color     = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

