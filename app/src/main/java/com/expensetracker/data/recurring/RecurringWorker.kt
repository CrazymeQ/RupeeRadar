package com.expensetracker.data.recurring

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.expensetracker.AppLog
import com.expensetracker.ExpenseApp
import java.util.concurrent.TimeUnit

/**
 * Daily (WorkManager, no exact alarms): weekly recurring detection, then —
 * if the user turned reminders on — notifications 3 days before due dates.
 */
class RecurringWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        val service = (applicationContext as ExpenseApp).container.recurringService
        service.detectIfDue()
        (applicationContext as ExpenseApp).container.unrecognizedInbox.cleanup()
        if (service.remindersEnabled) ReminderNotifier.show(applicationContext, service.takeDueReminders())
        (applicationContext as ExpenseApp).container.reportCardSender.sendIfDue()
        Result.success()
    } catch (e: Exception) {
        AppLog.e("RecurringWorker", "failed", e)
        Result.retry()
    }

    companion object {
        private const val WORK_NAME = "recurring_daily"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RecurringWorker>(1, TimeUnit.DAYS).build()
            )
        }
    }
}
