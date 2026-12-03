package com.expensetracker.parser

/**
 * A sender-specific template the user made from one unrecognized SMS by
 * marking its amount (and optionally merchant). The message text becomes a
 * regex: the marked spans are captured, numbers / dates / month names and
 * whitespace may vary, everything else must match literally. Pure Kotlin.
 */
object SmsTemplate {

    data class Match(val amountPaise: Long, val merchant: String?)

    private val VARIABLE = Regex(
        """(?i)\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]{0,6}\b|\d[\d,./:\-]*\d|\d|\s+"""
    )

    /**
     * @param amount   character range of the amount in [body] (digits, commas, decimals)
     * @param merchant character range of the merchant in [body], or null
     */
    fun build(body: String, amount: IntRange, merchant: IntRange?): String {
        require(merchant == null || merchant.last < amount.first || merchant.first > amount.last) { "spans overlap" }
        val spans = listOfNotNull(amount to "(?<amt>\\d[\\d,]*(?:\\.\\d{1,2})?)", merchant?.let { it to "(?<m>.+?)" })
            .sortedBy { it.first.first }
        val sb = StringBuilder("\\s*")
        var pos = 0
        for ((range, group) in spans) {
            sb.append(literal(body.substring(pos, range.first))).append(group)
            pos = range.last + 1
        }
        sb.append(literal(body.substring(pos))).append("\\s*")
        return sb.toString()
    }

    fun match(pattern: String, body: String): Match? {
        val m = runCatching { Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).matchEntire(body) }
            .getOrNull() ?: return null
        val groups = m.groups as? MatchNamedGroupCollection ?: return null
        val amt = groups["amt"]?.value?.replace(",", "") ?: return null
        val paise = com.expensetracker.money.Money.parseToPaise(amt)?.takeIf { it > 0 } ?: return null
        val merchant = runCatching { groups["m"]?.value?.trim() }.getOrNull()?.ifEmpty { null }
        return Match(paise, merchant)
    }

    private fun literal(text: String): String {
        val sb = StringBuilder()
        var pos = 0
        for (v in VARIABLE.findAll(text)) {
            if (v.range.first > pos) sb.append(Regex.escape(text.substring(pos, v.range.first)))
            sb.append(
                when {
                    v.value.isBlank() -> "\\s+"
                    v.value.first().isDigit() -> "[\\d,./:\\-]+"
                    else -> "[A-Za-z]{3,9}"
                }
            )
            pos = v.range.last + 1
        }
        if (pos < text.length) sb.append(Regex.escape(text.substring(pos)))
        return sb.toString()
    }
}
