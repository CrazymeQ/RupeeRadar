package com.expensetracker.capture

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.expensetracker.AppLog
import com.expensetracker.ExpenseApp

/**
 * WorkManager [CoroutineWorker] that runs [SmsBackfill] exactly once on
 * first launch (enqueued with [ExistingWorkPolicy.KEEP] from [AppContainer]).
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
        private const val TAG = "SmsBackfillWorker"
    }

    override suspend fun doWork(): Result {
        AppLog.d(TAG, "Worker started")
        return try {
            val container = (applicationContext as ExpenseApp).container
            val backfill  = SmsBackfill(
                context              = applicationContext,
                pipeline             = container.ingestionPipeline,
                learnCategoryUseCase = container.learnCategoryUseCase
            )
            val result = backfill.run()
            AppLog.d(TAG, "Worker finished: $result")
            Result.success()
        } catch (e: Exception) {
            AppLog.e(TAG, "Worker failed", e)
            Result.failure()
        }
    }
}
