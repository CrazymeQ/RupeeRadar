package com.expensetracker.parser

/**
 * Splits a message into tappable words for the Unrecognized inbox, and turns
 * the user's taps into character ranges for [SmsTemplate.build]. Pure Kotlin.
 */
object MessageTokens {

    data class Token(val text: String, val range: IntRange) {
        /** The number inside the word ("Rs.2,500.00," → "2,500.00"), if any. */
        val amountRange: IntRange? get() = AMOUNT.find(text)?.range?.let { (range.first + it.first)..(range.first + it.last) }
    }

    private val WORD = Regex("""\S+""")
    private val AMOUNT = Regex("""\d[\d,]*(?:\.\d{1,2})?""")
    private const val EDGE_PUNCT = ".,;:!?()[]\"'"

    fun tokens(body: String): List<Token> = WORD.findAll(body).map { Token(it.value, it.range) }.toList()

    /** Merchant span from word [from] to word [to] (either order), without surrounding punctuation. */
    fun merchantRange(body: String, tokens: List<Token>, from: Int, to: Int): IntRange? {
        var a = tokens[minOf(from, to)].range.first
        var b = tokens[maxOf(from, to)].range.last
        while (a <= b && body[a] in EDGE_PUNCT) a++
        while (b >= a && body[b] in EDGE_PUNCT) b--
        return if (a <= b) a..b else null
    }
}
