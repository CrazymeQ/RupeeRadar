package com.expensetracker.sms

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.parser.TransactionCandidate

/**
 * 3-stage offline expense categorizer.
 *
 * Stage 1 — SMS parsing — is done by [TransactionParser] before this class.
 *
 * Decision tree (debits):
 *  0. Hard-coded body shortcuts → Transport / Utilities / Wallet-loaded / Self-transfer
 *  2. MerchantDictionary CSV lookup (~280 entries, instant)
 *  3. ML classifier  (TF-IDF + LogReg, 98% accuracy)
 *  4. null → needsReview = true, user picks on review screen
 *
 * Credits:
 *  → salary / refund body signals → remap category
 *  → all others → "Transfers - Personal"
 */
class ExpenseCategorizer(
    private val context: Context,
    private val categoryRepository: CategoryRepository
) {

    /** [by] records which stage decided: keyword shortcuts and the dictionary are DICTIONARY. */
    data class Result(
        val categoryId: Long?,
        val isConfident: Boolean,
        val by: CategorizedBy = if (categoryId == null) CategorizedBy.NONE else CategorizedBy.DICTIONARY
    )

    private val dict by lazy { MerchantDictionary.get(context) }
    private val ml   by lazy { runCatching { MlClassifier.get(context) }.getOrNull() }

    /** Name→id cache; invalidated when null (forced refresh). */
    @Volatile private var categoryIds: Map<String, Long>? = null

    /** Call to force re-fetch after user adds a new category. */
    fun invalidateCategoryCache() { categoryIds = null }

    suspend fun categorize(candidate: TransactionCandidate): Result {
        val cats = loadCats()
        // If DB is still empty (seeding race on very first launch), return unconfident
        if (cats.isEmpty()) return Result(null, isConfident = false)

        // ── Credits ────────────────────────────────────────────────────────
        if (!candidate.isExpense) {
            val name = when {
                SALARY_BODY.containsMatchIn(candidate.rawBody)   -> "Salary"
                REFUND_BODY.containsMatchIn(candidate.rawBody)   -> "Shopping"
                SELF_TRANSFER.containsMatchIn(candidate.rawBody) -> "Transfers - Self"
                else                                              -> "Transfers - Personal"
            }
            return Result(cats[name], isConfident = true)
        }

        // ── Stage 0: hard body shortcuts ────────────────────────────────────

        // Wallet top-up from Swiggy/Zomato/PhonePe etc. → Food Delivery
        if (WALLET_LOAD_BODY.containsMatchIn(candidate.rawBody)) {
            return Result(cats["Food Delivery"], isConfident = true)
        }

        // Self-transfer
        if (SELF_TRANSFER.containsMatchIn(candidate.rawBody)) {
            return Result(cats["Transfers - Self"], isConfident = true)
        }

        // Utilities — not in ML training data, must detect explicitly
        if (UTILITY_BODY.containsMatchIn(candidate.rawBody)) {
            return Result(cats["Utilities"], isConfident = true)
        }

        // Transport — not in ML training data, detect via merchant + body keywords
        val merchant = candidate.merchant
        if (merchant != null && TRANSPORT_MERCHANT.containsMatchIn(merchant) ||
            TRANSPORT_BODY.containsMatchIn(candidate.rawBody)) {
            return Result(cats["Transport"], isConfident = true)
        }

        // ── Stage 2: merchant dictionary ────────────────────────────────────
        if (merchant != null) {
            val appCat = dict.lookup(merchant)
            if (appCat != null) {
                AppLog.d(TAG, "Dict hit: '$merchant' → '$appCat'")
                return Result(cats[appCat], isConfident = true)
            }
        }

        // ── Stage 3: ML classifier ───────────────────────────────────────────
        val mlModel = ml
        if (mlModel != null) {
            val pred = mlModel.predict(candidate.rawBody)
            AppLog.d(TAG, "ML: '${pred.category}' conf=${pred.confidence}")

            val appCat = MerchantDictionary.ML_TO_APP[pred.category] ?: pred.category

            // Streaming merchant remap: Entertainment → Subscriptions
            val finalCat = if (appCat == "Entertainment" && merchant != null &&
                SUBSCRIPTION_BODY.containsMatchIn(merchant)) "Subscriptions" else appCat

            // Confidence check — only send to review if truly uncertain
            val confident = pred.confidence >= ML_CONFIDENCE_THRESHOLD &&
                            cats.containsKey(finalCat)
            return Result(cats[finalCat], isConfident = confident, by = CategorizedBy.MODEL)
        }

        AppLog.d(TAG, "No ML model available — needsReview")
        return Result(null, isConfident = false)
    }

    private suspend fun loadCats(): Map<String, Long> {
        val cached = categoryIds
        if (cached != null && cached.isNotEmpty()) return cached
        return categoryRepository.getAllSync()
            .associate { it.name to it.id }
            .also { categoryIds = it }
    }

    companion object {
        private const val TAG = "ExpenseCategorizer"

        /**
         * ML softmax confidence below this → needsReview.
         * 0.35 is well above random-guess baseline (0.10 for 10 classes)
         * while still filtering truly confused predictions.
         */
        private const val ML_CONFIDENCE_THRESHOLD = 0.35f

        // ── Transport (not in ML training data) ──────────────────────────────

        private val TRANSPORT_MERCHANT = Regex(
            """(?i)(uber|ola\b|rapido|irctc|makemytrip|yatra|redbus|goibibo|ixigo|""" +
            """indigo|air\s*india|spicejet|vistara|akasa|metro\s*rail|dtc\b|bmtc\b|""" +
            """ksrtc|msrtc|best\s*bus|paytm\s*travel|ola\s*electric|blu-smart|bluesmart)"""
        )

        private val TRANSPORT_BODY = Regex(
            """(?i)(cab\s*(ride|booked|booking)|auto\s*ride|taxi\s*(fare|paid)|""" +
            """flight\s*(ticket|booked|booking)|train\s*(ticket|booking)|""" +
            """bus\s*(ticket|booking)|metro\s*(recharge|card|fare)|""" +
            """toll\s*(payment|charged|plaza)|fastag\s*(recharge|deducted))"""
        )

        // ── Utilities ────────────────────────────────────────────────────────

        private val UTILITY_BODY = Regex(
            """(?i)(electricity\s*(bill|payment)|water\s+bill|gas\s+bill|""" +
            """broadband\s*(bill|payment)|dth\s+recharge|""" +
            """mobile\s+recharge|prepaid\s+recharge|postpaid\s+bill|""" +
            """jio\s*(fiber|prepaid|postpaid|recharge)|""" +
            """airtel\s*(prepaid|postpaid|fiber|broadband)|""" +
            """bsnl\s*(recharge|bill)|vi\s*(recharge|bill)|""" +
            """torrent\s+power|tata\s+power|adani\s+electricity|""" +
            """bescom|msedcl|kseb\b|mahanagar\s+gas|indraprastha\s+gas)"""
        )

        // ── Wallet top-up → Food Delivery ────────────────────────────────────
        // e.g. "Your Swiggy wallet loaded with Rs 100"
        //      "PhonePe wallet topped up"

        private val WALLET_LOAD_BODY = Regex(
            """(?i)(swiggy|zomato|blinkit|zepto).{0,30}(wallet|money).{0,20}(load|top.?up|added|credited)|""" +
            """(wallet|money).{0,20}(load|top.?up|added).{0,30}(swiggy|zomato|blinkit|zepto)"""
        )

        // ── Credits ──────────────────────────────────────────────────────────

        private val SELF_TRANSFER = Regex(
            """(?i)(own\s+account|self\s+transfer|transfer\s+to\s+self|""" +
            """neft\s+to\s+(self|own)|imps\s+to\s+(self|own))"""
        )

        private val SALARY_BODY = Regex(
            """(?i)(salary|sal\b|payroll).{0,20}(credited|credit)"""
        )

        private val REFUND_BODY = Regex(
            """(?i)(refund|cashback|reversal).{0,20}credited"""
        )

        // ── Subscription re-routing ───────────────────────────────────────────

        private val SUBSCRIPTION_BODY = Regex(
            """(?i)(netflix|spotify|hotstar|disney|sonyliv|zee5|jiocinema|""" +
            """voot|aha\s+video|mx\s+player|alt\s+balaji|discovery\s+plus|""" +
            """apple\s+tv|youtube\s+premium|jiosaavn|gaana|wynk|audible|""" +
            """prime\s+video|amazon\s+prime|youtube\s+music|google\s+one)"""
        )
    }
}
