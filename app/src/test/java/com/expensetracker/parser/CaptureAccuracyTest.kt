package com.expensetracker.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 5: balances, unrecognized inbox filter, sender templates. */
class CaptureAccuracyTest {

    // ── Balance ──────────────────────────────────────────────────────────────

    @Test fun iciciAvlBal() = assertEquals(13_234_560L,
        BalanceExtractor.extract("ICICI Bank Acc XX701 is credited with salary of Rs. 1,25,000.00 on 30-Jul-26. Info: INF*123. The Avl Bal Rs. 1,32,345.60."))

    @Test fun iciciAvailableBalanceIs() = assertEquals(21_550_050L,
        BalanceExtractor.extract("ICICI Bank Account XX701 credited:Rs. 1,60,000.00 on 08-Jul-26. Info 123: Closure Procee. Available Balance is Rs. 2,15,500.50."))

    @Test fun centralBankTotalBalPrefersClear() = assertEquals(3_120_025L,
        BalanceExtractor.extract("A/c 3XXXXX5150 credited by Rs. 9 Total Bal: Rs.  31,200.25 CR Clr Bal: Rs. 31,200.25 CR-CBoI"))

    @Test fun centralBankTotalBalOnly() = assertEquals(1_234_540L,
        BalanceExtractor.extract("NEFT txn with Ref No:/XUTR/1 for Rs.177.00  is credited to A/C No.XX5150 from ACMECORP on 27/11/2026 Total Bal:Rs.12345.40  CR-CBoI"))

    @Test fun overdrawnIsNegative() = assertEquals(-50_000L,
        BalanceExtractor.extract("A/c XX12 debited by Rs.100 Avl Bal Rs. 500.00 DR"))

    @Test fun rewardBalanceAndCardLimitAreIgnored() {
        assertNull(BalanceExtractor.extract("Rs.50 Credits have been added to your EatClub account. Your total balance is Rs.50 & can be redeemed on your subsequent orders."))
        assertNull(BalanceExtractor.extract("Rs 1,000 spent on ICICI Bank Card XX8800. Avl Lmt: Rs 68,900.25."))
    }

    // ── Unrecognized inbox filter ───────────────────────────────────────────

    @Test fun unknownFormatBankSmsIsCandidate() =
        assertTrue(UnrecognizedFilter.isCandidate("SMS", "AX-HDFCBK-S", "Rs 2,500.00 towards ACME SOLUTIONS from A/c XX4321 on 05-07-26. Ref 1234"))

    @Test fun otpPromoNonBankAndNotificationsAreNot() {
        assertFalse(UnrecognizedFilter.isCandidate("SMS", "AX-HDFCBK-S", "Your OTP for Rs 2,500 txn is 123456. Do not share."))
        assertFalse(UnrecognizedFilter.isCandidate("SMS", "AX-HDFCBK-S", "Get flat Rs 500 off on your next order! T&C apply"))
        assertFalse(UnrecognizedFilter.isCandidate("SMS", "JD-SWIGGY", "Rs 2,500 towards ACME"))
        assertFalse(UnrecognizedFilter.isCandidate("NOTIFICATION", "AX-HDFCBK-S", "Rs 2,500 towards ACME from A/c XX4321"))
        assertFalse(UnrecognizedFilter.isCandidate("SMS", "AX-HDFCBK-S", "Your A/c XX4321 Avl Bal is Rs 2,500.00 as on 05-07-26"))
    }

    @Test fun bankSenders() {
        assertTrue(BankSender.isBank("AX-ICICIT-S")); assertTrue(BankSender.isBank("AD-CENTBK-T")); assertTrue(BankSender.isBank("VM-HDFCBK"))
        assertFalse(BankSender.isBank("JD-ETCLUB-S")); assertFalse(BankSender.isBank("com.google.android.apps.nbu.paisa.user")); assertFalse(BankSender.isBank(null))
    }

    // ── Templates ───────────────────────────────────────────────────────────

    private val first = "Rs 2,500.00 towards ACME SOLUTIONS from A/c XX4321 on 05-Jul-26. Ref 4012"
    private fun span(body: String, text: String) = body.indexOf(text).let { it until it + text.length }

    @Test fun templateMatchesSameFormatWithDifferentValues() {
        val p = SmsTemplate.build(first, span(first, "2,500.00"), span(first, "ACME SOLUTIONS"))
        assertEquals(SmsTemplate.Match(250_000, "ACME SOLUTIONS"), SmsTemplate.match(p, first))
        val next = "Rs 99.50 towards Blue Tokai Coffee from A/c XX4321 on 12-Aug-26. Ref 98765"
        assertEquals(SmsTemplate.Match(9_950, "Blue Tokai Coffee"), SmsTemplate.match(p, next))
    }

    @Test fun templateWithoutMerchantAndMerchantBeforeAmount() {
        val body = "ACME SOLUTIONS charged Rs 1,200 to card 4321"
        val p = SmsTemplate.build(body, span(body, "1,200"), span(body, "ACME SOLUTIONS"))
        assertEquals(SmsTemplate.Match(80_000, "Zomato"), SmsTemplate.match(p, "Zomato charged Rs 800 to card 4321"))
        val q = SmsTemplate.build(body, span(body, "1,200"), null)
        assertEquals(SmsTemplate.Match(80_000, null), SmsTemplate.match(q, "ACME SOLUTIONS charged Rs 800 to card 4321"))
    }

    @Test fun templateDoesNotMatchADifferentFormat() {
        val p = SmsTemplate.build(first, span(first, "2,500.00"), span(first, "ACME SOLUTIONS"))
        assertNull(SmsTemplate.match(p, "Your OTP for Rs 2,500.00 towards ACME is 1234"))
        assertNull(SmsTemplate.match(p, "Rs 2,500.00 received from ACME into A/c XX4321 on 05-Jul-26. Ref 4012"))
    }

    @Test fun templateRegexSpecialCharactersAreLiteral() {
        val body = "INR 450 (UPI) paid to A+B Store [Ref*12]"
        val p = SmsTemplate.build(body, span(body, "450"), span(body, "A+B Store"))
        assertEquals(SmsTemplate.Match(30_000, "C+D Mart"), SmsTemplate.match(p, "INR 300 (UPI) paid to C+D Mart [Ref*99]"))
    }

    @Test fun fromTemplateBuildsCandidate() {
        val c = TransactionParser().fromTemplate(first, "AX-HDFCBK-S", 1_000L, "SMS", SmsTemplate.Match(250_000, "ACME"), isExpense = true)
        assertEquals(250_000L, c.amountPaise); assertEquals("4321", c.accountTail); assertFalse(c.needsReview)
    }
}

class MessageTokensTest {
    private val body = "Rs.2,500.00 towards ACME SOLUTIONS. from A/c XX4321"

    @Test fun amountInsideWord() {
        val t = MessageTokens.tokens(body)
        assertEquals("2,500.00", body.substring(t[0].amountRange!!))
        assertNull(t[1].amountRange)
    }

    @Test fun merchantSpanTrimsPunctuationAndOrder() {
        val t = MessageTokens.tokens(body)
        val r = MessageTokens.merchantRange(body, t, 3, 2)!!
        assertEquals("ACME SOLUTIONS", body.substring(r))
        val p = SmsTemplate.build(body, t[0].amountRange!!, r)
        assertEquals(SmsTemplate.Match(9_900, "Cafe"), SmsTemplate.match(p, "Rs.99 towards Cafe. from A/c XX4321"))
    }
}
