package com.expensetracker.parser

import com.expensetracker.data.db.TransactionEntity

/**
 * Intermediate parse result — produced by [TransactionParser], consumed by
 * the rule engine (Step 5) which fills in [categoryId] before DB insertion.
 *
 * No Android imports: this class is exercised by plain JVM unit tests.
 */
data class TransactionCandidate(

    /** "SMS" | "NOTIFICATION" | "MANUAL" */
    val rawSource: String,

    val rawSender: String?,

    /** Original text — never logged in release builds. */
    val rawBody: String,

    /** Positive = debit/expense. Negative = credit/income. */
    val amount: Double,

    val currency: String = "INR",

    /** Epoch millis — from body if parsed, else from receive time. */
    val occurredAt: Long,

    val merchant: String?,

    /** Last 4 digits of card/account, or null. */
    val accountTail: String?,

    /**
     * Parser confidence before rule matching [0..1]:
     *   1.0  − 0.3 (no merchant) − 0.1 (date not in body)
     * The rule engine may further lower this to 0.3 if no rule matches.
     */
    val confidence: Float,

    /** true when confidence < 0.6 (pre-rule) or rule engine found no match. */
    val needsReview: Boolean,

    /** false for credits, refunds, salary. */
    val isExpense: Boolean,

    /** sha256(amount|minuteBucket|accountTail|merchant) — dedup key. */
    val hash: String
)

/** Map to a Room entity; [categoryId] is filled in by the rule engine. */
fun TransactionCandidate.toEntity(categoryId: Long? = null): TransactionEntity =
    TransactionEntity(
        rawSource   = rawSource,
        rawSender   = rawSender,
        rawBody     = rawBody,
        amount      = amount,
        currency    = currency,
        occurredAt  = occurredAt,
        merchant    = merchant,
        accountTail = accountTail,
        categoryId  = categoryId,
        confidence  = confidence,
        needsReview = needsReview,
        isExpense   = isExpense,
        hash        = hash
    )
