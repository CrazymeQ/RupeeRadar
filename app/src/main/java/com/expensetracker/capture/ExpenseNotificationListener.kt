package com.expensetracker.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.expensetracker.AppLog
import com.expensetracker.ExpenseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens to notifications from the user-approved package list (§3b) and
 * routes them through [TransactionIngestionPipeline].
 *
 * Android security notes (§9):
 *  - Exported by OS contract; protected by BIND_NOTIFICATION_LISTENER_SERVICE.
 *  - User must explicitly enable this service in
 *    Settings → Apps → Special app access → Notification access.
 *  - We do NOT read WhatsApp/Signal/Telegram notification content unless
 *    the user explicitly adds them to the allow-list (§2 constraint 6).
 */
class ExpenseNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "ExpenseNotifListener"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return

        val allowed = NotificationPackages.loadAllowed(applicationContext)
        if (packageName !in allowed) return

        val extras  = sbn.notification?.extras ?: return
        val title   = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text    = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val body    = listOf(title, bigText ?: text).filter { it.isNotBlank() }.joinToString(" ")

        if (body.isBlank()) return
        CaptureHealthStore.markSeen(applicationContext, "NOTIFICATION")
        AppLog.d(TAG, "Notification from $packageName length=${body.length}")

        serviceScope.launch {
            val pipeline = (applicationContext as ExpenseApp).container.ingestionPipeline
            when (val result = pipeline.ingest(body, packageName, sbn.postTime, "NOTIFICATION")) {
                is IngestResult.Inserted  -> { AppLog.d(TAG, "Inserted tx id=${result.id}"); com.expensetracker.widget.SpendWidgetProvider.refresh(applicationContext) }
                is IngestResult.Duplicate -> AppLog.d(TAG, "Duplicate dropped")
                is IngestResult.Rejected  -> AppLog.d(TAG, "Rejected: ${result.reason}")
            }
        }
    }
}
