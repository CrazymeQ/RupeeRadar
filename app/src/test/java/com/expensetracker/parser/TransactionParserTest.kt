package com.expensetracker.parser

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * 37 unit tests covering real Indian bank SMS formats.
 *
 * Banks / sources covered: HDFC, SBI, ICICI, Axis, Kotak, GPay, PhonePe, Paytm.
 * Also covers: Indian number format (lakh commas), credit cards, UPI VPAs,
 * refunds, OTP rejection, promo rejection, and missing-amount rejection.
 *
 * All tests run on the plain JVM — no Android framework needed.
 */
class TransactionParserTest {

    private lateinit var parser: TransactionParser

    /** Fixed "now" so hash computations and date fallbacks are deterministic. */
    private val NOW = 1_700_000_000_000L  // approx. 2023-11-15 00:00 UTC

    @Before
    fun setUp() {
        parser = TransactionParser()
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun parse(body: String, sender: String? = null): ParseResult =
        parser.parse(body, sender, receivedAt = NOW, source = "SMS")

    private fun success(body: String, sender: String? = null): TransactionCandidate {
        val result = parse(body, sender)
        assertTrue("Expected Success but got Rejected: ${(result as? ParseResult.Rejected)?.reason}", result is ParseResult.Success)
        return (result as ParseResult.Success).candidate
    }

    private fun assertRejected(body: String) {
        val result = parse(body)
        assertTrue("Expected Rejected but got Success", result is ParseResult.Rejected)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HDFC Bank
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun hdfc_debit_atMerchant_parsesAmountAndMerchant() {
        val sms = "Rs.500.00 debited from a/c **4321 on 15-11-23 at Swiggy. Avl Bal:Rs.12345.67 -HDFC Bank"
        val tx = success(sms, "JD-HDFCBK")

        assertEquals(500.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertNotNull(tx.merchant)
        assertTrue("merchant should contain swiggy (got ${tx.merchant})",
            tx.merchant!!.contains("Swiggy", ignoreCase = true))
        assertEquals("4321", tx.accountTail)
        assertTrue(tx.confidence >= 0.9f)
        assertFalse(tx.needsReview)
    }

    @Test
    fun hdfc_debit_upiVpa_extractsMerchantFromVpaUsername() {
        val sms = "INR 1,200.00 debited fr. A/c XX1234 on 14-Nov-23 thru UPI. Info: zomato@ybl Ref No 123456789012"
        val tx = success(sms, "JD-HDFCBK")

        assertEquals(1200.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertNotNull(tx.merchant)
        assertTrue("merchant should contain zomato (got ${tx.merchant})",
            tx.merchant!!.contains("zomato", ignoreCase = true))
        assertEquals("1234", tx.accountTail)
    }

    @Test
    fun hdfc_debit_forMerchant_extractsFlipkart() {
        val sms = "Rs 5,999.00 debited from HDFC Bank A/c XX4321 for Flipkart on 15-Nov-2023. UPI ref 123456789"
        val tx = success(sms)

        assertEquals(5999.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Flipkart", ignoreCase = true))
        assertEquals("4321", tx.accountTail)
    }

    @Test
    fun hdfc_credit_neft_isNotExpense() {
        val sms = "Rs.50,000.00 credited to HDFC Bank A/c XX4321 on 15-Nov-23 by NEFT from COMPANY INC. Ref:123456"
        val tx = success(sms)

        assertEquals(50000.0, tx.amount, 0.01)
        assertFalse("NEFT credit should not be an expense", tx.isExpense)
        assertEquals("4321", tx.accountTail)
    }

    @Test
    fun hdfc_credit_salary_isNotExpense() {
        val sms = "Your A/c XX4321 is credited with Rs.50000.00 on 15-Nov-23. Info:SALARY NOVEMBER Avl Bal:Rs.62345.00"
        val tx = success(sms)

        assertEquals(50000.0, tx.amount, 0.01)
        assertFalse(tx.isExpense)
    }

    @Test
    fun hdfc_balanceNotPickedAsAmount() {
        // Transaction is Rs.200, balance is Rs.12345 — must return 200
        val sms = "Rs.200.00 debited from a/c **4321 at Netflix. Avl Bal:Rs.12345.00"
        val tx = success(sms)
        assertEquals(200.0, tx.amount, 0.01)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SBI
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun sbi_debit_vpaUber_extractsMerchant() {
        val sms = "Dear SBI user, A/c XXXXXX1234 Debited Rs 850.00 on 15 Nov 23 by transfer to VPA uber@ybl Avbl Bal INR 8,500.00"
        val tx = success(sms, "SBI")

        assertEquals(850.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertNotNull(tx.merchant)
        assertTrue("merchant should contain uber (got ${tx.merchant})",
            tx.merchant!!.contains("uber", ignoreCase = true))
        assertEquals("1234", tx.accountTail)
    }

    @Test
    fun sbi_debit_vpaRapido() {
        val sms = "SBI: Your a/c XXXX4321 is debited by Rs.2,500.00 on 14/11/2023 and VPA rapido@axl credited. UPI Ref:123456789012"
        val tx = success(sms)

        assertEquals(2500.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("rapido", ignoreCase = true))
    }

    @Test
    fun sbi_debit_vpaNetflix() {
        val sms = "Your A/c No. XXXX1234 has been debited with INR 1,500.00 on 14-11-23 & VPA netflix@icici is credited. Ref no 123456"
        val tx = success(sms)

        assertEquals(1500.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("netflix", ignoreCase = true))
    }

    @Test
    fun sbi_credit_fromHdfc_isNotExpense() {
        val sms = "SBI: Your a/c XXXX4321 credited by Rs.50,000.00 from HDFC BANK on 14-11-23. If not done call 18004253800"
        val tx = success(sms)

        assertEquals(50000.0, tx.amount, 0.01)
        assertFalse(tx.isExpense)
    }

    @Test
    fun sbi_credit_salary_isNotExpense() {
        val sms = "Dear Customer, Salary credit of Rs.45,000.00 in SBI a/c XX1234 on 01 Dec 23. Balance:Rs.47,500.00"
        val tx = success(sms)

        assertEquals(45000.0, tx.amount, 0.01)
        assertFalse(tx.isExpense)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ICICI Bank
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun icici_debit_semicolonFormat_extractsNetflix() {
        val sms = "ICICI Bank Acct XX4321 debited with INR 399.00 on 15-Nov-23; Netflix India is the merchant.Avbl Bal INR 8500.00"
        val tx = success(sms, "JD-ICICIB")

        assertEquals(399.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertNotNull(tx.merchant)
        assertTrue("merchant should contain Netflix (got ${tx.merchant})",
            tx.merchant!!.contains("Netflix", ignoreCase = true))
        assertEquals("4321", tx.accountTail)
    }

    @Test
    fun icici_debit_forAmazon() {
        val sms = "Dear Customer, INR 899.00 has been debited from your ICICI Bank Account XX4321 for Amazon.in on 14/11/2023. Avbl Bal:INR 12,000.00"
        val tx = success(sms)

        assertEquals(899.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Amazon", ignoreCase = true))
    }

    @Test
    fun icici_credit_cashback_isNotExpense() {
        val sms = "ICICI Bank: INR 1,200.00 credited to Acct XX4321 on 15-Nov-23. Info: Cashback from Flipkart. Avbl Bal:INR 13,200.00"
        val tx = success(sms)

        assertEquals(1200.0, tx.amount, 0.01)
        assertFalse(tx.isExpense)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Axis Bank
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun axis_debit_vpaRapido() {
        val sms = "Rs.1,500.00 debited from Axis Bank Acct XX4567 to VPA rapido@apl on 15-11-23. UPI Ref:123456789012"
        val tx = success(sms, "JD-AXISBK")

        assertEquals(1500.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("rapido", ignoreCase = true))
        assertEquals("4567", tx.accountTail)
    }

    @Test
    fun axis_debit_atRelianceDigital() {
        val sms = "Axis Bank: Rs.5,000.00 has been debited from your a/c XX4567 at Reliance Digital on 15-Nov-23"
        val tx = success(sms)

        assertEquals(5000.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Reliance", ignoreCase = true))
    }

    @Test
    fun axis_credit_isNotExpense() {
        val sms = "Your Axis Bank A/c XX4567 is credited with Rs.75,000.00 on 15-Nov-23. Txn Ref:123456789"
        val tx = success(sms)

        assertEquals(75000.0, tx.amount, 0.01)
        assertFalse(tx.isExpense)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Kotak Bank
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun kotak_debit_atBookMyShow() {
        val sms = "Kotak Bank: Rs.250 debited from account XX4321 at bookmyshow on 14 Nov 2023. Avbl Bal: Rs.15,000"
        val tx = success(sms)

        assertEquals(250.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("bookmyshow", ignoreCase = true))
    }

    @Test
    fun kotak_debit_forSpotify() {
        val sms = "KMB: INR 399 debited from a/c XX4321 for Spotify India on 15/11/23. Avl Bal: INR 8,000"
        val tx = success(sms)

        assertEquals(399.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Spotify", ignoreCase = true))
    }

    // ══════════════════════════════════════════════════════════════════════════
    // GPay notifications
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun gpay_debit_paidToSwiggy() {
        val sms = "You paid Rs.150.00 to Swiggy via Google Pay"
        val tx = success(sms, "com.google.android.apps.nbu.paisa.user")

        assertEquals(150.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Swiggy", ignoreCase = true))
    }

    @Test
    fun gpay_debit_paidWithRef() {
        val sms = "Rs.500 paid to Paytm via Google Pay. Ref: 123456789012"
        val tx = success(sms)

        assertEquals(500.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PhonePe
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun phonepe_debit_paidToZomato() {
        val sms = "PhonePe: Rs.220.00 paid to Zomato on 15-Nov-23 from XXXX1234. Ref:123456"
        val tx = success(sms, "com.phonepe.app")

        assertEquals(220.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Zomato", ignoreCase = true))
    }

    @Test
    fun phonepe_debit_paidToAmazon() {
        val sms = "Payment of Rs.1,200 done via PhonePe to Amazon from account XXXX4321 on 14-11-23"
        val tx = success(sms)

        assertEquals(1200.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Amazon", ignoreCase = true))
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Paytm
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun paytm_debit_walletToOla() {
        val sms = "Paytm: Rs.450 debited from wallet to OlaCabs on 15 Nov 2023. Available Balance: Rs.2,000"
        val tx = success(sms, "net.one97.paytm")

        assertEquals(450.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Ola", ignoreCase = true))
    }

    @Test
    fun paytm_debit_transferToRapido() {
        val sms = "Rs.100 transferred to Rapido via Paytm UPI on 15-11-23. UPI Ref:123456789012"
        val tx = success(sms)

        assertEquals(100.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Rapido", ignoreCase = true))
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Edge cases
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun indianNumberFormat_lakhCommas_parsesCorrectly() {
        // Indian lakh system: 1,23,456.78
        val sms = "₹1,23,456.78 debited from your account XX1234 for EMI to HDFC Home Loans on 15-Nov-23"
        val tx = success(sms)

        assertEquals(123456.78, tx.amount, 0.01)
        assertTrue(tx.isExpense)
    }

    @Test
    fun creditCard_charge_isExpense() {
        val sms = "Your credit card XX4321 has been charged Rs.5,999 for Flipkart purchase on 14-Nov-23"
        val tx = success(sms)

        assertEquals(5999.0, tx.amount, 0.01)
        assertTrue(tx.isExpense)
        assertTrue(tx.merchant!!.contains("Flipkart", ignoreCase = true))
    }

    @Test
    fun refund_isNotExpense() {
        val sms = "Rs.200 refund credited to your a/c XX4321 from Swiggy on 15-11-23"
        val tx = success(sms)

        assertEquals(200.0, tx.amount, 0.01)
        assertFalse("Refund should not be an expense", tx.isExpense)
    }

    @Test
    fun upiVpa_extractsMerchantBeforeAt() {
        val sms = "INR 350 debited from a/c XX1234 to VPA swiggy@hdfcbank on 15-Nov-23. Ref:123456"
        val tx = success(sms)

        assertEquals(350.0, tx.amount, 0.01)
        assertNotNull(tx.merchant)
        assertTrue(tx.merchant!!.contains("swiggy", ignoreCase = true))
    }

    @Test
    fun smallAmount_parsesCorrectly() {
        val sms = "INR 0.01 credited for IMPS test from Bank to your a/c XX4321 on 14-Nov-23"
        val tx = success(sms)

        assertEquals(0.01, tx.amount, 0.001)
        assertFalse(tx.isExpense)
    }

    @Test
    fun missingMerchant_reducesConfidence() {
        // No clear merchant pattern in this SMS
        val sms = "INR 5000.00 debited from your account XX4321 on 15-11-23. UPI Ref:123456789012"
        val tx = success(sms)

        assertTrue("Confidence should be reduced for missing merchant (got ${tx.confidence})",
            tx.confidence <= 0.7f)
    }

    @Test
    fun hashIsConsistentForSameTransaction() {
        val sms = "Rs.500.00 debited from a/c **4321 on 15-11-23 at Swiggy. Avl Bal:Rs.12345.67"
        val t1 = success(sms)
        val t2 = success(sms)
        assertEquals("Hash must be deterministic", t1.hash, t2.hash)
    }

    @Test
    fun hashDiffersForSameDayPaymentsAtDifferentTimes() {
        // Two genuine ₹20 payments to the same shop on the same day must not
        // collapse into one row.
        val sms = "Rs.20 debited from a/c XX4321 at Chai Point on 15-11-23"
        val morning = parser.parse(sms, null, receivedAt = NOW, source = "SMS")
        val evening = parser.parse(sms, null, receivedAt = NOW + 9 * 3_600_000L, source = "SMS")
        assertNotEquals(
            ((morning as ParseResult.Success).candidate).hash,
            ((evening as ParseResult.Success).candidate).hash
        )
    }

    @Test
    fun debitWithAvailableBalance_isNotRejectedAsPromo() {
        val tx = success("Rs.450 debited from a/c XX4321 to Ola on 15 Nov 2023. Available Balance: Rs.2,000")
        assertTrue(tx.isExpense)
        assertEquals(450.0, tx.amount, 0.001)
    }

    @Test
    fun hashDiffersBetweenDifferentAmounts() {
        val t1 = success("Rs.500 debited from a/c XX4321 at Swiggy on 15-11-23")
        val t2 = success("Rs.600 debited from a/c XX4321 at Swiggy on 15-11-23")
        assertNotEquals(t1.hash, t2.hash)
    }

    @Test
    fun dateFromBody_highConfidence() {
        val sms = "Rs.500 debited from a/c XX4321 at Swiggy on 15-Nov-23. Avl Bal:Rs.1000"
        val tx = success(sms)
        // merchant + date both found → confidence = 1.0
        assertEquals(1.0f, tx.confidence, 0.001f)
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Rejections: OTP
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun otp_hdfc_isRejected() {
        assertRejected(
            "Your OTP for HDFC Bank net banking is 123456. Valid for 10 minutes. Do not share."
        )
    }

    @Test
    fun otp_loginCode_isRejected() {
        assertRejected(
            "123456 is your OTP to login to HDFC Bank app. Valid for 30 mins. Do not share with anyone."
        )
    }

    @Test
    fun otp_sbi_isRejected() {
        assertRejected(
            "Your SBI net banking OTP is 789012. This OTP will expire in 10 minutes."
        )
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Rejections: Promo / marketing
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun promo_clickHere_isRejected() {
        assertRejected(
            "Congratulations! You have won Rs.10,000 cashback. Click here to claim your reward now."
        )
    }

    @Test
    fun promo_useCode_isRejected() {
        assertRejected(
            "Get Rs.500 off on your next Swiggy order. Use code SAVE500. Offer valid till 30-Nov-23."
        )
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Rejections: no amount / no currency
    // ══════════════════════════════════════════════════════════════════════════

    @Test
    fun noAmount_isRejected() {
        assertRejected(
            "Your HDFC Bank account has been successfully linked to PhonePe."
        )
    }

    @Test
    fun noCurrencyToken_isRejected() {
        // Even though there's a number, no Rs/INR/₹ prefix
        assertRejected(
            "Transaction 5000 processed. Reference number 123456789."
        )
    }
}
