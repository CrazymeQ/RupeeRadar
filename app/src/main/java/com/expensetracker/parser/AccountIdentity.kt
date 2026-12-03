package com.expensetracker.parser

import com.expensetracker.data.db.AccountKind

/**
 * Derives which account a message belongs to. Shared by live capture and the
 * v1→v2 migration so both resolve the same (institution, last4, kind).
 *
 * Pure Kotlin — unit-tested in `AccountIdentityTest`.
 */
object AccountIdentity {

    /** Indian SMS headers: 2-letter operator/circle prefix + "-" + sender code, e.g. "JD-HDFCBK". */
    private val SMS_HEADER = Regex("""^[A-Za-z]{2}-([A-Za-z0-9]{3,})(?:-[A-Za-z])?$""")

    private val CREDIT_CARD = Regex("""(?i)\bcredit\s*card\b|\bcc\s*(?:xx|\*\*|ending)""")
    private val WALLET      = Regex("""(?i)\bwallet\b""")

    /**
     * Normalised institution code: "JD-HDFCBK" → "HDFCBK", "VM-SBIUPI-S" → "SBIUPI",
     * "HDFCBK" → "HDFCBK", package names kept as-is, null/blank → "UNKNOWN".
     */
    fun institution(sender: String?): String {
        val s = sender?.trim().orEmpty()
        if (s.isEmpty()) return UNKNOWN
        SMS_HEADER.matchEntire(s)?.let { return it.groupValues[1].uppercase() }
        return if (s.contains('.')) s else s.uppercase()
    }

    /** Best guess at the account kind from the message body. */
    fun kind(body: String): AccountKind = when {
        CREDIT_CARD.containsMatchIn(body) -> AccountKind.CREDIT_CARD
        WALLET.containsMatchIn(body)      -> AccountKind.WALLET
        else                              -> AccountKind.SAVINGS
    }

    const val UNKNOWN = "UNKNOWN"
}
