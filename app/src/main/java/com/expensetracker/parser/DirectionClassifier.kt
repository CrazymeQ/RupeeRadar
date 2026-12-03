package com.expensetracker.parser

/**
 * Classifies an SMS / notification body into DEBIT, CREDIT, or IRRELEVANT.
 *
 * No Android imports — pure JVM, unit-testable.
 */
object DirectionClassifier {

    enum class Direction { DEBIT, CREDIT, IRRELEVANT }

    private val IRRELEVANT_SUBSTRINGS = listOf(
        // OTP / auth
        "otp", "one time password", "one-time password", "verification code",
        "do not share", "do not disclose",
        // Promo / marketing / advertising — discount / offer
        "click here", "promo code", "offer valid", "coupon", "use code",
        "flexipay",                     // SBI EMI-conversion promo messages
        "enjoy zero processing",        // SBI / HDFC promo
        "get flat", "flat off", "flat discount",
        "% off", "% discount",
        "rs off", "₹ off", "inr off",
        "off on order", "off on purchase", "off on min", "off on your next",
        "extra off", "additional off", "instant discount",
        "save rs", "save ₹", "save inr", "save upto", "save up to",
        "cashback offer",
        "win rs", "win ₹", "earn rs", "earn ₹",
        "upto rs", "upto ₹", "up to rs", "up to ₹",
        "get rs", "get ₹",
        "worth rs", "worth ₹",
        "voucher worth", "gift voucher", "gift card",
        "scratch card", "spin and win",
        // Promo CTAs
        "shop now", "order now", "book now", "apply now",
        "grab now", "avail now", "claim now", "redeem now", "use now",
        "click to", "tap to", "visit now",
        "limited time", "limited offer", "exclusive offer", "special offer",
        "hurry", "don't miss", "last chance",
        "download app", "install app",
        "refer and earn", "refer a friend",
        "congratulations", "you have won", "lucky winner",
        "activate now", "subscribe now",
        "reward points", "reward rs", "reward ₹",
        "discount of rs", "discount of ₹",
        "t&c apply", "tnc apply", "terms apply", "terms & conditions",
        // Pre-approved / eligibility / marketing
        "pre-approved", "pre approved",
        "you are eligible", "you're eligible",
        "loan offer", "credit offer", "upgrade your limit",
        "increase your limit", "your limit",
        "no cost emi", "zero cost emi",
        "emi option", "convert to emi",
        "enjoy cashback", "enjoy discount", "enjoy offer",
        "enjoy upto", "enjoy up to",
        // Expiry / renewal / recharge reminders
        "will expire", "is expiring", "expiring on", "expires on",
        "plan expire", "validity expire", "expiry date", "before it expires",
        "recharge reminder", "reminder to recharge", "recharge now",
        "please recharge", "recharge to avoid", "recharge to continue",
        "recharge due", "due for renewal", "last date to recharge",
        "recharge before", "prepaid plan", "prepaid pack",
        // Future / scheduled debit notifications (money has NOT moved yet)
        "will be debited",              // "account will be debited on 07-May"
        "to be debited",
        "scheduled debit",
        // Bill / EMI / payment due reminders
        "bill is due", "bill due on", "emi is due", "emi due on",
        "minimum amount due", "minimum due", "due date is", "due date:",
        "payment due on", "pay your bill", "pay now to avoid",
        "kindly pay", "please pay",
        // Stock / trading alerts (not bank transactions)
        "traded value",                 // NSE / BSE trade confirmation SMS
        "trade confirmation", "trading account",
        "contract note",
        // Digital Rupee Wallet credits (wallet reload — not a real debit transaction).
        // NOTE: "digital rupee" debits (e.g. "Digital Rupees wallet debited … to Hungerbox")
        // are real expenses and must NOT be blocked — handled by DIGITAL_RUPEE_CREDIT_REGEX below.
        // Low-balance / service alerts
        "insufficient balance", "account blocked",
        "service suspended", "service interrupted", "low balance alert",
        // Statement summary (not a live transaction).
        // NOTE: "available/closing balance" are deliberately NOT here — many
        // genuine debit alerts end with "Available Balance: Rs.X".
        "statement for", "your statement", "account statement",
        "statement is sent to", "statement has been sent",
        "total outstanding", "outstanding amount",
        "total due", "amount due",
        // KYC / compliance
        "kyc", "update your", "update account", "link your"
    )

