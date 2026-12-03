package com.expensetracker.ui.util

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TxnType

/** User-facing labels. Pure — unit-tested in LabelsTest. */
object Labels {

    fun type(t: TxnType): String = when (t) {
        TxnType.EXPENSE         -> "Expense"
        TxnType.INCOME          -> "Income"
        TxnType.TRANSFER        -> "Transfer"
        TxnType.CC_BILL_PAYMENT -> "Card bill payment"
        TxnType.REFUND          -> "Refund"
        TxnType.INVESTMENT      -> "Investment"
    }

    fun method(m: PaymentMethod): String = when (m) {
        PaymentMethod.UPI         -> "UPI"
        PaymentMethod.CREDIT_CARD -> "Credit card"
        PaymentMethod.DEBIT_CARD  -> "Debit card"
        PaymentMethod.NET_BANKING -> "Net banking"
        PaymentMethod.AUTO_DEBIT  -> "Auto-debit"
        PaymentMethod.WALLET      -> "Wallet"
        PaymentMethod.CASH        -> "Cash"
        PaymentMethod.UNKNOWN     -> "Unknown"
    }

    /** The "Why this category?" line. */
    fun categoryReason(by: CategorizedBy, confidence: Float, hasCategory: Boolean, needsReview: Boolean): String =
        when (by) {
            CategorizedBy.USER_RULE   -> "Your rule"
            CategorizedBy.DICTIONARY  -> "Dictionary"
            CategorizedBy.MODEL       -> "AI · ${(confidence * 100).toInt()}%"
            CategorizedBy.USER_MANUAL -> "You chose this"
            CategorizedBy.NONE        -> when {
                !hasCategory && confidence > 0f -> "AI unsure (${(confidence * 100).toInt()}%) — needs review"
                !hasCategory || needsReview     -> "Not sure yet — needs review"
                else                            -> "Set before categories were tracked"
            }
        }

    /** "food, Trip ,food," → "food,Trip" (trimmed, de-duplicated case-insensitively); blank → null. */
    fun normalizeTags(raw: String?): String? =
        raw.orEmpty().split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .joinToString(",")
            .ifEmpty { null }

    /** Stored tags → "food, trip" for the text field. */
    fun displayTags(stored: String?): String = stored.orEmpty().split(',').filter { it.isNotBlank() }.joinToString(", ")
}
