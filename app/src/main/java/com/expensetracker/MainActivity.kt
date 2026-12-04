package com.expensetracker

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.expensetracker.security.AppLockPrefs
import com.expensetracker.security.BiometricHelper
import com.expensetracker.ui.nav.AppNavHost
import com.expensetracker.ui.theme.RupeeRadarTheme

/**
 * Single-activity host.
 *
 * Security (§9):
 *  - FLAG_SECURE prevents screenshots and screen recording on all views.
 *  - BiometricPrompt gate is shown when the user returns from background
 *    if "App Lock" is enabled in Settings (opt-in, off by default).
 *  - The gate stays up until auth succeeds; Cancel sends the app to background.
 */
class MainActivity : AppCompatActivity() {

    private companion object {
        /** Background time after which the app lock asks again. */
        const val RELOCK_GRACE_MS = 30_000L
    }

    /** Route asked for by the widget / QS tile ("+ Cash"); consumed by AppNavHost after unlock. */
    private val pendingOpen = androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pendingOpen.value = intent?.getStringExtra(com.expensetracker.widget.CashEntry.EXTRA_OPEN)

        // FLAG_SECURE: prevent screenshots / screen recording on all windows.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        enableEdgeToEdge()

        setContent {
            val pureBlack by com.expensetracker.ui.settings.DisplayPrefs.pureBlack.collectAsState()
            RupeeRadarTheme(pureBlack = pureBlack) {
                AppWithBiometricGate()
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(com.expensetracker.widget.CashEntry.EXTRA_OPEN)?.let { pendingOpen.value = it }
    }

    override fun onStop() {
        super.onStop()
        com.expensetracker.widget.SpendWidgetProvider.refresh(this)
    }

    @Composable
    private fun AppWithBiometricGate() {
        val lockEnabled = remember { AppLockPrefs.isEnabled(this) }

        // authState: null = checking, true = authenticated, false = locked/failed
        var authState by remember {
            mutableStateOf(if (lockEnabled) null else true)
        }
        var authError by remember { mutableStateOf<String?>(null) }
        var everUnlocked by remember { mutableStateOf(!lockEnabled) }

        fun showPrompt() {
            authState = null
            BiometricHelper.authenticate(
                activity   = this@MainActivity,
                title      = "Unlock Expense Tracker",
                subtitle   = "Confirm your identity to continue",
                onSuccess  = { authState = true; authError = null; everUnlocked = true },
                onFailure  = { msg -> authState = false; authError = msg }
            )
        }

        // Show biometric on first launch, and again whenever the app returns from
        // more than RELOCK_GRACE_MS in the background. The short grace period keeps
        // system pickers (backup folder, CSV file) from triggering a re-lock.
        // The lock setting is re-read on every return so toggling it in Settings
        // takes effect without restarting the app.
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
            var backgroundedAt = 0L
            // addObserver replays ON_START for the current state, which covers
            // the initial prompt on first launch.
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP ->
                        backgroundedAt = SystemClock.elapsedRealtime()
                    Lifecycle.Event.ON_START -> {
                        if (AppLockPrefs.isEnabled(this@MainActivity)) {
                            val awayTooLong = backgroundedAt != 0L &&
                                SystemClock.elapsedRealtime() - backgroundedAt > RELOCK_GRACE_MS
                            if (authState != true || awayTooLong) showPrompt()
                        }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        // Once unlocked, the app stays composed underneath the lock screen so a
        // re-lock doesn't throw away the screen the user was on.
        Box(Modifier.fillMaxSize()) {
            if (everUnlocked) AppNavHost(pendingOpen = pendingOpen.value, onOpened = { pendingOpen.value = null })
            when (authState) {
                true  -> Unit
                false -> LockedScreen(
                    errorMessage = authError,
                    onRetry      = { authError = null; showPrompt() }
                )
                null  -> LoadingScreen()
            }
        }
    }
}

@Composable
private fun LockedScreen(errorMessage: String?, onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Expense Tracker is locked",
                    style     = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                if (errorMessage != null) {
                    Text(
                        errorMessage,
                        style     = MaterialTheme.typography.bodySmall,
                        color     = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier  = Modifier.padding(top = 8.dp, start = 32.dp, end = 32.dp)
                    )
                }
                TextButton(
                    onClick  = onRetry,
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text("Try again")
                }
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color    = MaterialTheme.colorScheme.background
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}
