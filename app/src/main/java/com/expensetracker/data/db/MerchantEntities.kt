package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * User-taught "always categorise this merchant as X" rule, keyed by the
 * normalised merchant key (see MerchantNormalizer). Checked first by the
 * ingestion pipeline. Replaces the v1 `category_rules` user rules.
 */
@Entity(
    tableName = "merchant_rules",
    indices = [Index(value = ["merchant_key"]), Index(value = ["category_id"])]
)
data class MerchantRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "merchant_key")
    val merchantKey: String,

    @ColumnInfo(name = "match_type")
    val matchType: RuleMatchType,

    @ColumnInfo(name = "category_id")
    val categoryId: Long,

    @ColumnInfo(name = "min_amount_paise")
    val minAmountPaise: Long? = null,

    @ColumnInfo(name = "max_amount_paise")
    val maxAmountPaise: Long? = null,

    @ColumnInfo(name = "hit_count")
    val hitCount: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

/** Maps a raw merchant alias ("bundl technologies") to a merchant key ("swiggy"). */
@Entity(tableName = "merchant_aliases")
data class MerchantAliasEntity(
    @PrimaryKey
    val alias: String,

    @ColumnInfo(name = "merchant_key")
    val merchantKey: String
)

/**
 * A recurring monthly payment (subscription, SIP, EMI, rent, bill). DETECTED =
 * suggestion, CONFIRMED = user accepted or added it, DISMISSED = never suggest again.
 * Paid / due status is computed from transactions when shown (RecurringSchedule).
 */
@Entity(
    tableName = "recurring",
    indices = [Index(value = ["merchant_key"])]
)
data class RecurringEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "merchant_key")
    val merchantKey: String,

    val label: String,

    @ColumnInfo(name = "expected_paise")
    val expectedPaise: Long,

    @ColumnInfo(name = "tolerance_pct")
    val tolerancePct: Int = 10,

    @ColumnInfo(name = "day_of_month")
    val dayOfMonth: Int,

    @ColumnInfo(name = "account_id")
    val accountId: Long? = null,

    val status: RecurringStatus = RecurringStatus.DETECTED,

    val kind: RecurringKind = RecurringKind.OTHER,

    /** EMIs: instalments left as of [createdAt]; matched payments since then count down. */
    @ColumnInfo(name = "months_remaining")
    val monthsRemaining: Int? = null,

    /** Due date (start of day) the last reminder was sent for — one reminder per cycle. */
    @ColumnInfo(name = "last_reminded_for")
    val lastRemindedFor: Long? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = 0
)
