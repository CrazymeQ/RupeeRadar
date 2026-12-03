package com.expensetracker.parser

/**
 * Extracts the last 4 digits of the card / account number from SMS text.
 *
 * Matches patterns like:
 *   A/C **4321, a/c XX4321, Acct XX4567, Acc XX701 (ICICI), account XXXXXX1234,
 *   card ending 4321, card **4321
 *
 * No Android imports — pure JVM, unit-testable.
 */
object AccountTailExtractor {

    /**
     * After an account/card keyword, allow 0–8 characters of masking
     * (stars, X, spaces, slashes) before the last 4 digits.
     */
    private val TAIL_REGEX = Regex(
        """(?i)(?:A/C|a\/c|acct|account|\bacc\b|card)[\s*X_#-]{0,8}?(\d{4})\b"""
    )

    /** ICICI masks savings accounts to 3 digits: "Acct XX701". Only after an X / * mask. */
    private val SHORT_TAIL_REGEX = Regex(
        """(?i)(?:A/C|a\/c|acct|account|\bacc\b|card)\s*[X*]{2,}(\d{3})\b"""
    )

    fun extract(body: String): String? =
        TAIL_REGEX.find(body)?.groupValues?.get(1)
            ?: SHORT_TAIL_REGEX.find(body)?.groupValues?.get(1)
}
