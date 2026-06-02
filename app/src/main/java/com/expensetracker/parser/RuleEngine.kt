package com.expensetracker.parser

import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_BODY_REGEX
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_CONTAINS
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_EXACT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_SENDER

/**
 * Applies an ordered list of [CategoryRuleEntity] to a [TransactionCandidate]
 * and returns the first matching rule, or null if none match.
 *
 * **No Android imports** — pure JVM, unit-testable.
 *
 * Rules must be pre-sorted by priority descending before passing in
 * (the DAO's [CategoryRuleDao.getAllSync] does this automatically).
 * The first match wins; lower-priority rules are not evaluated.
 *
 * Match types (§6 step 8):
 *  - MERCHANT_EXACT    — case-insensitive equality on [TransactionCandidate.merchant]
 *  - MERCHANT_CONTAINS — case-insensitive substring on [TransactionCandidate.merchant]
 *  - BODY_REGEX        — Java regex match on [TransactionCandidate.rawBody]
 *  - SENDER            — case-insensitive substring on [TransactionCandidate.rawSender]
 *
 * Invalid regexes (BODY_REGEX) are silently skipped and never crash the app.
 */
class RuleEngine {

    data class RuleMatch(
        val categoryId: Long,
        val rule: CategoryRuleEntity
    )

    /**
     * @param rules    All active rules, **sorted by priority desc** (higher first).
     * @param candidate The transaction candidate to categorise.
     * @return First matching [RuleMatch] or null.
     */
    fun apply(
        rules: List<CategoryRuleEntity>,
        candidate: TransactionCandidate
    ): RuleMatch? {
        for (rule in rules) {
            if (matches(rule, candidate)) return RuleMatch(rule.categoryId, rule)
        }
        return null
    }

    // ─────────────────────────────────────────────────────────────────────────

    private fun matches(rule: CategoryRuleEntity, c: TransactionCandidate): Boolean =
        when (rule.matchType) {
            TYPE_MERCHANT_EXACT    -> matchMerchantExact(rule.pattern, c.merchant)
            TYPE_MERCHANT_CONTAINS -> matchMerchantContains(rule.pattern, c.merchant)
            TYPE_BODY_REGEX        -> matchBodyRegex(rule.pattern, c.rawBody)
            TYPE_SENDER            -> matchSender(rule.pattern, c.rawSender)
            else                   -> false
        }

    private fun matchMerchantExact(pattern: String, merchant: String?): Boolean =
        merchant?.equals(pattern, ignoreCase = true) == true

    private fun matchMerchantContains(pattern: String, merchant: String?): Boolean =
        merchant?.contains(pattern, ignoreCase = true) == true

    private fun matchBodyRegex(pattern: String, body: String): Boolean =
        try {
            Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .containsMatchIn(body)
        } catch (_: Exception) {
            // Malformed regex from a user-taught rule — skip silently
            false
        }

    private fun matchSender(pattern: String, sender: String?): Boolean =
        sender?.contains(pattern, ignoreCase = true) == true
}
