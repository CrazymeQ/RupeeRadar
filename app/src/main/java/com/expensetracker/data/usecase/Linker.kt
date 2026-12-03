package com.expensetracker.data.usecase

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.parser.AccountTailExtractor
import com.expensetracker.parser.RefNoExtractor
import com.expensetracker.parser.StatementParser
import com.expensetracker.data.repo.CardRepository

/**
 * Database side of Phase 3 linking: loads rows, runs [LinkPass], writes the
 * changes. [afterInsert] runs for each live message; [runAll] runs once on
 * upgrade (history pass) and after every SMS history scan. Never modifies a
 * row with `isUserEdited = true` (enforced in [LinkPass]).
 */
class Linker(
    private val context: Context,
    private val txRepo: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val merchantRepository: MerchantRepository,
    private val cardRepository: CardRepository
) {
    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Links a newly inserted row against its neighbours (±60 days). */
    suspend fun afterInsert(id: Long) {
        val tx = txRepo.getById(id) ?: return
        val rows = txRepo.inWindow(tx.occurredAt - LinkRules.REFUND_WINDOW, tx.occurredAt + LinkRules.REFUND_WINDOW)
        val pass = newPass(rows)
        pass.process(id)
        write(pass)
    }

    /** One-time upgrade: repair accounts and reference numbers, then link everything. */
    suspend fun runHistoryOnce() {
        if (prefs.getInt(KEY_DONE, 0) >= VERSION) return
        convertStatementRows()
        repairAccounts()
        backfillRefNos()
        runAll()
        prefs.edit().putInt(KEY_DONE, VERSION).apply()
    }

    /** Detects + links every row. Idempotent. Returns rows changed. */
    suspend fun runAll(): Int {
        val pass = newPass(txRepo.getAllTopLevel())
        pass.processAll()
        write(pass)
        AppLog.d(TAG, "Link pass changed ${pass.changed.size} rows")
        return pass.changed.size
    }

    /**
     * v1 stored "null" tails and missed ICICI's 3-digit "XX701"; re-extract the
     * account from the message for captured, non-edited rows without one.
     */
    private suspend fun repairAccounts() {
        var fixed = 0
        for (tx in txRepo.getCapturedWithoutAccount()) {
            val tail = AccountTailExtractor.extract(tx.rawBody) ?: continue
            val id = accountRepository.resolve(tx.rawSender, tail, tx.rawBody) ?: continue
            txRepo.setAccount(tx.id, tail, id); fixed++
        }
        AppLog.d(TAG, "Account repair: $fixed rows")
    }

    /** Statement SMS stored as spending by older versions → card statements. */
    private suspend fun convertStatementRows() {
        var n = 0
        for (tx in txRepo.getAllTopLevel()) {
            if (tx.isUserEdited || (tx.rawSource != "SMS" && tx.rawSource != "NOTIFICATION")) continue
            val s = StatementParser.parse(tx.rawBody) ?: continue
            cardRepository.saveStatement(tx.rawSource, tx.rawSender, tx.rawBody, tx.occurredAt, s)
            txRepo.deleteById(tx.id); n++
        }
        AppLog.d(TAG, "Statement rows converted: $n")
    }

    private suspend fun backfillRefNos() {
        var n = 0
        for (tx in txRepo.getCapturedWithoutRefNo()) {
            RefNoExtractor.extract(tx.rawBody)?.let { txRepo.setRefNo(tx.id, it); n++ }
        }
        AppLog.d(TAG, "Ref no backfill: $n rows")
    }

    private suspend fun newPass(rows: List<com.expensetracker.data.db.TransactionEntity>): LinkPass {
        val owned = accountRepository.owned()
        // Only credits with a merchant key need the person-to-person check.
        val p2p = rows.filter { it.direction == com.expensetracker.data.db.Direction.CREDIT && it.merchantKey != null }
            .filter { merchantRepository.normalize(it.merchant, it.rawBody).isP2p }
            .map { it.id }.toSet()
        return LinkPass(rows, owned.map { it.id }.toSet(), owned.map { it.last4 }) { it.id in p2p }
    }

    private suspend fun write(pass: LinkPass) {
        val changed = pass.changed
        if (changed.isNotEmpty()) txRepo.updateAll(changed)
    }

    companion object {
        private const val TAG = "Linker"
        private const val PREFS = "linker"
        private const val KEY_DONE = "history_version"
        /** 2 — re-run account repair after "Acc XX701" (ICICI) became readable (Phase 5). */
        private const val VERSION = 2
    }
}
