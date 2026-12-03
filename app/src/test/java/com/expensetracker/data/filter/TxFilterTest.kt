package com.expensetracker.data.filter

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.EntrySuggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TxFilterTest {
    private fun tx(id: Long, merchant: String?, paise: Long = 50_000, note: String? = null, tags: String? = null, acc: Long? = 1,
                   method: PaymentMethod = PaymentMethod.UPI, type: TxnType = TxnType.EXPENSE, at: Long = 1_000, cat: Long? = 3,
                   source: String = "SMS", key: String? = merchant?.lowercase()) = TransactionEntity(
        id = id, rawSource = source, rawSender = null, rawBody = "", amountPaise = paise, occurredAt = at, merchant = merchant,
        merchantKey = key, accountTail = null, accountId = acc, categoryId = cat, confidence = 1f, needsReview = false,
        direction = Direction.DEBIT, type = type, method = method, note = note, tags = tags, hash = "h$id")

    @Test fun textMatchesMerchantNoteTagsOnly() {
        val f = TxFilter(text = "goa")
        assertTrue(f.matches(tx(1, "Goa Cafe"))); assertTrue(f.matches(tx(2, "X", note = "trip to goa")))
        assertTrue(f.matches(tx(3, "X", tags = "#goa2026"))); assertFalse(f.matches(tx(4, "Swiggy")))
    }

    @Test fun allConditions() {
        val f = TxFilter(minPaise = 10_000, maxPaise = 60_000, accountIds = setOf(1), methods = setOf(PaymentMethod.UPI),
            types = setOf(TxnType.EXPENSE), categoryId = 3, fromMs = 500, toMs = 2_000)
        assertTrue(f.matches(tx(1, "A")))
        listOf(tx(2, "A", paise = 70_000), tx(3, "A", acc = 2), tx(4, "A", method = PaymentMethod.CASH),
            tx(5, "A", type = TxnType.TRANSFER), tx(6, "A", cat = 9), tx(7, "A", at = 3_000)).forEach { assertFalse(it.id.toString(), f.matches(it)) }
        assertEquals(6, f.activeCount)
    }

    @Test fun encodeDecodeRoundTrip() {
        val f = TxFilter("rent", 1, 2, setOf(4, 5), setOf(PaymentMethod.CASH), setOf(TxnType.EXPENSE, TxnType.REFUND), 7, 8, 9)
        assertEquals(f, TxFilter.decode(TxFilter.encode(f)))
        assertEquals(TxFilter(), TxFilter.decode(TxFilter.encode(TxFilter())))
        assertNull(TxFilter.decode("garbage"))
    }

    @Test fun suggestionsFromHistory() {
        val rows = listOf(tx(1, "Chai Point", 2_000, cat = 4, at = 10), tx(2, "Chai Point", 3_000, cat = 5, at = 20, source = "MANUAL"),
            tx(3, "Uber", cat = 6, at = 30))
        assertEquals(EntrySuggestions.Last(5, 3_000), EntrySuggestions.lastFor("chai point", null, rows))
        assertEquals(listOf(5L, 6L, 4L), EntrySuggestions.recentCategories(rows))
        assertEquals(listOf("Chai Point"), EntrySuggestions.merchantNames("ch", rows))
    }
}
