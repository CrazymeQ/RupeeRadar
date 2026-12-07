package com.expensetracker.data.filter

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TxSearchTest {
    private fun at(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0) }.timeInMillis
    private val now = at(2026, 12, 5)
    private val tx = TransactionEntity(
        id = 1, rawSource = "SMS", rawSender = null, rawBody = "", amountPaise = 1_250_00, occurredAt = at(2026, 12, 4),
        merchant = "Swiggy", merchantKey = "swiggy", accountTail = "8800", accountId = 2, categoryId = 3, confidence = 1f,
        needsReview = false, direction = Direction.DEBIT, type = TxnType.EXPENSE, method = PaymentMethod.CREDIT_CARD,
        refNo = "433912345678", hash = "h")
    private val words = listOf("Food & Dining", "Credit card", "ICICI ••8800", "ICICI", "Expense")

    private fun found(q: String) = TxSearch.matches(q, tx, words, listOf("8800"), now)
    private fun all(vararg q: String) = q.forEach { assertTrue(it, found(it)) }
    private fun none(vararg q: String) = q.forEach { assertFalse(it, found(it)) }

    @Test fun `merchant and category`() { all("swig", "food", "food & dining"); none("zomato", "travel") }

    @Test fun amount() { all("1250", "1,250", "₹1,250", "1250.00"); none("125", "250", "1250.50") }

    @Test fun date() {
        all("4 dec", "04 dec", "4 december 2026", "dec", "december", "dec 4", "4/12", "04/12/2026", "2026-12-04", "friday", "yesterday")
        none("14 dec", "nov", "4/11", "today", "5 dec")
    }

    @Test fun `paid by and account`() {
        all("credit card", "card", "icici", "8800", "••8800", "icici 8800", "icici ••8800")
        none("upi", "cash", "hdfc", "200", "6060")
    }

    @Test fun `several words must all match`() {
        all("swiggy card", "swiggy 4 dec", "food 1250 icici", "swiggy dec 2026")
        none("swiggy upi", "swiggy 14 dec", "zomato card")
    }

    @Test fun `bank reference`() { all("433912345678", "912345"); none("999999") }
}
