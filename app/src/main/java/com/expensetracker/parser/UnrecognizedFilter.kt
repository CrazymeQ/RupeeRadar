package com.expensetracker.parser

/**
 * Which rejected messages go to the Unrecognized inbox: an SMS from a bank
 * sender that quotes a rupee amount and is not clearly an OTP, promotion,
 * reminder, statement or refund notice. Pure Kotlin.
 */
object UnrecognizedFilter {

    private val RUPEE_AMOUNT = Regex("""(?i)(?:rs\.?|inr|₹)\s*\d""")

    fun isCandidate(source: String, sender: String?, body: String): Boolean =
        source == "SMS" &&
        BankSender.isBank(sender) &&
        RUPEE_AMOUNT.containsMatchIn(body) &&
        !DirectionClassifier.isClearlyNotATransaction(body) &&
        !TxnKindDetector.isRefundNotice(body) &&
        StatementParser.parse(body) == null &&
        // Balance-only alerts (no other amount) are not transactions.
        AmountExtractor.extract(body) != null &&
        !(BalanceExtractor.extract(body) != null && RUPEE_AMOUNT.findAll(body).count() <= 1)
}
