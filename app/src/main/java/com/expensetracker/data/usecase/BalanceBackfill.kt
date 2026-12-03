package com.expensetracker.data.usecase

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.db.AccountKind
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.parser.BalanceExtractor

/** One-time (Phase 5): the latest balance quoted in stored SMS becomes each bank account's balance. */
class BalanceBackfill(
    private val context: Context,
    private val txRepo: TransactionRepository,
    private val accountRepository: AccountRepository
) {
    suspend fun runOnce() {
        val prefs = context.getSharedPreferences("balance_backfill", Context.MODE_PRIVATE)
        if (prefs.getBoolean("done_v1", false)) return
        val banks = accountRepository.getAllSync().filter { it.kind != AccountKind.CREDIT_CARD }.map { it.id }.toSet()
        val latest = txRepo.getAllTopLevel()
            .filter { it.accountId in banks && (it.rawSource == "SMS" || it.rawSource == "NOTIFICATION") }
            .mapNotNull { t -> BalanceExtractor.extract(t.rawBody)?.let { Triple(t.accountId!!, it, t.occurredAt) } }
            .groupBy { it.first }.mapValues { (_, v) -> v.maxBy { it.third } }
        latest.values.forEach { (id, paise, at) -> accountRepository.recordBalance(id, paise, at) }
        AppLog.d("BalanceBackfill", "Balances set for ${latest.size} accounts")
        prefs.edit().putBoolean("done_v1", true).apply()
    }
}
