package com.expensetracker.parser

import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.CategoryRuleEntity.Companion.PRIORITY_SEED
import com.expensetracker.data.db.CategoryRuleEntity.Companion.PRIORITY_USER_TAUGHT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_SEED
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_USER_TAUGHT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_BODY_REGEX
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_CONTAINS
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_EXACT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_SENDER
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * 20 pure-JVM tests for [RuleEngine].
 * No Android framework or database required.
 */
class RuleEngineTest {

    private lateinit var engine: RuleEngine

    @Before fun setUp() { engine = RuleEngine() }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun candidate(
        merchant: String?  = "Swiggy",
        rawBody: String    = "Rs.500 debited at Swiggy on 15-Nov-23",
        rawSender: String? = "JD-HDFCBK"
    ) = TransactionCandidate(
        rawSource   = "SMS",
        rawSender   = rawSender,
        rawBody     = rawBody,
        amountPaise = 50_000L,
        currency    = "INR",
        occurredAt  = 1_700_000_000_000L,
        merchant    = merchant,
        accountTail = "4321",
        confidence  = 0.9f,
        needsReview = false,
        isExpense   = true,
        hash        = "testhash-${System.nanoTime()}"
    )

    private fun rule(
        matchType:  String = TYPE_MERCHANT_CONTAINS,
        pattern:    String = "swiggy",
        categoryId: Long   = 1L,
        priority:   Int    = PRIORITY_SEED,
        source:     String = SOURCE_SEED
    ) = CategoryRuleEntity(
        matchType  = matchType,
        pattern    = pattern,
        categoryId = categoryId,
        priority   = priority,
        source     = source
    )

    // ── MERCHANT_CONTAINS ─────────────────────────────────────────────────────

    @Test
    fun merchantContains_exactCaseMatch() {
        val match = engine.apply(listOf(rule(pattern = "Swiggy")), candidate(merchant = "Swiggy"))
        assertNotNull(match)
        assertEquals(1L, match!!.categoryId)
    }

    @Test
    fun merchantContains_caseInsensitive_lowerPattern() {
        val match = engine.apply(listOf(rule(pattern = "swiggy")), candidate(merchant = "Swiggy"))
        assertNotNull(match)
    }

    @Test
    fun merchantContains_caseInsensitive_upperMerchant() {
        val match = engine.apply(listOf(rule(pattern = "netflix")), candidate(merchant = "NETFLIX INDIA"))
        assertNotNull(match)
    }

    @Test
    fun merchantContains_partialSubstring_matches() {
        // Pattern "zomato" should match "Zomato Online" merchant
        val match = engine.apply(listOf(rule(pattern = "zomato")), candidate(merchant = "Zomato Online"))
        assertNotNull(match)
    }

    @Test
    fun merchantContains_noSubstring_noMatch() {
        val match = engine.apply(listOf(rule(pattern = "amazon")), candidate(merchant = "Flipkart"))
        assertNull(match)
    }

    @Test
    fun merchantContains_nullMerchant_noMatch() {
        val match = engine.apply(listOf(rule(pattern = "swiggy")), candidate(merchant = null))
        assertNull(match)
    }

    // ── MERCHANT_EXACT ────────────────────────────────────────────────────────

    @Test
    fun merchantExact_exactString_matches() {
        val match = engine.apply(
            listOf(rule(matchType = TYPE_MERCHANT_EXACT, pattern = "Swiggy")),
            candidate(merchant = "Swiggy")
        )
        assertNotNull(match)
    }

    @Test
    fun merchantExact_caseInsensitive_matches() {
        val match = engine.apply(
            listOf(rule(matchType = TYPE_MERCHANT_EXACT, pattern = "swiggy")),
            candidate(merchant = "SWIGGY")
        )
        assertNotNull(match)
    }

    @Test
    fun merchantExact_partialString_noMatch() {
        // EXACT should not match substrings
        val match = engine.apply(
            listOf(rule(matchType = TYPE_MERCHANT_EXACT, pattern = "Swig")),
            candidate(merchant = "Swiggy")
        )
        assertNull(match)
    }

    // ── BODY_REGEX ────────────────────────────────────────────────────────────

    @Test
    fun bodyRegex_simplePattern_matches() {
        val c = candidate(rawBody = "Rs.45000 credited. Info: SALARY NOVEMBER")
        val r = rule(matchType = TYPE_BODY_REGEX, pattern = "(?i)salary.{0,20}credited|credited.{0,20}salary")
        assertNotNull(engine.apply(listOf(r), c))
    }

