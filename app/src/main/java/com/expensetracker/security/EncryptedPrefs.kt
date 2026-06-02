package com.expensetracker.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.expensetracker.AppLog

/**
 * Factory for AES-256-GCM encrypted SharedPreferences backed by an
 * Android Keystore key.
 *
 * Each named preferences file gets its own `EncryptedSharedPreferences`
 * instance. Key/value content is encrypted before being written to disk;
 * decrypted transparently on read.
 *
 * Callers should cache the returned instance — creating it is cheap but
 * not free (Keystore I/O on first call).
 */
object EncryptedPrefs {

    private const val TAG = "EncryptedPrefs"

    /**
     * Returns an [EncryptedSharedPreferences] for the given [fileName].
     *
     * Falls back to plain [SharedPreferences] if EncryptedSharedPreferences
     * fails to initialise (e.g. Keystore corrupted after factory reset with
     * backup restore) — logs the error so it surfaces in debug builds.
     */
    fun get(context: Context, fileName: String): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                fileName,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            AppLog.e(TAG, "EncryptedSharedPreferences init failed — falling back to plain prefs", e)
            context.getSharedPreferences(fileName + "_plain", Context.MODE_PRIVATE)
        }
    }
}
