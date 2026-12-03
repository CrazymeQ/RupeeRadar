package com.expensetracker.data.usecase

import com.expensetracker.AppLog
import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.CategoryRuleEntity.Companion.PRIORITY_USER_TAUGHT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_USER_TAUGHT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_CONTAINS
import com.expensetracker.data.repo.RuleRepository
import com.expensetracker.data.repo.TransactionRepository

/**
 * Encapsulates the learning-loop business logic described in §7.
 *
 * When the user selects a category on the review screen:
 *  1. Updates the reviewed transaction (categoryId, confidence=1.0, needsReview=false).
 *  2. Optionally creates a USER_TAUGHT rule so the same merchant is auto-categorised
 *     in the future (the "Always categorise X as Y" toggle, on by default).
 *  3. Re-categorises every past transaction whose merchant matches the new rule,
 *     including ones the automatic categoriser had put in a different category.
 *
 * [reapplyAllMerchantRules] is a utility that applies every existing
 * MERCHANT_CONTAINS rule to uncategorised transactions — useful after the
 * user imports or edits rules in the Settings screen (Step 6).
 */
class LearnCategoryUseCase(
    private val transactionRepository: TransactionRepository,
    private val ruleRepository: RuleRepository
) {

    companion object {
        private const val TAG = "LearnCategoryUseCase"
    }

    /**
     * Core learning-loop action — call this when the user picks a category
     * for a transaction on the review screen.
     *
     * @param transactionId   Row ID of the transaction being reviewed.
     * @param categoryId      The category the user selected.
     * @param merchant        Parsed merchant name (may be null for edge cases).
     * @param createRule      Pass false when the user unchecks "Always remember
     *                        this choice" — skips rule creation and backfill.
     * @return                Number of OTHER transactions updated by the new rule
     *                        (0 when createRule=false or merchant is blank).
     */
    suspend fun learnCategory(
        transactionId: Long,
        categoryId: Long,
        merchant: String?,
        createRule: Boolean = true
    ): Int {
        // ── Step 1: Confirm the reviewed transaction ───────────────────────
        transactionRepository.confirmCategory(transactionId, categoryId)
        AppLog.d(TAG, "Confirmed tx=$transactionId → category=$categoryId")

        if (!createRule || merchant.isNullOrBlank()) return 0

        // ── Step 2: Persist the USER_TAUGHT rule ───────────────────────────
        // REPLACE strategy: if the same (matchType, pattern) already exists
        // with a different category, the user's latest choice wins.
        val rule = CategoryRuleEntity(
            matchType  = TYPE_MERCHANT_CONTAINS,
            pattern    = merchant.trim(),
            categoryId = categoryId,
            priority   = PRIORITY_USER_TAUGHT,
            source     = SOURCE_USER_TAUGHT
        )
        val ruleId = ruleRepository.insert(rule)
        AppLog.d(TAG, "Upserted USER_TAUGHT rule id=$ruleId pattern='${merchant.trim()}'")

        // ── Step 3: Re-categorise every past transaction from this merchant ─
        // Includes rows the auto-categoriser already (mis)filed, not just
        // uncategorised ones — "always categorise X as Y" means always.
        val updated = transactionRepository.applyUserRule(
            merchantPattern = merchant.trim(),
            categoryId      = categoryId
        )
        AppLog.d(TAG, "Re-categorised $updated past transactions for '${merchant.trim()}'")

        return updated
    }

    /**
     * Applies every MERCHANT_CONTAINS rule (seed + user-taught) to all
     * currently-uncategorised transactions.
     *
     * Use cases:
     *  - After the user edits/adds a rule in the Settings screen.
     *  - After the SMS backfill completes (Step 4) so new transactions get
     *    categorised immediately if rules already exist.
     *
     * @return Total number of transactions updated across all rules.
     */
    suspend fun reapplyAllMerchantRules(): Int {
        val rules = ruleRepository.getAllSync()
            .filter { it.matchType == TYPE_MERCHANT_CONTAINS }

        if (rules.isEmpty()) return 0

        var total = 0
        for (rule in rules) {
            total += transactionRepository.applyRuleToUncategorised(
                merchantPattern = rule.pattern,
                categoryId      = rule.categoryId
            )
        }

        AppLog.d(TAG, "reapplyAllMerchantRules: updated $total transactions across ${rules.size} rules")
        return total
    }

    /**
     * Deletes a user-taught rule. Does NOT un-categorise transactions that
     * were assigned via this rule — the user would need to manually review
     * those if desired.
     */
    suspend fun deleteRule(ruleId: Long) {
        ruleRepository.deleteById(ruleId)
        AppLog.d(TAG, "Deleted rule id=$ruleId")
    }
}
