package com.expensetracker.data.filter

import com.expensetracker.data.db.AccountEntity

/** One account as the user thinks of it; [ids] are every stored row that is really that account. */
data class AccountChoice(val label: String, val ids: Set<Long>)

/**
 * The same account arrives under several SMS sender codes ("HDFCBK", "HDFCBN") and from
 * payment apps, each stored as its own row. For picking, rows with the same bank and
 * digits are one choice. Display only: nothing stored is changed. Pure.
 */
object AccountChoices {
    private val BANKS = listOf(
        "ICICI" to "ICICI", "HDFC" to "HDFC", "SBICRD" to "SBI Card", "SBI" to "SBI", "AXIS" to "Axis",
        "KOTAK" to "Kotak", "KKBK" to "Kotak", "IDFC" to "IDFC First", "CENTBK" to "Central Bank", "CBOI" to "Central Bank",
        "CANBNK" to "Canara", "CNRB" to "Canara", "PNB" to "PNB", "BOB" to "Bank of Baroda", "BARODA" to "Bank of Baroda",
        "YESB" to "Yes Bank", "INDUS" to "IndusInd", "IDBI" to "IDBI", "UNION" to "Union Bank", "UBOI" to "Union Bank",
        "FED" to "Federal", "RBL" to "RBL", "AUB" to "AU", "AMEX" to "Amex", "PYTM" to "Paytm"
    )

    private fun isApp(institution: String) = '.' in institution

    fun bankName(institution: String): String =
        if (isApp(institution)) institution.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        else BANKS.firstOrNull { institution.uppercase().contains(it.first) }?.second ?: institution

    fun of(accounts: List<AccountEntity>): List<AccountChoice> {
        val visible = accounts.filter { !it.isHidden }
        val groups = LinkedHashMap<Pair<String, String>, MutableList<AccountEntity>>()
        visible.filter { !isApp(it.institution) }.forEach { groups.getOrPut(bankName(it.institution) to it.last4) { mutableListOf() } += it }
        visible.filter { isApp(it.institution) }.forEach { a ->
            // A payment app quoting a card's digits means that card, if only one bank has them.
            val match = groups.keys.filter { a.last4.isNotEmpty() && it.second == a.last4 }.singleOrNull()
            groups.getOrPut(match ?: (bankName(a.institution) to a.last4)) { mutableListOf() } += a
        }
        return groups.map { (key, rows) ->
            val (bank, digits) = key
            val label = rows.firstNotNullOfOrNull { it.nickname?.takeIf(String::isNotBlank) }
                ?: if (digits.isEmpty()) bank else "$bank ••$digits"
            AccountChoice(label, rows.map { it.id }.toSet())
        }.sortedBy { it.label.lowercase() }
    }
}
