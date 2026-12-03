package com.expensetracker.sms

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.TxnType
import com.expensetracker.parser.MerchantNormalizer
import com.expensetracker.parser.TransactionCandidate

/**
 * Decides a transaction's category. Pure — the Android wrapper is [ExpenseCategorizer].
 *
 * Order (spec Phase 2):
 *  1. User merchant rule (by merchant key)                 → USER_RULE
 *  2. Credits: salary / refund / self / other heuristics    → DICTIONARY
 *  3. Person-to-person payee → "Transfers - Personal", type TRANSFER,
 *     left in Needs review so a shop paid via a personal UPI ID is one tap
 *     from being counted as spend. Never auto-learned.
 *  4. Alias / dictionary by merchant key, then raw merchant → DICTIONARY
 *  5. Body keywords (utilities, transport, wallet top-up, self-transfer) → DICTIONARY
 *  6. ML model if confidence ≥ [ML_MIN_CONFIDENCE]           → MODEL
 *     else category unset, Needs review, confidence still recorded.
 */
object CategoryDecider {

    const val ML_MIN_CONFIDENCE = 0.6f

    const val CAT_P2P  = "Transfers - Personal"
    const val CAT_SELF = "Transfers - Self"

    data class Decision(
        val categoryId: Long?,
        val by: CategorizedBy,
        /** 1.0 for rules / dictionary; the model's probability for MODEL (and for unset ML guesses). */
        val confidence: Float,
        val needsReview: Boolean,
        /** Overrides the default EXPENSE / INCOME type when non-null. */
        val type: TxnType? = null
    )

    fun decide(
        candidate: TransactionCandidate,
        merchant: MerchantNormalizer.Result,
        categories: Map<String, Long>,
        ruleCategoryId: Long?,
        dictionaryLookup: (String) -> String?,
        mlPredict: ((String) -> MlClassifier.Prediction)?
    ): Decision {
        fun named(name: String, by: CategorizedBy = CategorizedBy.DICTIONARY, type: TxnType? = null,
                  review: Boolean = false) =
            categories[name]?.let { Decision(it, by, 1f, review, type) }

        // 1. User rule
        if (ruleCategoryId != null) return Decision(ruleCategoryId, CategorizedBy.USER_RULE, 1f, false)

        val body = candidate.rawBody

        // 2. Credits
        if (!candidate.isExpense) {
            when {
                SALARY_BODY.containsMatchIn(body)   -> named("Salary")?.let { return it }
                REFUND_BODY.containsMatchIn(body)   -> named("Shopping")?.let { return it }
                SELF_TRANSFER.containsMatchIn(body) -> named(CAT_SELF)?.let { return it }
            }
            if (merchant.isP2p) named(CAT_P2P, type = TxnType.TRANSFER, review = true)?.let { return it }
            return named(CAT_P2P) ?: unset(0f)
        }

        // 3. Person-to-person debit
        if (merchant.isP2p) named(CAT_P2P, type = TxnType.TRANSFER, review = true)?.let { return it }

        // 4. Alias / dictionary
        val dictCat = merchant.key?.let(dictionaryLookup) ?: candidate.merchant?.let(dictionaryLookup)
        if (dictCat != null) named(dictCat)?.let { return it }

        // 5. Body keywords
        val keywordCat = when {
            WALLET_LOAD_BODY.containsMatchIn(body) -> "Food Delivery"
            SELF_TRANSFER.containsMatchIn(body)    -> CAT_SELF
            UTILITY_BODY.containsMatchIn(body)     -> "Utilities"
            TRANSPORT_BODY.containsMatchIn(body)   -> "Transport"
            else                                   -> null
        }
        if (keywordCat != null) named(keywordCat)?.let { return it }

        // 6. Model
        val predict = mlPredict ?: return unset(0f)
        val pred = predict(body)
        val appCat = MerchantDictionary.ML_TO_APP[pred.category] ?: pred.category
        val finalCat = if (appCat == "Entertainment" && candidate.merchant != null &&
            SUBSCRIPTION_BODY.containsMatchIn(candidate.merchant)) "Subscriptions" else appCat
        val id = categories[finalCat]
        return if (pred.confidence >= ML_MIN_CONFIDENCE && id != null)
            Decision(id, CategorizedBy.MODEL, pred.confidence, false)
        else unset(pred.confidence)
    }

    private fun unset(confidence: Float) = Decision(null, CategorizedBy.NONE, confidence, true)

    // ── Body keyword patterns ────────────────────────────────────────────────

    private val TRANSPORT_BODY = Regex(
        """(?i)(cab\s*(ride|booked|booking)|auto\s*ride|taxi\s*(fare|paid)|""" +
        """flight\s*(ticket|booked|booking)|train\s*(ticket|booking)|""" +
        """bus\s*(ticket|booking)|metro\s*(recharge|card|fare)|""" +
        """toll\s*(payment|charged|plaza)|fastag\s*(recharge|deducted))"""
    )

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

    private val WALLET_LOAD_BODY = Regex(
        """(?i)(swiggy|zomato|blinkit|zepto).{0,30}(wallet|money).{0,20}(load|top.?up|added|credited)|""" +
        """(wallet|money).{0,20}(load|top.?up|added).{0,30}(swiggy|zomato|blinkit|zepto)"""
    )

    private val SELF_TRANSFER = Regex(
        """(?i)(own\s+account|self\s+transfer|transfer\s+to\s+self|""" +
        """neft\s+to\s+(self|own)|imps\s+to\s+(self|own))"""
    )

    private val SALARY_BODY = Regex("""(?i)(salary|sal\b|payroll).{0,20}(credited|credit)""")

    private val REFUND_BODY = Regex("""(?i)(refund|cashback|reversal).{0,20}credited""")

    private val SUBSCRIPTION_BODY = Regex(
        """(?i)(netflix|spotify|hotstar|disney|sonyliv|zee5|jiocinema|""" +
        """voot|aha\s+video|mx\s+player|alt\s+balaji|discovery\s+plus|""" +
        """apple\s+tv|youtube\s+premium|jiosaavn|gaana|wynk|audible|""" +
        """prime\s+video|amazon\s+prime|youtube\s+music|google\s+one)"""
    )
}
