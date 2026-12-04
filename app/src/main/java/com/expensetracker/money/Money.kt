package com.expensetracker.money

/**
 * Money helpers. All amounts in the app are `Long` paise (₹1 = 100 paise);
 * this is the only place that converts between text and paise.
 *
 * Pure Kotlin, no Android imports — unit-tested in `MoneyTest`.
 */
object Money {

    private val RUPEE_TEXT = Regex("""^\s*(\d[\d,]*)?(?:\.(\d{0,2})\d*)?\s*$""")

    /**
     * Parses a rupee string into paise without floating point.
     * Accepts Indian/Western comma grouping and 0–2 decimals ("1,23,456.78",
     * "500", "0.5", ".75"). Extra decimals are truncated. Returns null for
     * anything else, including negatives and blank input.
     */
    fun parseToPaise(text: String): Long? {
        val m = RUPEE_TEXT.matchEntire(text) ?: return null
        val wholeRaw = m.groupValues[1].replace(",", "")
        val fracRaw  = m.groupValues[2]
        if (wholeRaw.isEmpty() && fracRaw.isEmpty()) return null
        val whole = if (wholeRaw.isEmpty()) 0L else wholeRaw.toLongOrNull() ?: return null
        val frac  = fracRaw.padEnd(2, '0').toLong()
        if (whole > Long.MAX_VALUE / 100 - 1) return null
        return whole * 100 + frac
    }

    /**
     * Formats paise as Indian rupees: "₹1,23,456", or "₹1,23,456.78" when
     * there are paise. Negative values get a leading minus: "-₹500".
     */
    fun format(paise: Long): String {
        val sign  = if (paise < 0) "-" else ""
        val abs   = if (paise == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(paise)
        val whole = abs / 100
        val frac  = abs % 100
        val base  = "$sign₹${groupIndian(whole)}"
        return if (frac == 0L) base else base + "." + frac.toString().padStart(2, '0')
    }

    /**
     * Compact form for charts and small cards: "₹950", "₹1.2K", "₹45.6K",
     * "₹1.2L", "₹3.4Cr". One decimal, truncated (never rounds up past a limit).
     */
    fun formatCompact(paise: Long): String {
        val sign   = if (paise < 0) "-" else ""
        val rupees = kotlin.math.abs(paise) / 100
        return sign + when {
            rupees >= 1_00_00_000 -> "₹${oneDecimal(rupees, 1_00_00_000)}Cr"
            rupees >= 1_00_000    -> "₹${oneDecimal(rupees, 1_00_000)}L"
            rupees >= 1_000       -> "₹${oneDecimal(rupees, 1_000)}K"
            else                  -> "₹$rupees"
        }
    }

    /**
     * Lakh/crore form for headline numbers: "₹1.25L", "₹2L", "₹3.4Cr"; below
     * a lakh, whole rupees ("₹45,600"). Two decimals, truncated, trailing zeros dropped.
     */
    fun formatLakh(paise: Long): String {
        val sign   = if (paise < 0) "-" else ""
        val rupees = (kotlin.math.abs(paise) + 50) / 100
        fun two(unit: Long): String {
            val hundredths = rupees * 100 / unit
            val frac = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
            return "${hundredths / 100}" + if (frac.isEmpty()) "" else ".$frac"
        }
        return sign + when {
            rupees >= 1_00_00_000 -> "₹${two(1_00_00_000)}Cr"
            rupees >= 1_00_000    -> "₹${two(1_00_000)}L"
            else                  -> "₹${groupIndian(rupees)}"
        }
    }

    /** "1.2" for (1234, 1000) — integer arithmetic only. */
    private fun oneDecimal(value: Long, unit: Long): String {
        val tenths = value * 10 / unit
        return "${tenths / 10}.${tenths % 10}"
    }

    /** Indian digit grouping: 1234567 → "12,34,567". */
    fun groupIndian(value: Long): String {
        val s = value.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest  = s.dropLast(3)
        val groups = rest.reversed().chunked(2).joinToString(",").reversed()
        return "$groups,$last3"
    }

    /**
     * Paise → rupees as a Float, ONLY for handing values to chart libraries
     * at render time. Never store the result in state or the database.
     */
    fun toChartValue(paise: Long): Float = paise / 100f

    /** "500.00" — fixed two-decimal rupee text, used for hashes and CSV export. */
    fun toPlainRupees(paise: Long): String {
        val sign = if (paise < 0) "-" else ""
        val abs  = kotlin.math.abs(paise)
        return "$sign${abs / 100}.${(abs % 100).toString().padStart(2, '0')}"
    }
}
