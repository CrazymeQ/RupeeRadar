package com.expensetracker.security

import android.content.Context

/**
 * Persists the user's app-lock preference in [EncryptedSharedPreferences].
 *
 * KEY_LOCK_ENABLED — true when the user has turned on biometric/PIN lock.
 * The value is encrypted at rest; tampering with it does not bypass the lock
 * because the UI gate is enforced in [MainActivity].
 */
object AppLockPrefs {

    private const val PREFS_FILE   = "app_lock"
    private const val KEY_ENABLED  = "lock_enabled"

    fun isEnabled(context: Context): Boolean =
        EncryptedPrefs.get(context, PREFS_FILE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        EncryptedPrefs.get(context, PREFS_FILE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }
}
