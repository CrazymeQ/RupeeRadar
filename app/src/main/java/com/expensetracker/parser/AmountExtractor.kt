package com.expensetracker.parser

/**
 * Extracts the transaction amount from raw SMS / notification text.
 *
 * Handles:
 *  - `Rs.500.00`, `Rs 500`, `Rs.1,200.00`
 *  - `INR 2,500.00`, `INR2500`
 *  - `₹1,23,456.78`  (Indian lakh-crore comma grouping)
 *
 * Balance amounts at the end of the SMS (e.g. "Avl Bal:Rs.12345") are
 * deliberately skipped so we return the transaction amount, not the
 * remaining balance.
 *
 * No Android imports — pure JVM, unit-testable.
 */
object AmountExtractor {

    data class AmountResult(val amount: Double, val currency: String)

    /**
     * Currency prefix pattern — matches Rs, Rs., INR, ₹ (with optional space).
     * Commas are part of Indian number format (1,23,456) — stripped before parse.
     */
    private val AMOUNT_REGEX = Regex(
        """(?:Rs\.?|INR|₹)\s*([\d,]+(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Indicators that precede a *balance* amount — we skip these to avoid
     * returning the available balance instead of the transaction amount.
     */
    private val BALANCE_MARKER = Regex(
        """(?i)(avl|available|avbl|closing|opening|curr)\s*bal""",
        RegexOption.IGNORE_CASE
    )

    fun extract(body: String): AmountResult? {
        val matches = AMOUNT_REGEX.findAll(body).toList()
        if (matches.isEmpty()) return null

        for (match in matches) {
            // Look at the 30 characters before this match for balance indicators.
            val lookBehind = body.substring(maxOf(0, match.range.first - 30), match.range.first)
            if (BALANCE_MARKER.containsMatchIn(lookBehind)) continue

            val raw = match.groupValues[1].replace(",", "")
            val amount = raw.toDoubleOrNull() ?: continue
            if (amount <= 0.0) continue

            return AmountResult(amount = amount, currency = "INR")
        }

        // Fallback: if every match was preceded by a balance marker (unusual),
        // return the first valid amount.
        for (match in matches) {
            val raw = match.groupValues[1].replace(",", "")
            val amount = raw.toDoubleOrNull() ?: continue
            if (amount > 0.0) return AmountResult(amount, "INR")
        }

        return null
    }
}
