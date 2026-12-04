package com.expensetracker.data.insights

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.expensetracker.MainActivity
import com.expensetracker.R
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.recurring.ReminderNotifier
import com.expensetracker.widget.WidgetFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Monthly report card (spec Phase 6): once per cycle, in its first 3 days.
 * On by default; needs notification permission (Android 13+), otherwise silent.
 * On first run it only records the current cycle, so installing mid-month sends nothing.
 */
class ReportCardSender(private val context: Context, private val insights: InsightService) {
    private val prefs = context.getSharedPreferences("report_card", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) { prefs.edit().putBoolean("enabled", v).apply() }

    suspend fun sendIfDue(now: Long = System.currentTimeMillis()) {
        val cycle = MonthCycle.current(now)
        val sentFor = prefs.getLong("sent_for", 0L)
        if (sentFor == 0L) { prefs.edit().putLong("sent_for", cycle.start).apply(); return }
        if (sentFor >= cycle.start || cycle.dayIndex(now) > 3) return
        prefs.edit().putLong("sent_for", cycle.start).apply()
        if (!enabled || !ReminderNotifier.canNotify(context)) return

        val prevStart = MonthCycle.current(cycle.start - 1).start
        val label = SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date(prevStart + 15L * 86_400_000))
        val input = insights.lastCycleReport(now, label)
        if (input.spentPaise <= 0 && input.incomePaise <= 0) return
        show(ReportCard.title(input, WidgetFormat::rupees), ReportCard.text(input, WidgetFormat::rupees))
    }

    private fun show(title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 26) context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Monthly report card", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Your month in one line, when a new month starts" })
        val open = PendingIntent.getActivity(context, 7,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build()
        try { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) } catch (_: SecurityException) { }
    }

    companion object {
        private const val CHANNEL = "monthly_report"
        private const val NOTIFICATION_ID = 7_001
    }
}
