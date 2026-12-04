package com.expensetracker

import android.app.Application
import com.expensetracker.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ExpenseApp : Application() {

    /** Manual DI container — access via `(application as ExpenseApp).container` in ViewModels. */
    lateinit var container: AppContainer
        private set

    /**
     * Application-scoped coroutine scope for fire-and-forget work
     * (seed, SMS backfill) that should outlive any single screen.
     * SupervisorJob ensures one failing child doesn't cancel the rest.
     */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        AppLog.init(BuildConfig.DEBUG)
        com.expensetracker.data.cycle.MonthCycle.init(this)
        com.expensetracker.ui.settings.DisplayPrefs.init(this)

        container = AppContainer(this)

        // Seed categories + rules on first launch (no-op if already seeded).
        appScope.launch(Dispatchers.IO) {
            container.seedIfEmpty()
        }
    }
}
