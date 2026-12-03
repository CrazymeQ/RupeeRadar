package com.expensetracker.parser

/**
 * Account balance quoted in a bank SMS ("Avl Bal Rs. 1,32,345.60",
 * "Available Balance is Rs. 2,15,500.50", "Total Bal: Rs. 31,200.25 CR",
 * "Clr Bal Rs. 100.08"). A trailing "DR" means overdrawn (negative).
 * Card limits ("Avl Lmt") and reward / wallet credit balances are ignored.
 * Pure Kotlin, fixture-tested.
 */
object BalanceExtractor {

    private const val NUM = """((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)"""
    private val BALANCE = Regex(
        """(?i)\b(?:avl\.?|avbl\.?|available|total|clr|clear|closing|a/c|acct)\s*bal(?:ance)?\.?\s*(?:is|:|-)?\s*(?:rs\.?|inr|₹)\s*$NUM\s*(cr|dr)?\b"""
    )
    private val NOT_A_BANK_BALANCE = Regex("""(?i)redeem|reward|points|credits have been added|cashback\s+balance|wallet\s+balance""")

    fun extract(body: String): Long? {
        if (NOT_A_BANK_BALANCE.containsMatchIn(body)) return null
        // Prefer an explicit "available" figure when several are quoted.
        val all = BALANCE.findAll(body).toList()
        val m = all.firstOrNull { it.value.lowercase().let { v -> v.startsWith("av") || v.startsWith("clr") || v.startsWith("clear") } }
            ?: all.firstOrNull() ?: return null
        val paise = com.expensetracker.money.Money.parseToPaise(m.groupValues[1].replace(",", "")) ?: return null
        return if (m.groupValues[2].equals("dr", ignoreCase = true)) -paise else paise
    }
}
