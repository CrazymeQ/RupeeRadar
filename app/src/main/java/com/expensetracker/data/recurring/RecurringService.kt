package com.expensetracker.data.recurring

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.repo.CardRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.Linker
import com.expensetracker.ui.cards.cardName

/**
 * Database side of Phase 4: detection (weekly), the one-time SIP upgrade, and
 * the list of reminders due today. The rules themselves are pure
 * ([RecurringDetector], [RecurringSchedule], [TrendReminders], [SipReclassify]).
 */
class RecurringService(
    private val context: Context,
    private val txRepo: TransactionRepository,
    private val repo: RecurringRepository,
    private val merchantRepository: MerchantRepository,
    private val cardRepository: CardRepository,
    private val linker: Linker,
    private val prefsName: String = PREFS
) {
    private val prefs get() = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    var remindersEnabled: Boolean
        get() = prefs.getBoolean(KEY_REMINDERS, false)
        set(v) { prefs.edit().putBoolean(KEY_REMINDERS, v).apply() }

    /**
     * Once per install: re-detect types (SIP mandates → INVESTMENT for
     * non-edited rows), then the user-approved reclassification of edited SIP
     * rows ([SipReclassify]), then a first detection run.
     */
    suspend fun upgradeOnce() {
        if (prefs.getInt(KEY_UPGRADE, 0) >= UPGRADE_VERSION) return
        linker.runAll()
        val changed = SipReclassify.changes(txRepo.getAllTopLevel())
        if (changed.isNotEmpty()) txRepo.updateAll(changed)
        AppLog.d(TAG, "SIP reclassify (user-edited): ${changed.size} rows")
        detect()
        prefs.edit().putInt(KEY_UPGRADE, UPGRADE_VERSION).apply()
    }

    /** Weekly (worker + app start); also right away when the detector's rules changed. */
    suspend fun detectIfDue(now: Long = System.currentTimeMillis()) {
        val fresh = now - prefs.getLong(KEY_DETECTED_AT, 0) < 6 * MonthMath.DAY
        if (fresh && prefs.getInt(KEY_DETECTOR_VERSION, 0) == DETECTOR_VERSION) return
        detect(now)
    }

    /**
     * Refreshes suggestions: adds new ones, drops open suggestions that no
     * longer qualify (e.g. a stopped payment). Confirmed / dismissed items are
     * never touched. Returns how many new suggestions were added.
     */
    suspend fun detect(now: Long = System.currentTimeMillis()): Int {
        val rows = txRepo.inWindow(now - LOOKBACK_DAYS * MonthMath.DAY, now)
        val p2p = rows.mapNotNull { r -> r.merchantKey?.let { it to r } }.distinctBy { it.first }
            .filter { (_, r) -> merchantRepository.normalize(r.merchant, r.rawBody).isP2p }.map { it.first }.toSet()
        val (open, decided) = repo.getAll().partition { it.status == RecurringStatus.DETECTED }
        val found = RecurringDetector.detect(rows, decided, now) { it in p2p }
        open.filter { o -> found.none { RecurringDetector.covers(o, it) } }.forEach { repo.deleteIfUnused(it.id) }
        val added = found.filter { f -> open.none { RecurringDetector.covers(it, f) } }
        repo.insertAll(added.map { it.toEntity(now) })
        prefs.edit().putLong(KEY_DETECTED_AT, now).putInt(KEY_DETECTOR_VERSION, DETECTOR_VERSION).apply()
        AppLog.d(TAG, "Recurring detection: ${found.size} current, ${added.size} new")
        return added.size
    }

    /** Recent rows the schedule needs: ~2 months back plus anything dated ahead. */
    suspend fun recentRows(now: Long): List<TransactionEntity> =
        txRepo.inWindow(now - 70 * MonthMath.DAY, now + MonthMath.DAY)

    suspend fun commitments(now: Long): List<RecurringSchedule.Commitment> =
        RecurringSchedule.commitments(repo.getAll(), cardRepository.cards(), cardRepository.allStatements(),
            recentRows(now), now) { cardName(it) }

    data class Reminder(val id: String, val title: String, val text: String)

    /**
     * Reminders to send now (3 days ahead): confirmed items and card dues once
     * per due date, trend nudges once per merchant per month. Marks them sent.
     */
    suspend fun takeDueReminders(now: Long = System.currentTimeMillis()): List<Reminder> {
        val out = mutableListOf<Reminder>()
        val items = repo.getAll().associateBy { it.id }
        for (c in RecurringSchedule.dueSoon(commitments(now))) {
            val item = c.recurringId?.let(items::get)
            val already = if (item != null) item.lastRemindedFor == c.dueDate else prefs.getLong("sent_${c.key}", 0) == c.dueDate
            if (already) continue
            if (item != null) repo.setLastReminded(item.id, c.dueDate) else prefs.edit().putLong("sent_${c.key}", c.dueDate).apply()
            out += Reminder(c.key, "${c.label} due ${whenText(c.daysUntilDue)}", "₹" + com.expensetracker.money.Money.toPlainRupees(c.amountPaise) +
                if (c.isInvestment) " SIP" else "")
        }
        val sent = prefs.getStringSet(KEY_TREND_SENT, emptySet())!!
        val nudges = TrendReminders.dueForReminder(TrendReminders.candidates(recentRows(now), repo.getAll(), now), now)
            .filter { it.id !in sent }
        if (nudges.isNotEmpty()) prefs.edit().putStringSet(KEY_TREND_SENT, (sent + nudges.map { it.id }).toList().takeLast(200).toSet()).apply()
        nudges.forEach {
            out += Reminder("t:${it.id}", "${it.label} — paid around this date last month",
                "Last month: ₹${com.expensetracker.money.Money.toPlainRupees(it.amountPaise)}. Not paid yet this month.")
        }
        return out
    }

    // ── Edits from the UI ────────────────────────────────────────────────────

    suspend fun confirm(id: Long) = repo.confirm(id)
    suspend fun dismiss(id: Long) = repo.dismiss(id)
    suspend fun save(item: RecurringEntity): Long =
        if (item.id == 0L) repo.insert(item.copy(status = RecurringStatus.CONFIRMED, createdAt = System.currentTimeMillis()))
        else { repo.update(item.copy(status = RecurringStatus.CONFIRMED)); item.id }

    private fun whenText(days: Int) = when (days) { 0 -> "today"; 1 -> "tomorrow"; else -> "in $days days" }

    companion object {
        private const val TAG = "RecurringService"
        const val PREFS = "recurring"
        private const val KEY_REMINDERS = "reminders_enabled"
        private const val KEY_UPGRADE = "upgrade_version"
        private const val UPGRADE_VERSION = 1
        private const val KEY_DETECTED_AT = "detected_at"
        private const val KEY_DETECTOR_VERSION = "detector_version"
        /** Bump when [RecurringDetector]'s rules change, so suggestions refresh on the next start. */
        private const val DETECTOR_VERSION = 3
        private const val KEY_TREND_SENT = "trend_sent"
        private const val LOOKBACK_DAYS = 130L
    }
}
