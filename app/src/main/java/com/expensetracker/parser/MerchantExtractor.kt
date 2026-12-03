package com.expensetracker.parser

/**
 * Extracts the merchant / counterparty name from SMS body text.
 *
 * Heuristics are tried in priority order; the first non-null, non-trivial
 * result is returned. All patterns are case-insensitive.
 *
 * Priority order:
 *  1. UPI VPA (`user@bank`) — most specific, username is the merchant
 *  2. `at <MERCHANT>` — most common debit pattern
 *  3. `to <MERCHANT>` — UPI transfer target
 *  4. `towards <MERCHANT>` — EMI/mandate; MUST run before FOR so "towards Groww for Mandate" → "Groww"
 *  5. `for <MERCHANT>` — credit card / subscription
 *  6. Semicolon separator (ICICI format)
 *  7. `Info:` field
 *
 * No Android imports — pure JVM, unit-testable.
 */
object MerchantExtractor {

    // Words that are not real merchant names when extracted in isolation
    private val TRIVIAL = setOf(
        "account", "wallet", "upi", "imps", "neft", "rtgs",
        "transfer", "payment", "transaction", "balance", "avl", "avbl",
        "your", "the", "this", "amount", "mandate", "rs", "inr",
        "debit", "credit", "debited", "credited", "dispute", "null", "na", "info",
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec"
    )

    /** "Rs 68", "Rs. 1,200.00", "INR 50", "₹99" — an amount, never a merchant. */
    private val AMOUNT_LIKE = Regex("""(?i)^(?:rs\.?|inr|₹)\s*[\d,]*(?:\.\d+)?$""")

    // Sentinel suffixes that mark the end of a merchant token within a sentence
    private const val STOPS = """(?=\s+(?:on|via|from|ref|avl|avbl|upi|a/c|acct|rs\b|inr\b|Avbl)|\.|,|;|\s*${'$'})"""

    // ── Pattern 1: UPI VPA ─────────────────────────────────────────────────
    // Matches "uber@ybl", "swiggy@hdfcbank", "netflix@icici"
    // Context clue words before the VPA are optional.
    private val VPA_REGEX = Regex(
        """(?i)(?:VPA\s+|paid to\s+|to VPA\s+|Info:?\s*)?([a-zA-Z][a-zA-Z0-9_.]{1,30})@[a-zA-Z][a-zA-Z0-9]{1,20}"""
    )

    // ── Pattern 2: "at <MERCHANT>" ─────────────────────────────────────────
    private val AT_REGEX = Regex(
        """(?i)\bat\s+([A-Za-z0-9][A-Za-z0-9 &.'_\-]{1,35}?)$STOPS"""
    )

    // ── Pattern 3: "to <MERCHANT>"  (skip "to VPA", "to your") ──────────────
    private val TO_REGEX = Regex(
        """(?i)\bto\s+(?!VPA\s|your\s|the\s|a/c\s|acct\s)([A-Za-z][A-Za-z0-9 &.'_\-]{1,35}?)$STOPS"""
    )

    // ── Pattern 4: "for <MERCHANT>" ────────────────────────────────────────
    private val FOR_REGEX = Regex(
        """(?i)\bfor\s+(?!the\s|your\s|a\s)([A-Za-z][A-Za-z0-9 &.'_.\-]{1,35}?)(?=\s+(?:on|via|purchase|subscription|Ref|Avl)|\.|,|${'$'})"""
    )

    // ── Pattern 5: "; <MERCHANT>" (ICICI semicolon format) ────────────────
    // "debited with INR 399; Netflix India is the merchant"
    // "debited for Rs 20; SURESH PATEL credited. UPI:..."
    private val SEMICOLON_REGEX = Regex(
        """(?i);\s*([A-Za-z][A-Za-z0-9 &.'_\-]{1,35}?)(?:\s+is the merchant\b|\s+on\b|\s+credited\b|\.|${'$'})"""
    )

    // ── Pattern 6: "Info: <TEXT>" ──────────────────────────────────────────
    private val INFO_REGEX = Regex(
        """(?i)Info:?\s*([A-Za-z][A-Za-z0-9 &.'_@\-]{1,40}?)(?:\s+(?:Avl|Avbl|Ref|A/c|Acct)|\.|${'$'})"""
    )

    // ── Pattern 7: "towards <MERCHANT>" ────────────────────────────────────
    // Stop on "for" so "towards Groww for Mandate Created" → "Groww"
    private val TOWARDS_REGEX = Regex(
        """(?i)\btowards\s+([A-Za-z][A-Za-z0-9 &.'_\-]{1,35}?)(?=\s+(?:on|via|from|ref|avl|avbl|upi|a/c|acct|rs\b|inr\b|for\b|Avbl)|\.|,|;|\s*${'$'})"""
    )

    // ─────────────────────────────────────────────────────────────────────────

    fun extract(body: String): String? =
        extractVpa(body)
            ?: extractByRegex(AT_REGEX, body)
            ?: extractByRegex(TO_REGEX, body)
            ?: extractByRegex(TOWARDS_REGEX, body)   // before FOR: "towards Groww for Mandate" → "Groww"
            ?: extractByRegex(FOR_REGEX, body)
            ?: extractBySemicolon(body)
            ?: extractInfo(body)

    // ─────────────────────────────────────────────────────────────────────────

    private fun extractVpa(body: String): String? {
        val match = VPA_REGEX.find(body) ?: return null
        val username = match.groupValues[1].trim()
        // Reject if it looks like a generic bank sender ID (all uppercase + digits only)
        if (username.matches(Regex("[A-Z0-9-]+"))) return null
        return username.titleCase().takeIf { isValid(it) }
    }

    private fun extractByRegex(regex: Regex, body: String): String? {
        val match = regex.find(body) ?: return null
        val raw = match.groupValues[1].trim()
        return postProcess(raw)
    }

    private fun extractBySemicolon(body: String): String? {
        val match = SEMICOLON_REGEX.find(body) ?: return null
        return postProcess(match.groupValues[1])
    }

    private fun extractInfo(body: String): String? {
        val match = INFO_REGEX.find(body) ?: return null
        val raw = match.groupValues[1].trim()
        // If it's a VPA inside Info, route through VPA extractor
        if (raw.contains('@')) return extractVpa(raw) ?: postProcess(raw.substringBefore('@'))
        return postProcess(raw)
    }

    /** Strip trailing noise and validate the result. */
    private fun postProcess(raw: String): String? {
        var result = raw.trim()
        // Remove trailing reference / date / balance suffixes
        result = result.replace(
            Regex("""(?i)\s+(on\s+\d|via\s+|ref[:\s]|avl|avbl|from\s+[A-Z]|a/c\s|upi ref|txn).*"""),
            ""
        ).trim()
        // Remove trailing punctuation
        result = result.trimEnd('.', ',', ';', '-')
        return result.takeIf { isValid(it) }
    }

    private fun isValid(name: String): Boolean {
        if (name.length < 2) return false
        if (name.lowercase() in TRIVIAL) return false
        // Reject pure-digit strings (e.g. reference numbers)
        if (name.all { it.isDigit() || it == ',' || it == '.' }) return false
        // Reject amounts: "debited for Rs 68.00 on …; NAME credited" must fall through to NAME
        if (AMOUNT_LIKE.matches(name.trim())) return false
        return true
    }

    // Simple title-case: "swiggy" → "Swiggy", "uber eats" → "Uber Eats"
    private fun String.titleCase(): String =
        split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercaseChar() }
        }
}
