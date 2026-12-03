package com.expensetracker.parser

import com.expensetracker.data.db.TxnType

/**
 * Decides, from the message text alone, whether a transaction is not ordinary
 * spending / income (spec Phase 3). Pure Kotlin, fixture-tested.
 *
 * The result only *suggests* a type; linking (self-transfer pairs, card
 * payment pairs, refund → original) happens later in the Linker, which has
 * the database.
 */
object TxnKindDetector {

    data class Detection(
        /** Overrides the default EXPENSE / INCOME type, or null to keep it. */
        val type: TxnType? = null,
        /** Message says the payment failed / was reversed / credited back. */
        val failure: Failure? = null,
        /** "Acct XX123 credited" in a debit SMS: the receiving account's tail. */
        val counterpartTail: String? = null
    )

    enum class Failure { FAILED, REVERSED }

    // ── Credit-card bill payment (bank side debit, or card side credit) ─────
    private val CC_PAYMENT_DEBIT = Regex(
        """(?i)(credit\s*card|\bcc\b).{0,40}(payment|bill|dues)|""" +
        """(payment|bill|dues).{0,40}(credit\s*card|\bcc\b)|""" +
        """\bcred\s*club\b|\bcred\.club|towards\s+cred\b|\bcred\b\s*(credited|payment)|""" +
        """billdesk.{0,40}card|autopay.{0,40}card|card\s*ending.{0,40}payment|""" +
        // Card issuers as UPI payees: "SBI Cards and P credited", "BOBCARD ONE CRE", "OneCard"
        """sbi\s*cards?\s+and\s+p|cards\s+and\s+payment|\bbobcard\b|\bone\s?card\b"""
    )
    private val CC_PAYMENT_CREDIT = Regex(
        """(?i)payment\s+of\s+(rs|inr|₹).{0,40}(has\s+been\s+)?received.{0,60}(credit\s*card|card\s+account|card\s*x)|""" +
        """payment.{0,30}received\s+towards\s+your.{0,20}card|""" +
        """received.{0,30}payment.{0,40}(credit\s*card|card\s+account)"""
    )
    /** A purchase made with a card, never a bill payment. */
    private val CARD_SPEND = Regex("""(?i)\bspent\b|\bused\s+for\b|\bpurchase\b""")

    // ── Wallet / UPI Lite / FASTag top-ups (money moves to your own wallet) ──
    private val WALLET_TOP_UP = Regex(
        """(?i)(wallet|amazon\s*pay\s*balance|paytm\s*balance).{0,30}(top.?up|load(ed)?|add\s*money|recharge)|""" +
        """(top.?up|load(ed)?|add\s*money|added).{0,30}(paytm\s*wallet|wallet\b|amazon\s*pay\s*balance)|""" +
        """upi\s*lite.{0,40}(add|load|top.?up|credited)|(add|load|top.?up).{0,30}upi\s*lite|""" +
        """fastag.{0,30}(recharge|top.?up|load)|(recharge|top.?up).{0,30}fastag"""
    )
    /** Digital Rupee / wallet payments TO a merchant are real spending. */
    private val WALLET_PAYMENT = Regex("""(?i)wallet.{0,40}debited.{0,80}credited\s+to""")

    // ── Savings / deposits ───────────────────────────────────────────────────
    private val INVESTMENT_DEBIT = Regex(
        """(?i)\biwish\b|\brecurring\s*deposit\b|\bto\s+rd\s+a/?c|\bfixed\s*deposit\b|\bfd\s+(no|a/?c)\b"""
    )

    // ── SIP: a mandate / autopay / SIP debit to a mutual-fund platform ───────
    private const val MF_PLATFORM =
        """(groww|iccl|indian\s+clearing|mutual\s*fun|\bmf\b|bse\s*star|nse\s*(clearing|mf)|zerodha|\bcoin\b|kuvera|paytm\s*money|upstox|et\s*money|smallcase|\bamc\b)"""
    private const val MANDATE_WORD =
        """(mandate|auto\s*pay|\bsip\b|\bnach\b|\bach\b|\becs\b|standing\s+instruction)"""
    private val SIP_DEBIT = Regex("""(?i)$MANDATE_WORD.{0,100}$MF_PLATFORM|$MF_PLATFORM.{0,100}$MANDATE_WORD""")

    /** Mandate / AutoPay / SIP debit to a fund platform (Groww, ICCL, BSE StAR, Coin…). */
    fun isSipDebit(body: String): Boolean = SIP_DEBIT.containsMatchIn(body)

    // ── Refunds and failures ────────────────────────────────────────────────
    private val REFUND_CREDIT = Regex("""(?i)\brefund(ed)?\b|\brevers(al|ed)\b|credited\s+back|\bchargeback\b""")
    private val REVERSAL = Regex("""(?i)\brevers(al|ed)\b|credited\s+back""")
    private val FAILED = Regex("""(?i)\b(failed|declined|unsuccessful)\b""")

    // ── Own-account transfer described in one SMS ────────────────────────────
    // "Acct XX701 debited with Rs 1,000.00 on … & Acct XX123 credited."
    private val COUNTERPART = Regex(
        """(?i)debited.{0,80}?&\s*(?:acct|a/c|account)\s*[X*]{0,8}(\d{3,4})\s+credited"""
    )

    /**
     * A merchant saying a refund is on its way ("refund … initiated, should reflect
     * in 5-7 days"). Not money movement: the bank's own credit SMS is the refund.
     */
    private val REFUND_NOTICE = Regex(
        """(?i)(refund|credited\s+back).{0,120}(initiated|will\s+be\s+credited|should\s+reflect|will\s+reflect|within\s+\d)|""" +
        """initiated\s+for\s+refund"""
    )

    fun isRefundNotice(body: String): Boolean =
        REFUND_NOTICE.containsMatchIn(body) && !Regex("""(?i)\b(a/c|acct|account)\b.{0,40}\bcredited\b""").containsMatchIn(body)

    fun detect(body: String, isDebit: Boolean): Detection {
        val failure = when {
            FAILED.containsMatchIn(body) -> Failure.FAILED
            !isDebit && REVERSAL.containsMatchIn(body) -> Failure.REVERSED
            else -> null
        }
        if (isDebit) {
            val counterpart = COUNTERPART.find(body)?.groupValues?.get(1)
            val type = when {
                CC_PAYMENT_DEBIT.containsMatchIn(body) && !CARD_SPEND.containsMatchIn(body) -> TxnType.CC_BILL_PAYMENT
                INVESTMENT_DEBIT.containsMatchIn(body) || SIP_DEBIT.containsMatchIn(body) -> TxnType.INVESTMENT
                WALLET_TOP_UP.containsMatchIn(body) && !WALLET_PAYMENT.containsMatchIn(body) -> TxnType.TRANSFER
                else -> null
            }
            return Detection(type, failure, counterpart)
        }
        val type = when {
            CC_PAYMENT_CREDIT.containsMatchIn(body) -> TxnType.CC_BILL_PAYMENT
            REFUND_CREDIT.containsMatchIn(body)     -> TxnType.REFUND
            else -> null
        }
        return Detection(type, failure)
    }
}
