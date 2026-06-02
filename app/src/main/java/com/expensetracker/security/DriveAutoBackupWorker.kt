package com.expensetracker.security

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.*
import com.expensetracker.AppLog
import com.expensetracker.ExpenseApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker that writes a plain-JSON snapshot of all transactions,
 * categories, rules, and budgets to a user-chosen SAF folder.
 *
 * The user picks any folder (including Google Drive, Dropbox, local storage, etc.)
 * once via Settings → "Drive Auto-backup". The chosen URI is persisted with
 * [android.content.ContentResolver.takePersistableUriPermission] so the app can
 * access it across restarts without requiring another picker interaction.
 *
 * The Drive app (or Dropbox, etc.) is responsible for syncing the file to the cloud.
 * No INTERNET permission is required by this app.
 *
 * Backup file written: [BACKUP_FILENAME] in the chosen folder.
 * Any previous file with that name is replaced.
 */
class DriveAutoBackupWorker(
    ctx: Context,
    params: WorkerParameters
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val folderUriStr = DriveAutoBackupPrefs.getFolderUri(context) ?: run {
            AppLog.d(TAG, "No backup folder configured — skipping auto-backup")
            return Result.success()
        }

        return try {
            // Build JSON snapshot using BackupManager's serialiser
            val container = (context as ExpenseApp).container
            val json      = container.backupManager.exportJsonString()

            val folderUri = Uri.parse(folderUriStr)
            val folder    = DocumentFile.fromTreeUri(context, folderUri)
                ?: return retryWithLog("Cannot open folder URI")

            if (!folder.exists() || !folder.canWrite()) {
                return retryWithLog("Folder no longer accessible — please re-select in Settings")
            }

            // Delete previous backup file
            folder.findFile(BACKUP_FILENAME)?.delete()

            // Create new file
            val file = folder.createFile("application/json", BACKUP_FILENAME)
                ?: return retryWithLog("Cannot create $BACKUP_FILENAME in chosen folder")

            context.contentResolver.openOutputStream(file.uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: return retryWithLog("Cannot open output stream for $BACKUP_FILENAME")

            val timestamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                .format(Date())
            DriveAutoBackupPrefs.setLastBackup(context, System.currentTimeMillis(), timestamp)
            AppLog.d(TAG, "Auto-backup complete (${json.length} chars) at $timestamp")
            Result.success()

        } catch (e: Exception) {
            AppLog.e(TAG, "Auto-backup failed", e)
            Result.retry()
        }
    }

    private fun retryWithLog(msg: String): Result {
        AppLog.e(TAG, msg)
        return Result.retry()
    }

    companion object {
        private const val TAG = "DriveAutoBackupWorker"

        /** File name written inside the chosen folder. */
        const val BACKUP_FILENAME = "expense_tracker_backup.json"

        /** Unique name for the periodic work. */
        const val WORK_NAME_PERIODIC = "drive_auto_backup_periodic"

        /** Unique name for the on-demand one-shot work. */
        const val WORK_NAME_NOW = "drive_auto_backup_now"

        /**
         * Schedule a daily periodic backup.
         * Uses [ExistingPeriodicWorkPolicy.KEEP] — calling this multiple times is safe.
         */
        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<DriveAutoBackupWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
            AppLog.d(TAG, "Daily Drive backup scheduled")
        }

        /** Run an immediate backup, replacing any pending run. */
        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<DriveAutoBackupWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME_NOW,
                ExistingWorkPolicy.REPLACE,
                request
            )
            AppLog.d(TAG, "Immediate Drive backup enqueued")
        }

        /** Cancel the periodic backup (called when user removes the folder). */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME_PERIODIC)
            AppLog.d(TAG, "Periodic Drive backup cancelled")
        }
    }
}
