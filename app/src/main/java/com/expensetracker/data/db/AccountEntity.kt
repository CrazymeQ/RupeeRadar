package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A bank account, card, wallet or cash pocket the user owns.
 * Captured transactions resolve to one by (institution, last4).
 */
@Entity(
    tableName = "accounts",
    indices = [Index(value = ["institution", "last4"], unique = true)]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** Normalised sender code, e.g. "HDFCBK", "SBIUPI", or an app package name. */
    val institution: String,

    /** Last 4 digits; "" for accounts without one (e.g. wallets, cash). */
    val last4: String,

    val kind: AccountKind,

    val nickname: String? = null,

    @ColumnInfo(name = "is_hidden")
    val isHidden: Boolean = false,

    @ColumnInfo(name = "billing_day")
    val billingDay: Int? = null,

    @ColumnInfo(name = "due_day")
    val dueDay: Int? = null,

    @ColumnInfo(name = "credit_limit_paise")
    val creditLimitPaise: Long? = null,

    @ColumnInfo(name = "last_known_balance_paise")
    val lastKnownBalancePaise: Long? = null,

    @ColumnInfo(name = "balance_as_of")
    val balanceAsOf: Long? = null
)
