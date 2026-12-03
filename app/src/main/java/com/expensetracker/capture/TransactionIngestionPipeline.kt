package com.expensetracker.capture

import com.expensetracker.AppLog
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.parser.ParseResult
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
 *  2. MerchantNormalizer       — merchant key, display name, person-to-person flag
 *  3. CategoryDecider          — user merchant rule → alias/dictionary → body
 *                                keywords → ML (≥ 0.6, else Needs review)
 *  4. Fuzzy dedup              — reject SMS/notification pair for one payment (±5 min)
 *  5. Account + DB insert      — deduplicated via UNIQUE hash index
 *
 * Used by [SmsReceiver], [ExpenseNotificationListener], and [SmsBackfillWorker].
 */
class TransactionIngestionPipeline(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val merchantRepository: MerchantRepository,
    private val expenseCategorizer: ExpenseCategorizer
) {

    companion object {
        private const val TAG = "IngestionPipeline"
    }

    private val parser = TransactionParser()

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

        // ── Step 2: Merchant identity ─────────────────────────────────────────
        val merchant = merchantRepository.normalize(candidate.merchant, candidate.rawBody)

        // ── Step 3: User merchant rule → dictionary → model (CategoryDecider) ─
        val rule = merchant.key?.let { merchantRepository.findRule(it) }
        val decision = expenseCategorizer.categorize(candidate, merchant, rule?.categoryId)

        // ── Step 4a: Same message already stored (robust to parser changes) ──
        if (transactionRepository.hasSameMessage(candidate.rawBody, candidate.rawSource, candidate.occurredAt)) {
            AppLog.d(TAG, "Duplicate dropped (same message text already stored)")
            return IngestResult.Duplicate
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
        val base = candidate.toEntity(decision.categoryId, decision.by, accountId)
        val entity = base.copy(
            merchant    = merchant.displayName ?: candidate.merchant,
            merchantKey = merchant.key,
            confidence  = decision.confidence,
            needsReview = decision.needsReview || decision.categoryId == null,
            type        = decision.type ?: base.type
        )
        val id = transactionRepository.insert(entity)

        return if (id > 0) {
            if (rule != null) merchantRepository.recordHit(rule.id)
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
