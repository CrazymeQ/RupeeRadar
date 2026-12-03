package com.expensetracker.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Remembers when live SMS / notifications were last received, and reads permission state. */
object CaptureHealthStore {
    private const val PREFS = "capture_health"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Called by the SMS receiver / notification listener for every live message. */
    fun markSeen(context: Context, source: String) {
        prefs(context).edit().putLong("last_$source", System.currentTimeMillis()).apply()
    }

    fun issues(context: Context, now: Long = System.currentTimeMillis()): List<CaptureHealth.Issue> {
        val p = prefs(context)
        val since = p.getLong("since", 0).takeIf { it > 0 } ?: now.also { p.edit().putLong("since", it).apply() }
        val sms = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
        val notif = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        // Remember that the user uses each source, so turning it off later is flagged.
        if (sms && !p.getBoolean("uses_sms", false)) p.edit().putBoolean("uses_sms", true).apply()
        if (notif && !p.getBoolean("uses_notifications", false)) p.edit().putBoolean("uses_notifications", true).apply()
        return CaptureHealth.issues(
            now, since,
            p.getLong("last_SMS", 0).takeIf { it > 0 }, p.getLong("last_NOTIFICATION", 0).takeIf { it > 0 },
            sms, notif, p.getBoolean("uses_sms", sms), p.getBoolean("uses_notifications", notif)
        )
    }
}
