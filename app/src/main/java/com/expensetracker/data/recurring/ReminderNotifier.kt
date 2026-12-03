package com.expensetracker.data.recurring

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.expensetracker.MainActivity
import com.expensetracker.R

/** Posts payment reminders on their own channel. Silently does nothing without permission. */
object ReminderNotifier {
    private const val CHANNEL = "payment_reminders"

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun show(context: Context, reminders: List<RecurringService.Reminder>) {
        if (reminders.isEmpty() || !canNotify(context)) return
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Payment reminders", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Bills, EMIs, SIPs and card dues coming up" })
        }
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val nm = NotificationManagerCompat.from(context)
        reminders.forEach { r ->
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_reminder)
                .setContentTitle(r.title).setContentText(r.text)
                .setContentIntent(open).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try { nm.notify(r.id.hashCode(), n) } catch (_: SecurityException) { }
        }
    }
}
