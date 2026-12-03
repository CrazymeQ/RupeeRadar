package com.expensetracker.parser

/**
 * Whether an SMS sender looks like a bank or card issuer ("AX-ICICIT-S",
 * "VM-HDFCBK", "AD-CENTBK-T"). Used only to decide which unparsed messages are
 * worth showing in the Unrecognized inbox. Pure Kotlin.
 */
object BankSender {

    private val BANK_CODES = listOf(
        "HDFC", "ICICI", "SBI", "AXIS", "KOTAK", "KKBK", "IDFC", "YESB", "INDUS", "IDBI", "PNB", "BOB", "BARODA",
        "CANBNK", "CNRB", "CENTBK", "CBOI", "UNION", "UBOI", "FEDBNK", "FEDRL", "AUBANK", "AUBNK", "RBL", "BOI", "IOB",
        "INDBNK", "UCO", "DBS", "HSBC", "SCBANK", "STANC", "CITI", "PYTMBK", "AIRBNK", "JIOPBK", "FINO", "EQUITS",
        "UJJIVN", "BANDHN", "SBMCRD", "SBICRD", "ONECRD", "AMEX", "SLICE", "CSBBNK", "KVBANK", "TMBANK", "SIBSMS",
        "DCBBNK", "PSBANK", "MAHABK", "BKID", "ESFBNK", "IPPB"
    )

    fun isBank(sender: String?): Boolean {
        val code = AccountIdentity.institution(sender)
        if (code == AccountIdentity.UNKNOWN || code.contains('.')) return false
        return BANK_CODES.any { code.contains(it) }
    }
}
