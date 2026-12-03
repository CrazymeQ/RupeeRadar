package com.expensetracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.expensetracker.AppLog
import com.expensetracker.MainActivity
import com.expensetracker.R
import com.expensetracker.ui.util.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home widget (classic RemoteViews): today's spend, safe-to-spend per day, "+ Cash". */
class SpendWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch {
            try { render(context, manager, ids) } catch (e: Exception) { AppLog.e(TAG, "Widget update failed", e) }
            finally { pending.finish() }
        }
    }

    companion object {
        private const val TAG = "SpendWidget"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Call after anything changes totals (new capture, manual entry, app closed). Cheap when no widget is placed. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SpendWidgetProvider::class.java))
            if (ids.isEmpty()) return
            scope.launch { runCatching { render(context, manager, ids) }.onFailure { AppLog.e(TAG, "Widget refresh failed", it) } }
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val d = WidgetData.load(context)
            val views = RemoteViews(context.packageName, R.layout.widget_spend).apply {
                setTextViewText(R.id.widget_today, FormatUtils.formatInr(d.todayPaise))
                if (d.safePerDayPaise != null) {
                    setTextViewText(R.id.widget_second_label, "Safe to spend / day")
                    setTextViewText(R.id.widget_second, FormatUtils.formatInr(d.safePerDayPaise) + " · ${d.daysLeft}d left")
                } else {
                    setTextViewText(R.id.widget_second_label, "This month")
                    setTextViewText(R.id.widget_second, FormatUtils.formatInr(d.monthPaise))
                }
                val open = PendingIntent.getActivity(context, 0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_add_cash, CashEntry.pendingIntent(context, 1))
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
