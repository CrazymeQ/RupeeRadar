package com.expensetracker.capture

import com.expensetracker.data.db.IgnoredMessageDao
import com.expensetracker.data.repo.CardRepository
import com.expensetracker.data.usecase.LinkRules
import com.expensetracker.data.usecase.Linker
import com.expensetracker.parser.HashComputer
import com.expensetracker.parser.StatementParser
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
 *  0. Skip messages the user deleted; store card statement SMS separately
 *  4. Dedup (LinkRules)        — same message text; same refNo; else SMS/notification
 *                                pair within ±2 min with exactly one candidate
 *  5. Account + DB insert      — deduplicated via UNIQUE hash index
 *  6. Linker                   — transfer / card payment / refund / failure links
 *
 * Used by [SmsReceiver], [ExpenseNotificationListener], and [SmsBackfillWorker].
 */
class TransactionIngestionPipeline(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val merchantRepository: MerchantRepository,
    private val expenseCategorizer: ExpenseCategorizer,
    private val linker: Linker,
    private val cardRepository: CardRepository,
    private val ignoredMessageDao: IgnoredMessageDao
) {

    companion object {
        private const val TAG = "IngestionPipeline"
    }

    private val parser = TransactionParser()

    suspend fun ingest(
        body: String,
        sender: String?,
        timestamp: Long,
        source: String,
        /** False during the bulk history scan, which links everything once at the end. */
        link: Boolean = true
    ): IngestResult {

        // ── Step 0: deleted by the user / card statement ─────────────────────
        if (ignoredMessageDao.isIgnored(HashComputer.messageHash(source, sender, body))) {
            return IngestResult.Rejected("deleted by user")
        }
        StatementParser.parse(body)?.let { statement ->
            cardRepository.saveStatement(source, sender, body, timestamp, statement)
            AppLog.d(TAG, "[$source] Card statement stored")
            return IngestResult.Rejected("card statement")
        }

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

        // ── Step 4b: Same payment reported twice (refNo, or SMS + notification) ─
        val nearby = transactionRepository.inWindow(
            candidate.occurredAt - LinkRules.DEDUP_WINDOW, candidate.occurredAt + LinkRules.DEDUP_WINDOW
        ) + (candidate.refNo?.let { transactionRepository.findByRefNo(it) } ?: emptyList())
        val incoming = LinkRules.Incoming(
            candidate.amountPaise, candidate.direction, candidate.occurredAt,
            candidate.accountTail, candidate.rawSource, candidate.refNo
        )
        if (LinkRules.duplicateOf(incoming, nearby.distinctBy { it.id }) != null) {
            AppLog.d(TAG, "Duplicate dropped (same ref no, or SMS/notification pair ±2 min)")
            return IngestResult.Duplicate
        }

        // ── Step 5: Resolve account, insert ───────────────────────────────────
        val accountId = accountRepository.resolve(candidate.rawSender, candidate.accountTail, candidate.rawBody)
        val base = candidate.toEntity(decision.categoryId, decision.by, accountId)
        val entity = base.copy(
            merchant    = merchant.displayName ?: candidate.merchant,
            merchantKey = merchant.key,
            confidence  = decision.confidence,
            needsReview = decision.needsReview || decision.categoryId == null || candidate.currency != "INR",
            type        = decision.type ?: base.type
        )
        val id = transactionRepository.insert(entity)

        return if (id > 0) {
            if (rule != null) merchantRepository.recordHit(rule.id)
            if (link) linker.afterInsert(id)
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
