package com.expensetracker.parser

/**
 * Credit-card statement SMS ("Statement is sent to …. Total of Rs 7,315.40 or
 * minimum of Rs 420.00 is due by 21-JUN-26"). These are not transactions; the
 * card statement screen compares them with the app's own total.
 *
 * Pure Kotlin, fixture-tested (`StatementParserTest`).
 */
object StatementParser {

    data class Statement(
        val cardTail: String?,
        val totalDuePaise: Long,
        val minDuePaise: Long?,
        /** Epoch millis, local start of day; null if the message has no due date. */
        val dueDate: Long?
    )

    private val IS_STATEMENT = Regex(
        """(?i)\bstatement\b.{0,80}(generated|sent|is\s+ready|has\s+been)|""" +
        """(total|statement)\s+(amount\s+)?(due|outstanding)\b.{0,60}\b(due\s+(by|on|date))"""
    )
    private val TOTAL = Regex(
        """(?i)(?:total(?:\s+amount)?(?:\s+due)?(?:\s+of)?|total\s+outstanding|statement\s+amount)\s*(?:is|:|of)?\s*(?:rs\.?|inr|₹)\s*([\d,]+(?:\.\d{1,2})?)"""
    )
    private val MIN = Regex(
        """(?i)min(?:imum)?(?:\s+amount)?(?:\s+due)?(?:\s+of)?\s*(?:is|:|of)?\s*(?:rs\.?|inr|₹)\s*([\d,]+(?:\.\d{1,2})?)"""
    )
    private val DUE = Regex("""(?i)due\s+(?:by|on|date\s*(?:is|:)?)\s*([0-9]{1,2}[-/ ][A-Za-z]{3,9}[-/ ][0-9]{2,4}|[0-9]{1,2}[-/][0-9]{1,2}[-/][0-9]{2,4})""")

    fun parse(body: String): Statement? {
        if (!IS_STATEMENT.containsMatchIn(body)) return null
        val total = TOTAL.find(body)?.groupValues?.get(1)?.let(::toPaise) ?: return null
        val min = MIN.find(body)?.groupValues?.get(1)?.let(::toPaise)
        val due = DUE.find(body)?.groupValues?.get(1)?.let { TimestampParser.parseStartOfDay(it) }
        return Statement(AccountTailExtractor.extract(body), total, min, due)
    }

    private fun toPaise(s: String): Long? {
        val clean = s.replace(",", "")
        val parts = clean.split('.')
        val rupees = parts[0].toLongOrNull() ?: return null
        val paise = parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0L
        return rupees * 100 + paise
    }
}
