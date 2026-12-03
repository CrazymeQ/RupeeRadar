package com.expensetracker.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.expensetracker.MainActivity

/** "+ Cash" from the widget / Quick Settings tile: opens the app (app lock still applies) on the cash entry screen. */
object CashEntry {
    const val EXTRA_OPEN = "open"
    const val OPEN_ADD_CASH = "add_cash"

    fun intent(context: Context) = Intent(context, MainActivity::class.java)
        .putExtra(EXTRA_OPEN, OPEN_ADD_CASH)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun pendingIntent(context: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
        context, requestCode, intent(context), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
