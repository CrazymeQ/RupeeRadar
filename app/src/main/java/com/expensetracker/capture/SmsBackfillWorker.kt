package com.expensetracker.capture

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.expensetracker.AppLog
import com.expensetracker.ExpenseApp

/**
 * WorkManager [CoroutineWorker] that runs [SmsBackfill] once. A completed
 * scan is recorded in prefs so later app launches don't re-scan the inbox.
 *
 * Returns [Result.success] even when READ_SMS is not granted — a permission
 * denial is not a retriable error. The onboarding screen re-schedules via
 * [AppContainer.scheduleBackfill] after the user grants permission.
 */
class SmsBackfillWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val WORK_NAME = "sms_backfill_once"
        const val KEY_SCANNED = "scanned"; const val KEY_TOTAL = "total"; const val KEY_FOUND = "found"
        const val KEY_UNRECOGNIZED = "unrecognized"; const val KEY_TOTAL_TX = "total_tx"; const val KEY_ACCOUNTS = "accounts"
        const val KEY_SKIPPED = "skipped"

        private const val PREFS = "sms_backfill"
        // Versioned key: bumping it makes existing installs re-scan once
        // (v365 = after the lookback window grew from 90 to 365 days).
        private const val KEY_DONE = "done_v365"

        fun isDone(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

        private fun markDone(context: Context) =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, true).apply()
        private const val TAG = "SmsBackfillWorker"
    }

    override suspend fun doWork(): Result {
        AppLog.d(TAG, "Worker started")
        return try {
            val container = (applicationContext as ExpenseApp).container
            val backfill  = SmsBackfill(
                context              = applicationContext,
                pipeline             = container.ingestionPipeline,
                linker               = container.linker,
                learnCategoryUseCase = container.learnCategoryUseCase
            )
            val result = backfill.run { scanned, total, found ->
                setProgress(workDataOf(KEY_SCANNED to scanned, KEY_TOTAL to total, KEY_FOUND to found))
            }
            AppLog.d(TAG, "Worker finished: $result")
            // Only a real scan counts; if READ_SMS was missing, try again next launch.
            if (!result.skipped) markDone(applicationContext)
            val tx = container.transactionRepository
            Result.success(workDataOf(
                KEY_SKIPPED to result.skipped, KEY_SCANNED to result.scanned, KEY_FOUND to result.inserted,
                KEY_UNRECOGNIZED to result.unrecognized, KEY_TOTAL_TX to tx.countCaptured(), KEY_ACCOUNTS to tx.countAccountsUsed()
            ))
        } catch (e: Exception) {
            AppLog.e(TAG, "Worker failed", e)
            Result.failure()
        }
    }
}
