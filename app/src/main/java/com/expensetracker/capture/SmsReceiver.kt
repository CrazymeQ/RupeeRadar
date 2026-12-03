package com.expensetracker.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.expensetracker.AppLog
import com.expensetracker.ExpenseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives new inbound SMS in real-time and routes them through
 * [TransactionIngestionPipeline] (parse → rule-engine → DB insert).
 *
 * Android security notes (§9):
 *  - Exported by OS requirement for SMS_RECEIVED broadcasts.
 *  - Protected by android.permission.BROADCAST_SMS so only the system
 *    telephony stack can invoke it — no third-party spoofing is possible.
 *  - Raw SMS bodies are NEVER logged in release (AppLog no-ops in release).
 *
 * Multi-part SMS: PDUs in the Intent are concatenated before parsing so
 * the full message body is presented to the parser.
 */
class SmsReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SmsReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                handleIntent(context, intent)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handleIntent(context: Context, intent: Intent) {
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val body      = messages.joinToString("") { it.messageBody ?: "" }
        val sender    = messages.first().originatingAddress
        val timestamp = messages.first().timestampMillis

        if (body.isBlank()) return
        CaptureHealthStore.markSeen(context, "SMS")
        AppLog.d(TAG, "Received SMS from sender=$sender length=${body.length}")

        val pipeline = (context.applicationContext as ExpenseApp).container.ingestionPipeline
        when (val result = pipeline.ingest(body, sender, timestamp, "SMS")) {
            is IngestResult.Inserted  -> { AppLog.d(TAG, "Inserted tx id=${result.id}"); com.expensetracker.widget.SpendWidgetProvider.refresh(context) }
            is IngestResult.Duplicate -> AppLog.d(TAG, "Duplicate dropped")
            is IngestResult.Rejected  -> AppLog.d(TAG, "Rejected: ${result.reason}")
        }
    }
}
