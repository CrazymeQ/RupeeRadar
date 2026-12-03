package com.expensetracker.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.expensetracker.AppLog
import com.expensetracker.data.usecase.LearnCategoryUseCase

/**
 * One-time SMS inbox backfill (§3a).
 *
 * Reads up to [MAX_MESSAGES] SMS from the last [LOOKBACK_DAYS] days, runs
 * each one through [TransactionIngestionPipeline] (parse → rule-engine →
 * insert), then calls [LearnCategoryUseCase.reapplyAllMerchantRules] so merchant
 * rules learned while the scan ran also reach the rows it inserted.
 *
 * Requires [Manifest.permission.READ_SMS]. Returns [BackfillResult.skipped]
 * when permission is not granted so the app works in manual-entry mode.
 *
 * The UNIQUE hash index ensures calling [run] multiple times is safe.
 */
class SmsBackfill(
    private val context: Context,
    private val pipeline: TransactionIngestionPipeline,
    private val linker: com.expensetracker.data.usecase.Linker? = null,
    private val learnCategoryUseCase: LearnCategoryUseCase
) {

    companion object {
        private const val TAG = "SmsBackfill"
        private const val LOOKBACK_DAYS  = 365L
        private const val MAX_MESSAGES   = 5_000
        private val SMS_URI  = Uri.parse("content://sms/inbox")
        private val PROJECTION = arrayOf("_id", "address", "body", "date")
    }

    /** [onProgress] gets (messages read, total messages, transactions found) every 50 messages. */
    suspend fun run(onProgress: suspend (Int, Int, Int) -> Unit = { _, _, _ -> }): BackfillResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            AppLog.d(TAG, "READ_SMS not granted — skipping backfill")
            return BackfillResult(skipped = true)
        }

        val cutoff  = System.currentTimeMillis() - LOOKBACK_DAYS * 24 * 3_600_000L
        var scanned = 0
        var inserted = 0
        var duplicates = 0
        var rejected = 0
        var unrecognized = 0

        val cursor = context.contentResolver.query(
            SMS_URI,
            PROJECTION,
            "date > ?",
            arrayOf(cutoff.toString()),
            "date DESC"
        )

        cursor?.use { c ->
            val colAddress = c.getColumnIndex("address")
            val colBody    = c.getColumnIndex("body")
            val colDate    = c.getColumnIndex("date")
            val total      = minOf(c.count, MAX_MESSAGES)
            onProgress(0, total, 0)

            while (c.moveToNext() && scanned < MAX_MESSAGES) {
                scanned++
                val body   = c.getString(colBody)   ?: continue
                val sender = c.getString(colAddress)
                val date   = c.getLong(colDate)

                AppLog.d(TAG, "Scanning SMS #$scanned sender=$sender")

                when (val r = pipeline.ingest(body, sender, date, "SMS", link = false)) {
                    is IngestResult.Inserted  -> inserted++
                    is IngestResult.Duplicate -> duplicates++
                    is IngestResult.Rejected  -> {
                        rejected++
                        if (r.reason == TransactionIngestionPipeline.REASON_UNRECOGNIZED) unrecognized++
                    }
                }
                if (scanned % 50 == 0) onProgress(scanned, total, inserted)
            }
        }

        // After bulk insert, apply all MERCHANT_CONTAINS rules to newly
        // inserted uncategorised rows so the user sees categories immediately.
        val categorised = learnCategoryUseCase.reapplyAllMerchantRules()
        // Link transfers / card payments / refunds across the whole history at once.
        linker?.runAll()

        AppLog.d(TAG,
            "Backfill done: scanned=$scanned inserted=$inserted " +
            "duplicates=$duplicates rejected=$rejected categorised=$categorised"
        )
        return BackfillResult(
            scanned     = scanned,
            inserted    = inserted,
            duplicates  = duplicates,
            rejected    = rejected,
            categorised = categorised,
            unrecognized = unrecognized
        )
    }

    data class BackfillResult(
        val skipped: Boolean = false,
        val scanned: Int = 0,
        val inserted: Int = 0,
        val duplicates: Int = 0,
        val rejected: Int = 0,
        val categorised: Int = 0,
        val unrecognized: Int = 0
    )
}
