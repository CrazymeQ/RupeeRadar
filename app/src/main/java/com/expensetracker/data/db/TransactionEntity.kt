package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Represents a single financial event captured from SMS, a notification,
 * or manual entry. See §5 of the spec for the full field contract.
 *
 * [hash] has a UNIQUE index; duplicate inserts silently return -1
 * (OnConflictStrategy.IGNORE in the DAO). Hash formula:
 *   sha256( amount | floor(occurredAt / 60_000) | accountTail | merchant )
 * computed in the parser before insertion.
 */
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["hash"], unique = true),
        Index(value = ["occurred_at"]),
        Index(value = ["category_id"]),
        Index(value = ["needs_review"])
    ]
)
data class TransactionEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** "SMS" | "NOTIFICATION" | "MANUAL" */
    @ColumnInfo(name = "raw_source")
    val rawSource: String,

    /** Originating address ("JD-HDFCBK") or package name ("net.one97.paytm") */
    @ColumnInfo(name = "raw_sender")
    val rawSender: String?,

    /**
     * Full original text. Never logged in release builds (§9.7).
     * Kept so we can re-parse if rules change.
     */
    @ColumnInfo(name = "raw_body")
    val rawBody: String,

    /**
     * Positive = debit / expense.
     * Negative = credit / income (salary, refund, cashback).
     */
    val amount: Double,

    val currency: String = "INR",

    /** Epoch millis. Parsed from body text; falls back to receive time. */
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,

    /** Parsed merchant / counterparty name; null if extraction failed. */
    val merchant: String?,

    /** Last 4 digits of card or account, e.g. "4321". */
    @ColumnInfo(name = "account_tail")
    val accountTail: String?,

    /** FK → categories.id. Null = uncategorised. */
    @ColumnInfo(name = "category_id")
    val categoryId: Long?,

    /**
     * Parser confidence [0..1].
     * < 0.6 → [needsReview] = true.
     * Scoring rules in §6: start 1.0, −0.3 no merchant, −0.1 no date, −0.4 no rule.
     */
    val confidence: Float,

    /** Shown on the "Needs your input" review card (§7, §8.2). */
    @ColumnInfo(name = "needs_review")
    val needsReview: Boolean,

    /** false for credits, refunds, salary — keeps budget bars unaffected. */
    @ColumnInfo(name = "is_expense")
    val isExpense: Boolean,

    /**
     * Dedup key.
     * Formula: sha256(amount|minute_bucket|accountTail|merchant)
     * UNIQUE constraint; duplicates are silently dropped on insert.
     */
    val hash: String
)
