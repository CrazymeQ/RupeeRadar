package com.expensetracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.expensetracker.AppLog
import com.expensetracker.MainActivity
import com.expensetracker.R
import com.expensetracker.ui.util.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Home widget (classic RemoteViews, resizable). Taps:
 *  period label → Today / This week / This month · amount or last spend → Transactions ·
 *  "+ Cash" → cash entry · category chip → cash entry with that category · ↻ → refresh.
 */
class SpendWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = async { ids.forEach { render(context, manager, it) } }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        async { render(context, manager, id) }

    override fun onDeleted(context: Context, ids: IntArray) {
        prefs(context).edit().apply { ids.forEach { remove("period_$it") } }.apply()
    }

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        when (intent.action) {
            ACTION_CYCLE -> {
                val p = prefs(context)
                p.edit().putString("period_$id", WidgetFormat.next(period(context, id)).name).apply()
                async { render(context, AppWidgetManager.getInstance(context), id) }
            }
            ACTION_REFRESH -> async { render(context, AppWidgetManager.getInstance(context), id) }
            else -> super.onReceive(context, intent)
        }
    }

    private fun async(block: suspend () -> Unit) {
        val pending = goAsync()
        scope.launch {
            try { block() } catch (e: Exception) { AppLog.e(TAG, "Widget update failed", e) } finally { pending.finish() }
        }
    }

    companion object {
        private const val TAG = "SpendWidget"
        private const val ACTION_CYCLE = "com.expensetracker.widget.CYCLE_PERIOD"
        private const val ACTION_REFRESH = "com.expensetracker.widget.REFRESH"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private fun prefs(c: Context) = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
        private fun period(c: Context, id: Int) = prefs(c).getString("period_$id", null)
            ?.let { n -> WidgetFormat.Period.entries.firstOrNull { it.name == n } } ?: WidgetFormat.Period.TODAY

        /** Call after anything changes totals (capture, manual entry, leaving the app). Cheap with no widget placed. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SpendWidgetProvider::class.java))
            if (ids.isEmpty()) return
            scope.launch { ids.forEach { id -> runCatching { render(context, manager, id) }.onFailure { AppLog.e(TAG, "Widget refresh failed", it) } } }
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val p = period(context, id)
            val d = WidgetData.load(context, p)
            val small = build(context, id, p, d, R.layout.widget_spend)
            val large = build(context, id, p, d, R.layout.widget_spend_large)
            val views = if (Build.VERSION.SDK_INT >= 31) {
                RemoteViews(mapOf(SizeF(150f, 50f) to small, SizeF(200f, 150f) to large))
            } else {
                val h = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                if (h >= 150) large else small
            }
            manager.updateAppWidget(id, views)
        }

        private fun build(context: Context, id: Int, p: WidgetFormat.Period, d: WidgetData, layout: Int) =
            RemoteViews(context.packageName, layout).apply {
                val inr: (Long) -> String = com.expensetracker.ui.settings.DisplayPrefs::headline
                val now = System.currentTimeMillis()
                setTextViewText(R.id.widget_period, p.label)
                setTextViewText(R.id.widget_amount, inr(d.periodPaise))
                setTextViewText(R.id.widget_caption, WidgetFormat.caption(d.safePerDayPaise, d.daysLeft, d.monthPaise, d.budgetPaise, inr, p, d.todayPaise))

                val base = id * 10
                setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, base,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                setOnClickPendingIntent(R.id.widget_period, broadcast(context, id, ACTION_CYCLE, base + 1))
                setOnClickPendingIntent(R.id.widget_amount, CashEntry.pendingIntent(context, base + 2, CashEntry.OPEN_TRANSACTIONS))
                setOnClickPendingIntent(R.id.widget_add_cash, CashEntry.pendingIntent(context, base + 3))
                if (layout != R.layout.widget_spend_large) return@apply

                setOnClickPendingIntent(R.id.widget_refresh, broadcast(context, id, ACTION_REFRESH, base + 4))
                setTextViewText(R.id.widget_updated, FormatUtils.formatTime(now))
                val budget = d.budgetPaise
                if (budget != null) {
                    val pct = WidgetFormat.percentUsed(d.monthPaise, budget)
                    val over = pct > 100
                    setViewVisibility(R.id.widget_progress, if (over) View.GONE else View.VISIBLE)
                    setViewVisibility(R.id.widget_progress_over, if (over) View.VISIBLE else View.GONE)
                    setProgressBar(if (over) R.id.widget_progress_over else R.id.widget_progress, 100, pct.coerceAtMost(100), false)
                } else {
                    setViewVisibility(R.id.widget_progress, View.GONE); setViewVisibility(R.id.widget_progress_over, View.GONE)
                }
                if (d.last != null) {
                    setTextViewText(R.id.widget_last, "Last: ${d.last.merchant} · ${inr(d.last.amountPaise)} · ${WidgetFormat.ago(now, d.last.at)}")
                    setOnClickPendingIntent(R.id.widget_last, CashEntry.pendingIntent(context, base + 5, CashEntry.OPEN_TRANSACTIONS))
                } else setTextViewText(R.id.widget_last, "")
                val chipIds = listOf(R.id.widget_chip_1, R.id.widget_chip_2, R.id.widget_chip_3)
                chipIds.forEachIndexed { i, v ->
                    val chip = d.chips.getOrNull(i)
                    setViewVisibility(v, if (chip == null) View.GONE else View.VISIBLE)
                    if (chip != null) {
                        setTextViewText(v, "+ " + WidgetFormat.chipName(chip.second))
                        // Request codes per widget and chip; the category travels in the "open" extra.
                        setOnClickPendingIntent(v, CashEntry.pendingIntent(context, base + 6 + i, "${CashEntry.OPEN_ADD_CASH}:${chip.first}"))
                    }
                }
            }

        private fun broadcast(context: Context, id: Int, action: String, requestCode: Int) = PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, SpendWidgetProvider::class.java).setAction(action).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
