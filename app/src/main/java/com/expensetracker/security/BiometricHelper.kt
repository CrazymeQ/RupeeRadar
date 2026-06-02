package com.expensetracker.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Thin wrapper around [BiometricPrompt] (§9.5).
 *
 * [canAuthenticate] checks whether the device supports strong biometrics or
 * PIN/pattern/password fallback before we show the lock screen.
 *
 * [authenticate] shows the system biometric sheet. Results are delivered via
 * [onSuccess] / [onFailure] callbacks so callers don't need to manage the
 * callback object themselves.
 */
object BiometricHelper {

    /** Returns true when strong biometrics or device credential is enrolled. */
    fun canAuthenticate(context: Context): Boolean {
        val mgr = BiometricManager.from(context)
        val result = mgr.canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        return result == BiometricManager.BIOMETRIC_SUCCESS
    }

    /**
     * Show the biometric/PIN prompt.
     *
     * @param activity   The foreground [FragmentActivity] that hosts the prompt.
     * @param title      Primary title shown in the system sheet.
     * @param subtitle   Subtitle (optional).
     * @param onSuccess  Called on the main thread when the user authenticates.
     * @param onFailure  Called with an error message when auth fails or is cancelled.
     */
    fun authenticate(
        activity:  FragmentActivity,
        title:     String,
        subtitle:  String = "",
        onSuccess: () -> Unit,
        onFailure: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onFailure(errString.toString())
            }
            override fun onAuthenticationFailed() {
                // User presented an unrecognised biometric — prompt stays open; do nothing.
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle.ifBlank { null })
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()

        BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
    }
}
