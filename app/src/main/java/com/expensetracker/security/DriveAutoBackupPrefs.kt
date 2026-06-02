package com.expensetracker.security

import android.content.Context

/**
 * Stores Drive auto-backup preferences in plain SharedPreferences.
 *
 * The folder URI is the persistent SAF tree URI granted by the user via
 * [android.content.Intent.ACTION_OPEN_DOCUMENT_TREE]. It is taken with
 * [android.content.ContentResolver.takePersistableUriPermission] so the
 * app can write to it even after a restart.
 */
object DriveAutoBackupPrefs {

    private const val PREFS   = "drive_auto_backup"
    private const val KEY_URI = "folder_uri"
    private const val KEY_LAST_MS  = "last_backup_ms"
    private const val KEY_LAST_MSG = "last_backup_msg"

    fun setFolderUri(ctx: Context, uri: String?) =
        ctx.prefs().edit().putString(KEY_URI, uri).apply()

    fun getFolderUri(ctx: Context): String? =
        ctx.prefs().getString(KEY_URI, null)

    fun setLastBackup(ctx: Context, epochMs: Long, message: String) {
        ctx.prefs().edit()
            .putLong(KEY_LAST_MS, epochMs)
            .putString(KEY_LAST_MSG, message)
            .apply()
    }

    fun getLastBackupMs(ctx: Context):  Long   = ctx.prefs().getLong(KEY_LAST_MS, 0L)
    fun getLastBackupMsg(ctx: Context): String = ctx.prefs().getString(KEY_LAST_MSG, "") ?: ""

    private fun Context.prefs() =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
