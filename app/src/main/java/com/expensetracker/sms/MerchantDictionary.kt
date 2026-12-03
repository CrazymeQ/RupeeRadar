package com.expensetracker.sms

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Stage 2: Fast deterministic merchant → app-category lookup.
 *
 * Loaded once from assets/merchant_dictionary.csv at first use.
 * Thread-safe after initialisation (immutable map).
 *
 * Matching strategy (tried in order, first hit wins):
 *  1. Exact match on normalised input
 *  2. Any dictionary keyword is a substring of the normalised input
 *  3. Any input token (len > 2) matches a dictionary key exactly
 *
 * Returns the app-category name (e.g. "Food Delivery", "Groceries") or null.
 */
class MerchantDictionary private constructor(
    /** normalised-keyword → ML category */
    private val dict: Map<String, String>
) {

    // ── Public API ─────────────────────────────────────────────────────────

    fun lookup(rawMerchant: String): String? {
        val norm = normalize(rawMerchant)
        if (norm.isEmpty()) return null

        // 1. Exact
        dict[norm]?.let { return mlToApp(it, norm) }

        // 2. Dictionary keyword contained in the input. Short keys (< 5 chars,
        //    e.g. "OLA", "JIO", "VI") must match a whole word so "KOLAPPAN" ≠ Ola.
        val padded = " $norm "
        for ((key, cat) in dict) {
            val hit = if (key.length < 5) padded.contains(" $key ") else norm.contains(key)
            if (hit) return mlToApp(cat, key)
        }

        // 3. Token overlap
        val tokens = norm.split(' ').filter { it.length > 2 }
        for (token in tokens) {
            dict[token]?.let { return mlToApp(it, token) }
        }

        return null
    }

    /**
     * True when [merchantKey] is a dictionary merchant: exact key, or one of its
     * words (len > 2) is a key. Stricter than [lookup] — used to tell businesses
     * from people.
     */
    fun isKnown(merchantKey: String): Boolean {
        val norm = normalize(merchantKey)
        if (norm.isEmpty()) return false
        if (norm in dict) return true
        return norm.split(' ').any { it.length > 2 && it in dict }
    }

    // ── Category mapping ────────────────────────────────────────────────────

    /**
     * Maps the 10 ML class labels to the app's 14 category names.
     * [matchedKey] is used to decide whether an "Entertainment" hit
     * should be re-routed to "Subscriptions".
     */
    private fun mlToApp(mlCat: String, matchedKey: String): String = when {
        mlCat == "Entertainment" && matchedKey in SUBSCRIPTION_KEYS -> "Subscriptions"
        else -> ML_TO_APP[mlCat] ?: mlCat
    }

    // ── Normalisation ───────────────────────────────────────────────────────

    private fun normalize(s: String): String =
        s.uppercase()
            .replace(Regex("""[^A-Z0-9 ]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    // ── Companion ───────────────────────────────────────────────────────────

    companion object {

        @Volatile private var INSTANCE: MerchantDictionary? = null

        fun get(context: Context): MerchantDictionary =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: load(context.applicationContext).also { INSTANCE = it }
            }

        private fun load(context: Context): MerchantDictionary =
            context.assets.open("merchant_dictionary.csv").use { stream ->
                fromLines(BufferedReader(InputStreamReader(stream)).readLines())
            }

        /** Builds a dictionary from CSV lines (`keyword,category`). Pure — used by JVM tests. */
        fun fromLines(lines: List<String>): MerchantDictionary {
            val map = LinkedHashMap<String, String>(512)
            lines.forEach { raw ->
                    if (raw.isBlank() || raw.startsWith("merchant_keyword")) return@forEach
                    val idx = raw.lastIndexOf(',')
                    if (idx < 1) return@forEach
                    val key = raw.substring(0, idx).trim()
                        .uppercase()
                        .replace(Regex("""[^A-Z0-9 ]"""), " ")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    val cat = raw.substring(idx + 1).trim()
                    if (key.isNotEmpty() && cat.isNotEmpty()) map[key] = cat
            }
            return MerchantDictionary(map)
        }

        /** ML 10 labels → app 14 category names */
        val ML_TO_APP: Map<String, String> = mapOf(
            "Bank charges" to "Bank Charges",
            "Dining"       to "Dining",
            "Entertainment" to "Entertainment",
            "Food"         to "Food Delivery",
            "Fuel"         to "Fuel",
            "Grocery"      to "Groceries",
            "Healthcare"   to "Healthcare",
            "Investment"   to "Investments",
            "Shopping"     to "Shopping",
            "Transfer"     to "Transfers - Personal"
        )

        /**
         * Normalised dictionary keys for streaming/music subscription services
         * that the training data labels "Entertainment" but the app puts in
         * the separate "Subscriptions" category.
         */
        private val SUBSCRIPTION_KEYS = setOf(
            "NETFLIX", "NETFLIX COM",
            "SPOTIFY",
            "HOTSTAR", "DISNEY HOTSTAR",
            "SONYLIV", "SONY LIV",
            "ZEE5",
            "JIOCINEMA", "JIO CINEMA",
            "VOOT", "AHA VIDEO", "MX PLAYER", "ALT BALAJI",
            "DISCOVERY PLUS",
            "APPLE TV",
            "YOUTUBE PREMIUM", "YOUTUBE MUSIC",
            "GAANA", "JIOSAAVN", "WYNK MUSIC", "AUDIBLE",
            "AMAZON PRIME", "PRIME VIDEO",
            "APPLE MUSIC", "GOOGLE ONE"
        )

    }
}
