package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One financial event captured from SMS, a notification, manual entry or import.
 *
 * Money: [amountPaise] is always POSITIVE; [direction] says which way it moved and
 * [type] says how it counts in stats. Totals must come from [SpendView], never from
 * summing this table directly.
 *
 * [hash] (the spec's sourceHash) has a UNIQUE index; duplicate inserts return -1.
 * Formula: sha256(rupees "500.00" | arrival minute | accountTail | merchant).
 */
@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["hash"], unique = true),
        Index(value = ["occurred_at"]),
        Index(value = ["category_id"]),
        Index(value = ["needs_review"]),
        Index(value = ["merchant_key"]),
        Index(value = ["ref_no"]),
        Index(value = ["account_id"]),
        Index(value = ["type"]),
        Index(value = ["parent_id"]),
        Index(value = ["linked_txn_id"])
    ]
)
data class TransactionEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** [TxnSource]: SMS | NOTIFICATION | MANUAL | IMPORT */
    @ColumnInfo(name = "raw_source")
    val rawSource: String,

    /** Originating address ("JD-HDFCBK") or package name ("net.one97.paytm"). */
    @ColumnInfo(name = "raw_sender")
    val rawSender: String?,

    /** Full original text. Never logged in release builds. */
    @ColumnInfo(name = "raw_body")
    val rawBody: String,

    /** Always positive, in paise. */
    @ColumnInfo(name = "amount_paise")
    val amountPaise: Long,

    val currency: String = "INR",

    /** Epoch millis of the transaction (message arrival time for captured rows). */
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,

    /** Display name of the merchant / counterparty (spec: merchantDisplay). */
    val merchant: String?,

    /** Normalised merchant key (Phase 2 MerchantNormalizer); null until then. */
    @ColumnInfo(name = "merchant_key")
    val merchantKey: String? = null,

    /** Last 4 digits of card or account, e.g. "4321". */
    @ColumnInfo(name = "account_tail")
    val accountTail: String?,

    /** → accounts.id, resolved from sender + [accountTail]. */
    @ColumnInfo(name = "account_id")
    val accountId: Long? = null,

    /** → categories.id. Null = uncategorised. */
    @ColumnInfo(name = "category_id")
    val categoryId: Long?,

    /** Confidence of the categorisation [0..1]. */
    val confidence: Float,

    /** Shown on the review screen. */
    @ColumnInfo(name = "needs_review")
    val needsReview: Boolean,

    val direction: Direction,

    val type: TxnType,

    val method: PaymentMethod = PaymentMethod.UNKNOWN,

    @ColumnInfo(name = "categorized_by")
    val categorizedBy: CategorizedBy = CategorizedBy.NONE,

    /** Bank reference / UPI UTR, when parsed. */
    @ColumnInfo(name = "ref_no")
    val refNo: String? = null,

    /** Dedup key (spec: sourceHash). UNIQUE. */
    val hash: String,

    /** Related transaction (refund → original, CC payment ↔ card credit, transfer pair). */
    @ColumnInfo(name = "linked_txn_id")
    val linkedTxnId: Long? = null,

    /** Split parent. Children are counted in stats instead of the parent. */
    @ColumnInfo(name = "parent_id")
    val parentId: Long? = null,

    @ColumnInfo(name = "recurring_id")
    val recurringId: Long? = null,

    val note: String? = null,

    /** Comma-separated tags. */
    val tags: String? = null,

    @ColumnInfo(name = "exclude_from_stats")
    val excludeFromStats: Boolean = false,

    /** Set when the user edited this row; re-sync and re-categorisation must not overwrite it. */
    @ColumnInfo(name = "is_user_edited")
    val isUserEdited: Boolean = false,

    val status: TxnStatus = TxnStatus.POSTED
)

/** Money left the account. */
val TransactionEntity.isDebit: Boolean get() = direction == Direction.DEBIT

/** Default stats type for a newly captured row (Phase 3 refines CC/transfer/refund). */
fun defaultTypeFor(direction: Direction): TxnType =
    if (direction == Direction.DEBIT) TxnType.EXPENSE else TxnType.INCOME
