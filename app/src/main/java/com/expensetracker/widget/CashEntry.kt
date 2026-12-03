package com.expensetracker.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.expensetracker.MainActivity

/**
 * Opening the app from the widget / Quick Settings tile. The app lock still
 * applies: AppNavHost only acts on the request after unlock.
 * Values of [EXTRA_OPEN]: "add_cash", "add_cash:<categoryId>", "transactions".
 */
object CashEntry {
    const val EXTRA_OPEN = "open"
    const val OPEN_ADD_CASH = "add_cash"
    const val OPEN_TRANSACTIONS = "transactions"

    fun intent(context: Context, open: String = OPEN_ADD_CASH) = Intent(context, MainActivity::class.java)
        .putExtra(EXTRA_OPEN, open)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun pendingIntent(context: Context, requestCode: Int, open: String = OPEN_ADD_CASH): PendingIntent = PendingIntent.getActivity(
        context, requestCode, intent(context, open), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** Category id from "add_cash:<id>", else null. */
    fun categoryOf(open: String?): Long? = open?.removePrefix("$OPEN_ADD_CASH:")?.takeIf { it != open }?.toLongOrNull()
}
