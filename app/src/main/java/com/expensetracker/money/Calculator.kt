package com.expensetracker.money

/**
 * Keypad calculator for cash entry. Works only in paise (Long): numbers have
 * at most 2 decimals, × and ÷ bind tighter than + and −, ÷ rounds half up.
 * Pure Kotlin.
 */
object Calculator {

    const val OPS = "+−×÷"
    private const val MAX_PAISE = 99_99_99_999_00L          // ₹99,99,99,999

    /** Appends a key ("0"–"9", ".", or an operator) to [expr], ignoring keys that would make it invalid. */
    fun press(expr: String, key: String): String {
        val last = expr.lastOrNull()
        return when {
            key in OPS.map { it.toString() } -> when {
                expr.isEmpty() -> expr
                last != null && last in OPS -> expr.dropLast(1) + key       // replace operator
                last == '.' -> expr.dropLast(1) + key
                else -> expr + key
            }
            key == "." -> {
                val num = currentNumber(expr)
                if ('.' in num) expr else expr + (if (num.isEmpty()) "0." else ".")
            }
            key.length == 1 && key[0].isDigit() -> {
                val num = currentNumber(expr)
                val dot = num.indexOf('.')
                when {
                    dot >= 0 && num.length - dot > 2 -> expr                 // max 2 decimals
                    num == "0" -> expr.dropLast(1) + key                    // no leading zeros
                    num.length >= 10 -> expr
                    else -> expr + key
                }
            }
            else -> expr
        }
    }

    fun backspace(expr: String) = expr.dropLast(1)

    private fun currentNumber(expr: String) = expr.takeLastWhile { it !in OPS }

    /** Result in paise, or null if empty / invalid / ≤ 0 / division by zero / too large. A trailing operator is ignored. */
    fun evaluate(expr: String): Long? {
        val e = expr.trimEnd { it in OPS || it == '.' }
        if (e.isEmpty()) return null
        val tokens = Regex("""[+−×÷]|[0-9]+(?:\.[0-9]{0,2})?""").findAll(e).map { it.value }.toList()
        if (tokens.joinToString("") != e) return null
        // Pass 1: × and ÷ (paise × paise / 100)
        val terms = mutableListOf<Long>(); val addOps = mutableListOf<Char>()
        var acc = Money.parseToPaise(tokens[0]) ?: return null
        var i = 1
        while (i < tokens.size) {
            val op = tokens[i][0]; val v = Money.parseToPaise(tokens.getOrNull(i + 1) ?: return null) ?: return null
            when (op) {
                '×' -> acc = mulRound(acc, v) ?: return null
                '÷' -> { if (v == 0L) return null; acc = divRound(acc * 100, v) }
                else -> { terms += acc; addOps += op; acc = v }
            }
            if (kotlin.math.abs(acc) > MAX_PAISE) return null
            i += 2
        }
        terms += acc
        var total = terms[0]
        addOps.forEachIndexed { k, op -> total = if (op == '+') total + terms[k + 1] else total - terms[k + 1] }
        return total.takeIf { it in 1..MAX_PAISE }
    }

    private fun mulRound(a: Long, b: Long): Long? = runCatching { divRound(Math.multiplyExact(a, b), 100) }.getOrNull()
    private fun divRound(n: Long, d: Long): Long = (n * 2 + d) / (2 * d)
}
