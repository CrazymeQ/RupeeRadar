package com.expensetracker.widget

import android.annotation.SuppressLint
import android.os.Build
import android.service.quicksettings.TileService

/** Quick Settings tile "+ Cash" (spec Phase 5). */
class CashTileService : TileService() {
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val go = {
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(CashEntry.pendingIntent(this, 2))
            else @Suppress("DEPRECATION") startActivityAndCollapse(CashEntry.intent(this))
        }
        if (isLocked) unlockAndRun { go() } else go()
    }
}
