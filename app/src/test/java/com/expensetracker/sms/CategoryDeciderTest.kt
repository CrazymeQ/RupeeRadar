package com.expensetracker.sms

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.TxnType
import com.expensetracker.parser.MerchantNormalizer
import com.expensetracker.parser.TransactionCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryDeciderTest {

    private val cats = listOf(
        "Food Delivery", "Dining", "Groceries", "Shopping", "Transport", "Utilities", "Entertainment",
        "Subscriptions", "Transfers - Personal", "Transfers - Self", "Salary"
    ).withIndex().associate { (i, n) -> n to (i + 1L) }

    private fun cand(body: String, merchant: String? = "Swiggy", expense: Boolean = true) = TransactionCandidate(
        rawSource = "SMS", rawSender = "JD-HDFCBK", rawBody = body, amountPaise = 50_000L, currency = "INR",
        occurredAt = 1_700_000_000_000L, merchant = merchant, accountTail = "4321", confidence = 0.9f,
        needsReview = false, isExpense = expense, hash = "h"
    )

    private fun merchant(key: String?, p2p: Boolean = false) = MerchantNormalizer.Result(key, key, p2p)

    private val dict: (String) -> String? = { k -> mapOf("swiggy" to "Food Delivery", "uber" to "Transport")[k.lowercase()] }

    private fun ml(category: String, conf: Float): (String) -> MlClassifier.Prediction = { MlClassifier.Prediction(category, conf) }

    private fun decide(
        c: TransactionCandidate, m: MerchantNormalizer.Result, rule: Long? = null,
        model: ((String) -> MlClassifier.Prediction)? = ml("Shopping", 0.9f)
    ) = CategoryDecider.decide(c, m, cats, rule, dict, model)

    @Test fun userRule_beatsDictionaryAndModel() {
        val d = decide(cand("Rs.500 to swiggy"), merchant("swiggy"), rule = cats["Dining"])
        assertEquals(cats["Dining"], d.categoryId)
        assertEquals(CategorizedBy.USER_RULE, d.by)
        assertFalse(d.needsReview)
    }

    @Test fun dictionary_beatsKeywordsAndModel() {
        val d = decide(cand("Rs.500 to swiggy for electricity bill"), merchant("swiggy"))
        assertEquals(cats["Food Delivery"], d.categoryId)
        assertEquals(CategorizedBy.DICTIONARY, d.by)
        assertEquals(1f, d.confidence)
    }

    @Test fun keywords_beatModel_whenNoDictionaryHit() {
        val d = decide(cand("Rs.900 paid for electricity bill", merchant = "BESCOM X"), merchant("bescom x"))
        assertEquals(cats["Utilities"], d.categoryId)
        assertEquals(CategorizedBy.DICTIONARY, d.by)
    }

    @Test fun model_atOrAbove60Percent_isUsed() {
        val d = decide(cand("Rs.500 at Acme", merchant = "Acme"), merchant("acme"), model = ml("Shopping", 0.6f))
        assertEquals(cats["Shopping"], d.categoryId)
        assertEquals(CategorizedBy.MODEL, d.by)
        assertEquals(0.6f, d.confidence)
        assertFalse(d.needsReview)
    }

    @Test fun model_below60Percent_leavesCategoryUnsetForReview() {
        val d = decide(cand("Rs.500 at Acme", merchant = "Acme"), merchant("acme"), model = ml("Shopping", 0.59f))
        assertNull(d.categoryId)
        assertEquals(CategorizedBy.NONE, d.by)
        assertEquals(0.59f, d.confidence)
        assertTrue(d.needsReview)
    }

    @Test fun noModel_leavesCategoryUnset() {
        val d = decide(cand("Rs.500 at Acme", merchant = "Acme"), merchant("acme"), model = null)
        assertNull(d.categoryId); assertTrue(d.needsReview)
    }

    @Test fun personToPerson_debit_isTransferInReview() {
        val d = decide(cand("Rs.500 to 9876543210@ybl", merchant = "9876543210"), merchant("9876543210", p2p = true))
        assertEquals(cats["Transfers - Personal"], d.categoryId)
        assertEquals(TxnType.TRANSFER, d.type)
        assertTrue(d.needsReview)
    }

    @Test fun personToPerson_withUserRule_followsRule() {
        val d = decide(cand("Rs.50 to 9876543210@ybl"), merchant("9876543210", p2p = true), rule = cats["Groceries"])
        assertEquals(cats["Groceries"], d.categoryId)
        assertNull(d.type)
        assertEquals(CategorizedBy.USER_RULE, d.by)
    }

    @Test fun salaryCredit_isSalary() {
        val d = decide(cand("Salary credited to a/c XX4321", merchant = "ACME", expense = false), merchant("acme"))
        assertEquals(cats["Salary"], d.categoryId)
    }

    @Test fun creditFromPerson_isTransferInReview() {
        val d = decide(cand("Rs.500 received from Priya Nair", merchant = "Priya Nair", expense = false),
            merchant("priya nair", p2p = true))
        assertEquals(TxnType.TRANSFER, d.type); assertTrue(d.needsReview)
    }

    @Test fun streamingEntertainment_remapsToSubscriptions() {
        val d = decide(cand("Rs.649 to Netflix", merchant = "Netflix"), merchant("netflix"), model = ml("Entertainment", 0.8f))
        assertEquals(cats["Subscriptions"], d.categoryId)
    }
}
