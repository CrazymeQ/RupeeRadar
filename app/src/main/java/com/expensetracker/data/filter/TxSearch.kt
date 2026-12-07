package com.expensetracker.data.filter

import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.money.Money
import java.util.Calendar

/**
 * What the Transactions search box finds: name, note, tags, category, amount, date,
 * how it was paid, account and bank reference. Several words must all match, each
 * possibly in a different place ("swiggy upi dec"). Pure.
 */
object TxSearch {
    private val MONTHS = listOf("january", "february", "march", "april", "may", "june", "july",
        "august", "september", "october", "november", "december")
    private val WEEKDAYS = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")

    /**
     * [words]: names this row can be found by (category, payment method, account, bank, type).
     * [digits]: account or card endings.
     */
    fun matches(
        query: String, t: TransactionEntity, words: List<String> = emptyList(), digits: List<String> = emptyList(),
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        val parts = query.lowercase().replace("•", " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return true
        val own = listOfNotNull(t.merchant, t.note, t.tags).map { it.lowercase() }
        val named = words.map { it.lowercase() }
        val tails = (digits + listOfNotNull(t.accountTail)).filter { it.isNotEmpty() }
        val dates by lazy { dates(t.occurredAt, now) }

        fun found(phrase: String, alone: Boolean): Boolean {
            val number = phrase.removePrefix("₹").replace(",", "")
            if (number.isNotEmpty() && number.all { it.isDigit() || it == '.' }) {
                val paise = Money.parseToPaise(number)
                if (paise != null && (t.amountPaise == paise || ('.' !in number && t.amountPaise / 100 == paise / 100))) return true
                if (number in tails) return true
                if (number.length >= 6 && t.refNo?.contains(number) == true) return true
                // Beside other words, a short number is an amount or a day, not a piece of a phone number.
                // Account endings count only when typed in full (above), not any run of their digits.
                return (alone || number.length >= 4) && (own + named.map { it.substringBefore("••") }).any { number in it }
            }
            if ((own + named).any { phrase in it }) return true
            if (t.refNo != null && phrase.length >= 6 && phrase in t.refNo.lowercase()) return true
            // Dates match from the start of a word, so "4 dec" is not also the 14th.
            val datelike = phrase.count { it.isLetter() } >= 3 || '/' in phrase || '-' in phrase
            return datelike && dates.any { " $phrase" in " $it" }
        }

        // Every word must be used, alone or as part of a longer phrase such as "4 dec 2026".
        val reaches = BooleanArray(parts.size + 1).also { it[parts.size] = true }
        for (i in parts.indices.reversed()) {
            reaches[i] = (i + 1..parts.size).any { j -> reaches[j] && found(parts.subList(i, j).joinToString(" "), parts.size == 1) }
        }
        return reaches[0]
    }

    /** The ways people write a day. */
    private fun dates(at: Long, now: Long): List<String> {
        val c = Calendar.getInstance().apply { timeInMillis = at }
        val d = c.get(Calendar.DAY_OF_MONTH)
        val m = c.get(Calendar.MONTH)
        val y = c.get(Calendar.YEAR)
        val dd = d.toString().padStart(2, '0')
        val mm = (m + 1).toString().padStart(2, '0')
        val long = MONTHS[m]
        val short = long.take(3)
        val relative = Calendar.getInstance().apply { timeInMillis = now }.let { today ->
            fun same() = today.get(Calendar.YEAR) == y && today.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)
            if (same()) "today" else { today.add(Calendar.DAY_OF_YEAR, -1); if (same()) "yesterday" else null }
        }
        return listOfNotNull(
            "$d $long $y", "$d $short $y", "$dd $short $y", "$long $d $y", "$short $d $y",
            "$d/${m + 1}/$y", "$dd/$mm/$y", "$d-${m + 1}-$y", "$dd-$mm-$y", "$y-$mm-$dd",
            WEEKDAYS[c.get(Calendar.DAY_OF_WEEK) - 1], relative,
        )
    }
}
