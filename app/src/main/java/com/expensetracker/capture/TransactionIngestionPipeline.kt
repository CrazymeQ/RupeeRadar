package com.expensetracker.capture

import com.expensetracker.AppLog
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.RuleRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.parser.ParseResult
import com.expensetracker.parser.RuleEngine
import com.expensetracker.parser.TransactionParser
import com.expensetracker.parser.direction
import com.expensetracker.parser.toEntity
import com.expensetracker.sms.ExpenseCategorizer

/**
 * Single entry-point for turning raw text into a stored transaction.
 *
 * Pipeline:
 *  1. [TransactionParser]      — filter → amount → direction → merchant →
 *                                tail → timestamp → hash → confidence
 *  2. User-taught [RuleEngine] — user-confirmed patterns always win (priority 100)
 *  3. [ExpenseCategorizer]     — 3-stage offline categoriser:
 *                                  Stage 2: MerchantDictionary (CSV, ~280 entries)
 *                                  Stage 3: ML classifier (TF-IDF + LogReg)
 *  4. Confidence / review flag — low ML confidence or no category → needsReview
 *  5. Fuzzy dedup              — reject SMS/notification pair for one payment (±5 min)
 *  6. DB insert                — deduplicated via UNIQUE hash index
 *
 * Used by [SmsReceiver], [ExpenseNotificationListener], and [SmsBackfillWorker].
 */
class TransactionIngestionPipeline(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val ruleRepository: RuleRepository,
    private val expenseCategorizer: ExpenseCategorizer
) {

    companion object {
        private const val TAG = "IngestionPipeline"
    }

    private val parser = TransactionParser()
    private val engine = RuleEngine()

    suspend fun ingest(
        body: String,
        sender: String?,
        timestamp: Long,
        source: String
    ): IngestResult {

        // ── Step 1: Parse ─────────────────────────────────────────────────────
        val parseResult = parser.parse(body, sender, timestamp, source)
        if (parseResult is ParseResult.Rejected) {
            AppLog.d(TAG, "[$source] Rejected: ${parseResult.reason}")
            return IngestResult.Rejected(parseResult.reason)
        }
        val candidate = (parseResult as ParseResult.Success).candidate

        // ── Step 2: User-taught rules (priority 100 — always override ML) ────
        val userRules = ruleRepository.getUserTaughtSync()
        val userMatch = engine.apply(userRules, candidate)

        val categoryId: Long?
        val categorizedBy: CategorizedBy
        val finalNeedsReview: Boolean

        if (userMatch != null) {
            // User has previously confirmed this pattern — accept without review
            categoryId       = userMatch.categoryId
            categorizedBy    = CategorizedBy.USER_RULE
            finalNeedsReview = false
            AppLog.d(TAG, "User rule matched: category=$categoryId pattern='${userMatch.rule.pattern}'")
        } else {
            // ── Step 3: 3-stage categorizer ───────────────────────────────────
            val result = expenseCategorizer.categorize(candidate)
            categoryId       = result.categoryId
            categorizedBy    = result.by
            finalNeedsReview = !result.isConfident || result.categoryId == null
            AppLog.d(TAG, "Categorizer: id=$categoryId confident=${result.isConfident}")
        }

        // ── Step 4: Fuzzy near-duplicate check ────────────────────────────────
        if (transactionRepository.hasFuzzyDuplicate(
                amountPaise = candidate.amountPaise,
                occurredAt  = candidate.occurredAt,
                direction   = candidate.direction,
                accountTail = candidate.accountTail,
                source      = candidate.rawSource,
                sender      = candidate.rawSender
            )
        ) {
            AppLog.d(TAG, "Fuzzy duplicate dropped (±5 min, same amount/account, other source)")
            return IngestResult.Duplicate
        }

        // ── Step 5: Resolve account, insert ───────────────────────────────────
        val accountId = accountRepository.resolve(candidate.rawSender, candidate.accountTail, candidate.rawBody)
        val entity = candidate.toEntity(categoryId, categorizedBy, accountId).copy(
            confidence  = if (finalNeedsReview) 0.3f else candidate.confidence,
            needsReview = finalNeedsReview
        )
        val id = transactionRepository.insert(entity)

        return if (id > 0) {
            AppLog.d(TAG, "Inserted id=$id amountPaise=${candidate.amountPaise} merchant=${candidate.merchant}")
            IngestResult.Inserted(id)
        } else {
            AppLog.d(TAG, "Duplicate dropped (hash collision)")
            IngestResult.Duplicate
        }
    }
}

// ── Result type ───────────────────────────────────────────────────────────────

sealed class IngestResult {
    data class Inserted(val id: Long) : IngestResult()
    object Duplicate : IngestResult()
    data class Rejected(val reason: String) : IngestResult()
}
