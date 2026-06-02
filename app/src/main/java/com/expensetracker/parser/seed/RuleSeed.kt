package com.expensetracker.parser.seed

import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.CategoryRuleEntity.Companion.PRIORITY_SEED
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_SEED
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_BODY_REGEX
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_CONTAINS

/**
 * Seed rules covering major Indian merchants, payment apps, and SMS patterns.
 *
 * [buildRules] takes the name→id map produced by inserting [CategorySeed.categories]
 * so IDs are stable regardless of insert order.
 *
 * Priority = PRIORITY_SEED (10). USER_TAUGHT rules are always priority 100 and
 * therefore always win over seed rules.
 */
object RuleSeed {

    /** Internal template before category IDs are resolved. */
    private data class T(val matchType: String, val pattern: String, val category: String)

    private val templates: List<T> = listOf(

        // ── Food Delivery ────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "swiggy",           "Food Delivery"),
        T(TYPE_MERCHANT_CONTAINS, "zomato",           "Food Delivery"),
        T(TYPE_MERCHANT_CONTAINS, "dunzo",            "Food Delivery"),
        T(TYPE_MERCHANT_CONTAINS, "eatsure",          "Food Delivery"),

        // ── Dining ───────────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "domino",           "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "mcdonald",         "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "pizza hut",        "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "kfc",              "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "burger king",      "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "subway",           "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "starbucks",        "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "cafe coffee day",  "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "chaayos",          "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "fassos",           "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "behrouz",          "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "box8",             "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "restaurant",       "Dining"),
        T(TYPE_MERCHANT_CONTAINS, "dining",           "Dining"),

        // ── Groceries ────────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "blinkit",          "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "bigbasket",        "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "zepto",            "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "grofers",          "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "dmart",            "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "instamart",        "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "more supermarket", "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "reliance fresh",   "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "jiomart",          "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "smart bazar",      "Groceries"),
        T(TYPE_MERCHANT_CONTAINS, "nature's basket",  "Groceries"),

        // ── Transport ────────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "uber",             "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "ola",              "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "rapido",           "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "irctc",            "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "makemytrip",       "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "yatra",            "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "redbus",           "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "goibibo",          "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "ixigo",            "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "indigo",           "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "air india",        "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "spicejet",         "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "metro",            "Transport"),
        T(TYPE_MERCHANT_CONTAINS, "paytm travel",     "Transport"),

        // ── Fuel ─────────────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "hp petrol",        "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "hindustan petroleum", "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "indian oil",       "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "iocl",             "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "bpcl",             "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "bharat petroleum", "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "shell",            "Fuel"),
        T(TYPE_MERCHANT_CONTAINS, "petrol pump",      "Fuel"),
        T(TYPE_BODY_REGEX, """(?i)(petrol|diesel|fuel).{0,15}(pump|station|bunk)""", "Fuel"),

        // ── Shopping ─────────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "amazon",           "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "flipkart",         "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "myntra",           "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "nykaa",            "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "ajio",             "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "meesho",           "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "snapdeal",         "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "lenskart",         "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "croma",            "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "reliance digital", "Shopping"),
        T(TYPE_MERCHANT_CONTAINS, "tata cliq",        "Shopping"),

        // ── Utilities ────────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "airtel",           "Utilities"),
        T(TYPE_MERCHANT_CONTAINS, "bsnl",             "Utilities"),
        T(TYPE_MERCHANT_CONTAINS, "vi mobile",        "Utilities"),
        T(TYPE_MERCHANT_CONTAINS, "bescom",           "Utilities"),
        T(TYPE_MERCHANT_CONTAINS, "tata power",       "Utilities"),
        T(TYPE_MERCHANT_CONTAINS, "adani electricity","Utilities"),
        T(TYPE_MERCHANT_CONTAINS, "torrent power",    "Utilities"),
        T(TYPE_BODY_REGEX, """(?i)(electricity|water|gas).{0,10}bill""",       "Utilities"),
        T(TYPE_BODY_REGEX, """(?i)mobile.{0,10}recharge""",                   "Utilities"),
        T(TYPE_BODY_REGEX, """(?i)broadband.{0,10}(bill|recharge)""",         "Utilities"),
        T(TYPE_BODY_REGEX, """(?i)jio\s*(fiber|prepaid|postpaid|recharge)""", "Utilities"),

        // ── Subscriptions ────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "netflix",          "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "spotify",          "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "hotstar",          "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "jiocinema",        "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "prime video",      "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "youtube premium",  "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "sonyliv",          "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "zee5",             "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "mxplayer",         "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "google one",       "Subscriptions"),
        T(TYPE_MERCHANT_CONTAINS, "apple music",      "Subscriptions"),

        // ── Entertainment ────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "bookmyshow",       "Entertainment"),
        T(TYPE_MERCHANT_CONTAINS, "pvr cinemas",      "Entertainment"),
        T(TYPE_MERCHANT_CONTAINS, "inox",             "Entertainment"),
        T(TYPE_MERCHANT_CONTAINS, "cinepolis",        "Entertainment"),
        T(TYPE_MERCHANT_CONTAINS, "google play",      "Entertainment"),
        T(TYPE_MERCHANT_CONTAINS, "steam",            "Entertainment"),
        T(TYPE_MERCHANT_CONTAINS, "wasteland",        "Entertainment"),

        // ── Healthcare ───────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "1mg",              "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "netmeds",          "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "pharmeasy",        "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "apollo",           "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "practo",           "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "lybrate",          "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "healthkart",       "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "tata 1mg",         "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "medplus",          "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "hospital",         "Healthcare"),
        T(TYPE_MERCHANT_CONTAINS, "clinic",           "Healthcare"),

        // ── Investments ──────────────────────────────────────────────────────
        T(TYPE_MERCHANT_CONTAINS, "zerodha",          "Investments"),
        T(TYPE_MERCHANT_CONTAINS, "groww",            "Investments"),
        T(TYPE_MERCHANT_CONTAINS, "upstox",           "Investments"),
        T(TYPE_MERCHANT_CONTAINS, "kuvera",           "Investments"),
        T(TYPE_MERCHANT_CONTAINS, "angel broking",    "Investments"),
        T(TYPE_MERCHANT_CONTAINS, "iccl",             "Investments"),  // BSE/NSE clearing
        T(TYPE_MERCHANT_CONTAINS, "nsdl",             "Investments"),
        T(TYPE_BODY_REGEX, """(?i)(mutual fund|sip.{0,10}debit|nps.{0,10}contribution|ppf.{0,10}deposit)""", "Investments"),
        T(TYPE_BODY_REGEX, """(?i)(fixed deposit|recurring deposit|\bfd\b|\brd\b).{0,20}(created|booked|opened|placed|debited)""", "Investments"),
        T(TYPE_BODY_REGEX, """(?i)(invest|investment).{0,20}(debited|placed|order)""", "Investments"),

        // ── Bank Charges ─────────────────────────────────────────────────────
        T(TYPE_BODY_REGEX, """(?i)(annual fee|joining fee|renewal fee).{0,20}(charged|debited|deducted)""", "Bank Charges"),
        T(TYPE_BODY_REGEX, """(?i)(processing fee|late payment|penal|penalty|gst.{0,5}charge).{0,20}(charged|debited)""", "Bank Charges"),
        T(TYPE_BODY_REGEX, """(?i)sms.{0,5}charge""", "Bank Charges"),
        T(TYPE_BODY_REGEX, """(?i)min.{0,10}balance.{0,10}(charge|fee|penalty)""", "Bank Charges")
    )

    /**
     * Resolve templates against the category name→id map returned by
     * inserting [CategorySeed.categories].
     *
     * Unresolved categories (map miss) are silently skipped so a partial
     * seed failure doesn't crash the app.
     */
    fun buildRules(categoryIds: Map<String, Long>): List<CategoryRuleEntity> =
        templates.mapNotNull { t ->
            val catId = categoryIds[t.category] ?: return@mapNotNull null
            CategoryRuleEntity(
                matchType  = t.matchType,
                pattern    = t.pattern,
                categoryId = catId,
                priority   = PRIORITY_SEED,
                source     = SOURCE_SEED
            )
        }
}