    @Test
    fun bodyRegex_caseInsensitive() {
        val c = candidate(rawBody = "SIP Debit of INR 5000 towards Mutual Fund")
        val r = rule(matchType = TYPE_BODY_REGEX, pattern = "(?i)mutual fund|sip.{0,10}debit")
        assertNotNull(engine.apply(listOf(r), c))
    }

    @Test
    fun bodyRegex_noMatch_returnsNull() {
        val c = candidate(rawBody = "Rs.500 debited at Swiggy")
        val r = rule(matchType = TYPE_BODY_REGEX, pattern = "(?i)salary")
        assertNull(engine.apply(listOf(r), c))
    }

    @Test
    fun bodyRegex_invalidRegex_noMatch_noException() {
        // Malformed pattern must not crash — should just return null
        val c = candidate(rawBody = "Rs.500 debited at Swiggy")
        val r = rule(matchType = TYPE_BODY_REGEX, pattern = "[invalid(regex")
        assertNull(engine.apply(listOf(r), c))  // must not throw
    }

    // ── SENDER ────────────────────────────────────────────────────────────────

    @Test
    fun sender_substringMatch() {
        val match = engine.apply(
            listOf(rule(matchType = TYPE_SENDER, pattern = "HDFCBK")),
            candidate(rawSender = "JD-HDFCBK")
        )
        assertNotNull(match)
    }

    @Test
    fun sender_caseInsensitive() {
        val match = engine.apply(
            listOf(rule(matchType = TYPE_SENDER, pattern = "hdfcbk")),
            candidate(rawSender = "JD-HDFCBK")
        )
        assertNotNull(match)
    }

    @Test
    fun sender_nullSender_noMatch() {
        val match = engine.apply(
            listOf(rule(matchType = TYPE_SENDER, pattern = "HDFCBK")),
            candidate(rawSender = null)
        )
        assertNull(match)
    }

    // ── Priority + ordering ───────────────────────────────────────────────────

    @Test
    fun priority_higherPriorityRuleWins() {
        val lowPriority  = rule(pattern = "swiggy", categoryId = 10L, priority = PRIORITY_SEED)
        val highPriority = rule(pattern = "swiggy", categoryId = 99L, priority = PRIORITY_USER_TAUGHT,
            source = SOURCE_USER_TAUGHT)

        // Rules must be pre-sorted by priority desc (as the DAO does)
        val rules = listOf(highPriority, lowPriority)
        val match = engine.apply(rules, candidate(merchant = "Swiggy"))

        assertNotNull(match)
        assertEquals("Higher-priority rule should win", 99L, match!!.categoryId)
    }

    @Test
    fun priority_firstRuleWinsWhenPriorityEqual() {
        val first  = rule(pattern = "swiggy", categoryId = 1L, priority = PRIORITY_SEED)
        val second = rule(pattern = "swiggy", categoryId = 2L, priority = PRIORITY_SEED)
        val match  = engine.apply(listOf(first, second), candidate(merchant = "Swiggy"))
        assertEquals("First rule in list should win on equal priority", 1L, match!!.categoryId)
    }

    // ── No match ──────────────────────────────────────────────────────────────

    @Test
    fun emptyRuleList_returnsNull() {
        assertNull(engine.apply(emptyList(), candidate()))
    }

    @Test
    fun noMatchingRule_returnsNull() {
        val rules = listOf(
            rule(pattern = "amazon"),
            rule(pattern = "flipkart"),
            rule(matchType = TYPE_BODY_REGEX, pattern = "(?i)salary")
        )
        assertNull(engine.apply(rules, candidate(merchant = "Swiggy")))
    }

    // ── Integration: real seed-rule patterns ─────────────────────────────────

    @Test
    fun seedRule_upiSms_salaryBodyRegex_matches() {
        val body = "Dear Customer, Salary credit of Rs.45000 in SBI a/c XX1234 on 01 Dec 23"
        val c    = candidate(merchant = null, rawBody = body)
        val r    = rule(matchType = TYPE_BODY_REGEX,
            pattern    = "(?i)(salary|sal).{0,10}(credited|credit)",
            categoryId = 11L)

        // Note: body says "Salary credit" — matches the pattern
        assertNotNull(engine.apply(listOf(r), c))
        assertEquals(11L, engine.apply(listOf(r), c)!!.categoryId)
    }
}
