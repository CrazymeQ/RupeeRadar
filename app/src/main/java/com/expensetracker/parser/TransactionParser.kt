package com.expensetracker.parser

/**
 * Orchestrates the full parsing pipeline described in §6.
 *
 * This class has **no Android imports** so it can be exercised by plain
 * JVM unit tests (`src/test/`), not instrumentation tests.
 *
 * Pipeline:
 *  1. Filter  — reject if no currency + amount token
 *  2. Amount  — extract amount + currency
 *  3. Direction — classify as DEBIT | CREDIT | IRRELEVANT
 *  4. Merchant — multi-heuristic extraction
 *  5. Account tail — last 4 digits
 *  6. Timestamp — parse from body; fall back to receivedAt
 *  7. Hash     — sha256 dedup key
 *  8. Confidence — 1.0 − Δmerchant − Δdate; below 0.6 → needsReview
 *
 * Step 8 (rule categorisation) and the −0.4 for no rule match are applied
 * by the rule engine in Step 5 of the build plan — NOT here.
 *
 * Usage:
 *   val result = TransactionParser().parse(body, sender, receivedAt, "SMS")
 *   when (result) {
 *       is ParseResult.Success  -> // use result.candidate
 *       is ParseResult.Rejected -> // drop silently (log in debug)
 *   }
 */
class TransactionParser {

    private fun startOfDay(epochMs: Long): Long {
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = epochMs
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    companion object {
        /** Regex that detects the presence of any currency token. */
        private val HAS_CURRENCY = Regex("""(?:Rs\.?|INR|₹)""", RegexOption.IGNORE_CASE)

        private const val CONFIDENCE_FULL          = 1.0f
        private const val CONFIDENCE_PENALTY_MERCHANT = 0.3f
        private const val CONFIDENCE_PENALTY_DATE     = 0.1f
        private const val CONFIDENCE_REVIEW_THRESHOLD = 0.6f
    }

    /**
     * @param body       The raw SMS body or notification text.
     * @param sender     Phone number / sender ID / package name, or null.
     * @param receivedAt Epoch millis when the message was received — used as
     *                   timestamp fallback if no date is found in [body].
     * @param source     "SMS" | "NOTIFICATION" | "MANUAL"
     */
    fun parse(
        body: String,
        sender: String?,
        receivedAt: Long,
        source: String = "SMS"
    ): ParseResult {

        // ── Step 1: Filter ────────────────────────────────────────────────────
        if (!HAS_CURRENCY.containsMatchIn(body)) {
            return ParseResult.Rejected("no currency token")
        }

        // ── Step 2: Amount ────────────────────────────────────────────────────
        val amountResult = AmountExtractor.extract(body)
            ?: return ParseResult.Rejected("no parseable amount")

        // ── Step 3: Direction ─────────────────────────────────────────────────
        val direction = DirectionClassifier.classify(body)
        if (direction == DirectionClassifier.Direction.IRRELEVANT) {
            return ParseResult.Rejected("OTP or promotional message")
        }
        val isExpense = direction == DirectionClassifier.Direction.DEBIT

        // ── Step 4: Merchant ──────────────────────────────────────────────────
        val merchant = MerchantExtractor.extract(body)

        // ── Step 5: Account tail ──────────────────────────────────────────────
        val accountTail = AccountTailExtractor.extract(body)

        // ── Step 6: Timestamp ─────────────────────────────────────────────────
        // Display time: use message's receivedAt — accurate, has correct time of day.
        val occurredAt   = receivedAt
        val dateFromBody = TimestampParser.parseStartOfDay(body) != null

        // ── Step 7: Dedup hash ────────────────────────────────────────────────
        // Hash reference: start-of-day from body date (or receivedAt day if not found).
        // This is stable across SMS + notification pairs for the same transaction
        // regardless of the few seconds/minutes between their arrival times.
        val hashRefTime = TimestampParser.parseStartOfDay(body) ?: startOfDay(receivedAt)
        val hash = HashComputer.compute(
            amount      = amountResult.amount,
            occurredAt  = hashRefTime,
            accountTail = accountTail,
            merchant    = merchant
        )

        // ── Step 8: Confidence scoring ────────────────────────────────────────
        var confidence = CONFIDENCE_FULL
        if (merchant == null)  confidence -= CONFIDENCE_PENALTY_MERCHANT
        if (!dateFromBody)     confidence -= CONFIDENCE_PENALTY_DATE
        val needsReview = confidence < CONFIDENCE_REVIEW_THRESHOLD

        return ParseResult.Success(
            TransactionCandidate(
                rawSource   = source,
                rawSender   = sender,
                rawBody     = body,
                amount      = amountResult.amount,
                currency    = amountResult.currency,
                occurredAt  = occurredAt,
                merchant    = merchant,
                accountTail = accountTail,
                confidence  = confidence,
                needsReview = needsReview,
                isExpense   = isExpense,
                hash        = hash
            )
        )
    }
}
