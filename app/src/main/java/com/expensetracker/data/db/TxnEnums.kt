package com.expensetracker.data.db

/*
 * Enums stored as TEXT (their `name`) by Room's built-in enum support.
 * Never rename a constant without a migration that rewrites stored values.
 */

/** Money movement relative to the user's account. */
enum class Direction { DEBIT, CREDIT }

/** What the transaction means for stats. Only EXPENSE / INCOME (and linked REFUND) feed SpendView. */
enum class TxnType { EXPENSE, INCOME, TRANSFER, CC_BILL_PAYMENT, REFUND, INVESTMENT }

enum class PaymentMethod { UPI, CREDIT_CARD, DEBIT_CARD, NET_BANKING, AUTO_DEBIT, WALLET, CASH, UNKNOWN }

/**
 * Which stage set [TransactionEntity.categoryId].
 * Rows migrated from schema v1 are NONE: their origin is unknown.
 */
enum class CategorizedBy { USER_RULE, DICTIONARY, MODEL, USER_MANUAL, NONE }

enum class TxnStatus { POSTED, FAILED, REVERSED }

enum class AccountKind { SAVINGS, CREDIT_CARD, WALLET, CASH }

enum class RuleMatchType { EXACT, CONTAINS }

enum class RecurringStatus { DETECTED, CONFIRMED, DISMISSED }

/** What a recurring item is; SIP / INVESTMENT count as investments, not bills. */
enum class RecurringKind { SIP, EMI, BILL, SUBSCRIPTION, RENT, OTHER }

/** Values of [TransactionEntity.rawSource]. */
object TxnSource {
    const val SMS          = "SMS"
    const val NOTIFICATION = "NOTIFICATION"
    const val MANUAL       = "MANUAL"
    const val IMPORT       = "IMPORT"
}
