package com.expensetracker.ui.onboarding

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.expensetracker.ExpenseApp
import com.expensetracker.security.EncryptedPrefs

/**
 * Tracks whether onboarding has been completed and persists the decision
 * so it is only shown once. Uses plain SharedPreferences (no sensitive data).
 */
class OnboardingViewModel(app: Application) : AndroidViewModel(app) {

    companion object {
        private const val PREFS_NAME = "onboarding"
        private const val KEY_DONE   = "done"
    }

    private val prefs     = EncryptedPrefs.get(app, PREFS_NAME)
    private val container = (app as ExpenseApp).container

    val isOnboardingDone: Boolean
        get() = prefs.getBoolean(KEY_DONE, false)

    fun markOnboardingDone() {
        prefs.edit().putBoolean(KEY_DONE, true).apply()
    }

    /**
     * Re-schedules the SMS backfill with REPLACE policy so it runs even if it
     * already ran once (but was skipped because READ_SMS was not yet granted).
     * Called from the onboarding permission result callback after READ_SMS is granted.
     */
    fun triggerBackfill() {
        container.forceScheduleBackfill()
    }
}
