package com.expensetracker

import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE: prevent screenshots / screen recording on all windows.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        enableEdgeToEdge()

        setContent {
            RupeeRadarTheme {
                AppWithBiometricGate()
            }
        }
    }

    @Composable
    private fun AppWithBiometricGate() {
        val lockEnabled = remember { AppLockPrefs.isEnabled(this) }

        // authState: null = checking, true = authenticated, false = locked/failed
        var authState by remember {
            mutableStateOf(if (lockEnabled) null else true)
        }
        var authError by remember { mutableStateOf<String?>(null) }

        fun showPrompt() {
            authState = null
            BiometricHelper.authenticate(
                activity   = this@MainActivity,
                title      = "Unlock Expense Tracker",
                subtitle   = "Confirm your identity to continue",
                onSuccess  = { authState = true;  authError = null },
                onFailure  = { msg -> authState = false; authError = msg }
            )
        }

        // Show biometric on first launch and each time app returns from background.
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, lockEnabled) {
            if (!lockEnabled) return@DisposableEffect onDispose {}
            showPrompt()  // initial auth on first composition
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START && authState != true) showPrompt()
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        when (authState) {
            true  -> AppNavHost()   // Authenticated — show the app
            false -> LockedScreen(
                errorMessage = authError,
                onRetry      = {
                    authState = null
                    authError = null
                    BiometricHelper.authenticate(
                        activity   = this,
                        title      = "Unlock Expense Tracker",
                        onSuccess  = { authState = true; authError = null },
                        onFailure  = { msg -> authState = false; authError = msg }
                    )
                }
            )
            null  -> LoadingScreen()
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
