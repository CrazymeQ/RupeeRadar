package com.expensetracker.data.filter

import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.AccountKind
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountChoicesTest {
    private fun acc(id: Long, inst: String, tail: String, nickname: String? = null, hidden: Boolean = false) =
        AccountEntity(id = id, institution = inst, last4 = tail, kind = AccountKind.SAVINGS, nickname = nickname, isHidden = hidden)

    @Test fun `sender code variants and app copies of one account become one choice`() {
        val choices = AccountChoices.of(listOf(
            acc(1, "HDFCBK", "1111"), acc(2, "HDFCBN", "1111"),
            acc(3, "ICICIT", "2222"), acc(4, "net.one97.paytm", "2222"),
            acc(5, "ICICIT", "3333"), acc(6, "CENTBK", "4444", hidden = true),
        ))
        assertEquals(listOf("HDFC ••1111" to setOf(1L, 2L), "ICICI ••2222" to setOf(3L, 4L), "ICICI ••3333" to setOf(5L)),
            choices.map { it.label to it.ids })
    }

    @Test fun `different banks with the same digits stay apart, and nicknames win`() {
        val choices = AccountChoices.of(listOf(acc(1, "HDFCBK", "1111", "Salary"), acc(2, "ICICIT", "1111"), acc(3, "com.x.pay", "1111")))
        assertEquals(listOf("ICICI ••1111", "Pay ••1111", "Salary"), choices.map { it.label })
    }
}
