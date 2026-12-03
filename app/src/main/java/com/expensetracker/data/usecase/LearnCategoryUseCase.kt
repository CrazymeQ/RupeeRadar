package com.expensetracker.data.usecase

import com.expensetracker.AppLog
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.MerchantRuleEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.db.defaultTypeFor
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.TransactionRepository

/**
 * The learning loop (spec Phase 2):
 *  1. The user changes a category → [preview] tells the UI what "Always
 *     categorize {Merchant} as {Category}?" would affect (N past rows) and
 *     whether the box starts checked (off for person-to-person payees).
 *  2. [setCategory] applies it: the chosen rows become USER_MANUAL + user-edited;
 *     with `learn = true` a merchant rule is upserted and back-applied to every
 *     NON-user-edited row with the same merchant key.
 *  3. The returned [Undo] restores every touched row and the previous rule.
 */
class LearnCategoryUseCase(
    private val transactionRepository: TransactionRepository,
    private val merchantRepository: MerchantRepository,
    private val categoryRepository: CategoryRepository
) {

    data class Preview(
        val merchantKey: String?,
        val merchantName: String,
        val categoryName: String,
        /** Past rows (other than the edited ones) the rule would re-categorise. */
        val matchCount: Int,
        val isP2p: Boolean
    ) {
        /** A rule is only possible with a merchant key. */
        val canLearn: Boolean get() = merchantKey != null
        /** Checkbox default: on, except for person-to-person payees (never auto-learned). */
        val learnByDefault: Boolean get() = canLearn && !isP2p
    }

    data class Undo(
        val originals: List<TransactionEntity>,
        val ruleKey: String?,
        val previousRule: MerchantRuleEntity?
    )

    data class Outcome(val changedOthers: Int, val undo: Undo)

    /** [txIds] share one merchant (the UI only offers learning then). */
    suspend fun preview(txIds: List<Long>, categoryId: Long): Preview? {
        val txs = transactionRepository.getByIds(txIds)
        val first = txs.firstOrNull() ?: return null
        val norm  = merchantRepository.normalize(first.merchant, first.rawBody)
        val key   = first.merchantKey ?: norm.key
        val sameMerchant = txs.all { (it.merchantKey ?: key) == key }
        val count = if (key != null && sameMerchant)
            transactionRepository.ruleMatches(key, categoryId, txIds).size else 0
        return Preview(
            merchantKey  = key.takeIf { sameMerchant },
            merchantName = first.merchant ?: norm.displayName ?: key ?: "this merchant",
            categoryName = categoryName(categoryId) ?: "this category",
            matchCount   = count,
            isP2p        = norm.isP2p
        )
    }

    suspend fun setCategory(txIds: List<Long>, categoryId: Long, learn: Boolean): Outcome {
        val names = categoryNames()
        val edited = transactionRepository.getByIds(txIds)
        val updatedEdited = edited.map {
            it.withCategory(categoryId, names[categoryId], CategorizedBy.USER_MANUAL).copy(isUserEdited = true)
        }
        transactionRepository.updateAll(updatedEdited)

        val key = edited.mapNotNull { it.merchantKey }.distinct().singleOrNull()
            ?: edited.firstOrNull()?.let { merchantRepository.normalize(it.merchant, it.rawBody).key }
                ?.takeIf { k -> edited.all { (it.merchantKey ?: k) == k } }

        if (!learn || key == null) {
            return Outcome(0, Undo(edited, null, null))
        }

        val previousRule = merchantRepository.findRule(key)
        merchantRepository.upsertRule(key, categoryId)

        val matches = transactionRepository.ruleMatches(key, categoryId, txIds)
        transactionRepository.updateAll(matches.map { it.withCategory(categoryId, names[categoryId], CategorizedBy.USER_RULE) })
        AppLog.d(TAG, "Rule '$key' → $categoryId applied to ${matches.size} past rows")
        return Outcome(matches.size, Undo(edited + matches, key, previousRule))
    }

    suspend fun undo(undo: Undo) {
        transactionRepository.updateAll(undo.originals)
        val key = undo.ruleKey ?: return
        if (undo.previousRule != null) merchantRepository.restoreRule(undo.previousRule)
        else merchantRepository.deleteRuleForKey(key)
    }

    /**
     * Re-applies every merchant rule to non-user-edited rows (e.g. after a
     * restore). Returns the number of rows changed.
     */
    suspend fun reapplyAllMerchantRules(): Int {
        val names = categoryNames()
        var total = 0
        for (rule in merchantRepository.getAllRules()) {
            val matches = transactionRepository.ruleMatches(rule.merchantKey, rule.categoryId, emptyList())
            transactionRepository.updateAll(matches.map { it.withCategory(rule.categoryId, names[rule.categoryId], CategorizedBy.USER_RULE) })
            total += matches.size
        }
        return total
    }

    suspend fun deleteRule(ruleId: Long) = merchantRepository.deleteRule(ruleId)

    private suspend fun categoryNames(): Map<Long, String> =
        categoryRepository.getAllSync().associate { it.id to it.name }

    private suspend fun categoryName(id: Long): String? = categoryNames()[id]

    companion object {
        private const val TAG = "LearnCategoryUseCase"

        /**
         * Category change. A TRANSFER (e.g. an auto-flagged person-to-person
         * payment) moved into a non-transfer category becomes a normal
         * expense / income again, so it counts in totals.
         */
        fun TransactionEntity.withCategory(categoryId: Long, categoryName: String?, by: CategorizedBy) = copy(
            categoryId    = categoryId,
            categorizedBy = by,
            confidence    = 1f,
            needsReview   = false,
            type          = typeAfterCategory(type, direction, categoryName)
        )

        fun typeAfterCategory(
            current: TxnType,
            direction: com.expensetracker.data.db.Direction,
            categoryName: String?
        ): TxnType =
            if (current == TxnType.TRANSFER && categoryName != null && !categoryName.startsWith("Transfers"))
                defaultTypeFor(direction)
            else current
    }
}