    private val IRRELEVANT_REGEX = Regex(
        """(?i)(\bOTP\b|congratulations.{0,30}\bwin\b|\bvalid for \d+\s*min|\d+%\s*off|\bwon\b.{0,20}(rs|₹|inr)|(rs|₹|inr).{0,20}\boff\b)"""
    )

    /** Digital Rupee *credits* are wallet reloads — not real transactions. Debits are real expenses. */
    private val DIGITAL_RUPEE_CREDIT_REGEX = Regex(
        """(?i)digital\s+rupee.{0,60}(credited|credit|received|added|loaded|topped)"""
    )

    private val DEBIT_SUBSTRINGS = listOf(
        "debited", "debit",
        "spent", "paid", "payment done", "payment successful", "successfully paid",
        "payment made", "done via",     // "Payment of Rs.1,200 done via PhonePe"
        "purchase", "purchased",
        "charged",
        "withdrawn", "withdrawal",
        "deducted",
        "you paid", "sent to", "transferred to",
        "auto-debited", "auto debited", "auto debit",
        "mandate executed",
        "transaction successful", "txn successful"
    )

    private val CREDIT_SUBSTRINGS = listOf(
        "credited",                     // most bank credit alerts use this
        "received", "money received", "amount received", "funds received",
        "refund", "cashback",
        "reversed", "deposited", "added to",
        "you received",
        "salary", "salary credit",
        "transferred to your",
        "payment received",
        "credit alert",                 // "Credit Alert! Rs.500 credited..."
        "credit of rs", "credit of ₹"  // "Credit of Rs.500 to A/c"
        // NOTE: bare "credit" is intentionally omitted — it falsely matches
        // "Credit Card" in bank promo / statement messages.
    )

    // Reminder / alert context — checked only when NO debit/credit keyword found.
    private val NO_KEYWORD_REMINDER_CONTEXT = listOf(
        "due on", "due by", "due date",
        "expir",        // expires / expiring / expiry / expired
        "reminder",
        "renewal",
        "alert: your", "alert: dear"
    )

    /**
     * True for OTPs, promotions, reminders, statements, KYC… (the hard
     * IRRELEVANT rules) — as opposed to a message that merely lacks a
     * debit / credit keyword, which may be a transaction in an unknown format.
     */
    fun isClearlyNotATransaction(body: String): Boolean {
        val lower = body.lowercase()
        if (IRRELEVANT_SUBSTRINGS.any { lower.contains(it) } || IRRELEVANT_REGEX.containsMatchIn(body)) return true
        if (DIGITAL_RUPEE_CREDIT_REGEX.containsMatchIn(body) && !lower.contains("debited")) return true
        if (body.any { it.code in 0x0900..0x097F }) return true
        return NO_KEYWORD_REMINDER_CONTEXT.any { lower.contains(it) }
    }

    fun classify(body: String): Direction {
        val lower = body.lowercase()

        // ── Pass 1: hard IRRELEVANT patterns ─────────────────────────────────
        if (IRRELEVANT_SUBSTRINGS.any { lower.contains(it) }) return Direction.IRRELEVANT
        if (IRRELEVANT_REGEX.containsMatchIn(body))            return Direction.IRRELEVANT
        // Digital Rupee wallet reloads are irrelevant.
        // But "Credited to HungerBox" in a debit SMS also contains "credited" — only
        // block if there is NO "debited" keyword (i.e. it's a pure wallet credit, not a payment).
        if (DIGITAL_RUPEE_CREDIT_REGEX.containsMatchIn(body) && !lower.contains("debited")) {
            return Direction.IRRELEVANT
        }

        // ── Pass 2: score debit vs credit ─────────────────────────────────────
        val debitScore  = DEBIT_SUBSTRINGS.count  { lower.contains(it) }
        val creditScore = CREDIT_SUBSTRINGS.count { lower.contains(it) }

        // ── Pass 3: safety net — no keyword + reminder context ────────────────
        if (debitScore == 0 && creditScore == 0) {
            // Hindi / Devanagari script with no transaction keyword = telecom
            // reminder or service alert (Indian banks use English for tx alerts)
            if (body.any { it.code in 0x0900..0x097F }) return Direction.IRRELEVANT

            if (NO_KEYWORD_REMINDER_CONTEXT.any { lower.contains(it) }) {
                return Direction.IRRELEVANT
            }
        }

        // Require at least one explicit keyword — no keyword = not a real transaction
        return when {
            creditScore > debitScore -> Direction.CREDIT
            debitScore  > 0         -> Direction.DEBIT
            creditScore > 0         -> Direction.CREDIT
            else                    -> Direction.IRRELEVANT
        }
    }
}
