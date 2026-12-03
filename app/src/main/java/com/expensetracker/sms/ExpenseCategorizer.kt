package com.expensetracker.sms

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.parser.MerchantNormalizer
import com.expensetracker.parser.TransactionCandidate

/**
 * Android wrapper around [CategoryDecider]: supplies the category name→id map,
 * the merchant dictionary and the on-device ML model.
 */
class ExpenseCategorizer(
    private val context: Context,
    private val categoryRepository: CategoryRepository
) {
    val dictionary: MerchantDictionary by lazy { MerchantDictionary.get(context) }
    private val ml by lazy { runCatching { MlClassifier.get(context) }.getOrNull() }

    /** Name→id cache; invalidated when null (forced refresh). */
    @Volatile private var categoryIds: Map<String, Long>? = null

    /** Call to force re-fetch after user adds a new category. */
    fun invalidateCategoryCache() { categoryIds = null }

    suspend fun categorize(
        candidate: TransactionCandidate,
        merchant: MerchantNormalizer.Result,
        ruleCategoryId: Long?
    ): CategoryDecider.Decision {
        val cats = loadCats()
        // DB still empty (seeding race on very first launch) → leave for review
        if (cats.isEmpty()) return CategoryDecider.Decision(null, com.expensetracker.data.db.CategorizedBy.NONE, 0f, true)
        val model = ml
        val decision = CategoryDecider.decide(
            candidate        = candidate,
            merchant         = merchant,
            categories       = cats,
            ruleCategoryId   = ruleCategoryId,
            dictionaryLookup = { dictionary.lookup(it) },
            mlPredict        = model?.let { m -> { body: String -> m.predict(body) } }
        )
        AppLog.d(TAG, "key=${merchant.key} p2p=${merchant.isP2p} → ${decision.categoryId} by ${decision.by} (${decision.confidence})")
        return decision
    }

    private suspend fun loadCats(): Map<String, Long> {
        val cached = categoryIds
        if (cached != null && cached.isNotEmpty()) return cached
        return categoryRepository.getAllSync()
            .associate { it.name to it.id }
            .also { categoryIds = it }
    }

    companion object { private const val TAG = "ExpenseCategorizer" }
}
