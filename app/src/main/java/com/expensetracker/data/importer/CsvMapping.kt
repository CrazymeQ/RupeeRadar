package com.expensetracker.data.importer

import com.expensetracker.data.db.Direction
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Which column is what (column indexes; -1 = none), plus how the amount's
 * direction is shown. Guessed from the header, then adjustable on screen. Pure.
 */
data class CsvMapping(
    val date: Int = -1,
    val description: Int = -1,
    val amount: Int = -1,
    val debit: Int = -1,
    val credit: Int = -1,
    val drCr: Int = -1,
    val refNo: Int = -1,
    val amountMode: AmountMode = AmountMode.SIGNED
) {
    enum class AmountMode {
        /** One amount column: negative = money out. */
        SIGNED,
        /** One amount column, every row is money out (card exports). */
        ALL_SPENDING,
        /** Separate withdrawal / deposit columns. */
        SPLIT,
        /** One amount column plus a "Dr / Cr" column. */
        DR_CR_COLUMN
    }

    val isComplete: Boolean get() = date >= 0 && when (amountMode) {
        AmountMode.SPLIT -> debit >= 0 || credit >= 0
        AmountMode.DR_CR_COLUMN -> amount >= 0 && drCr >= 0
        else -> amount >= 0
    }

    companion object {
        fun guess(header: List<String>): CsvMapping {
            fun find(vararg re: String) = header.indexOfFirst { h -> re.any { Regex("(?i)$it").containsMatchIn(h) } }
            val debit = find("""withdraw""", """\bdebit\b""", """\bdr\.?\s*amount""", """paid\s*out""")
            val credit = find("""deposit""", """\bcredit\b""", """\bcr\.?\s*amount""", """paid\s*in""")
            val amount = find("""^\s*amount""", """amount\s*\(""", """\bamt\b""", """transaction\s*amount""", """amount""")
                .takeIf { it != debit && it != credit } ?: -1
            val drCr = find("""^\s*(dr\s*/\s*cr|cr\s*/\s*dr|type|txn\s*type)\s*$""")
            return CsvMapping(
                date = find("""txn\s*date""", """transaction\s*date""", """^\s*date""", """value\s*date""", """date"""),
                description = find("""narration""", """description""", """particulars""", """remarks""", """details""", """merchant"""),
                amount = amount, debit = debit, credit = credit, drCr = drCr,
                refNo = find("""ref""", """chq""", """cheque""", """utr"""),
                amountMode = when {
                    debit >= 0 || credit >= 0 -> AmountMode.SPLIT
                    drCr >= 0 && amount >= 0 -> AmountMode.DR_CR_COLUMN
                    else -> AmountMode.SIGNED
                }
            )
        }
    }
}

/** One statement line, ready to import. Amount in paise, always positive. */
data class ImportRow(
    val occurredAt: Long, val amountPaise: Long, val direction: Direction,
    val description: String?, val refNo: String?
)

/** Applies a [CsvMapping] to rows. Rows that can't be read are counted with a reason. Pure. */
object CsvRowMapper {

    data class Result(val rows: List<ImportRow>, val skipped: Int, val errors: List<String>)

    private val FORMATS = listOf(
        "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yy", "dd-MM-yy", "dd MMM yyyy", "dd-MMM-yyyy", "dd-MMM-yy",
        "dd MMM yy", "d/M/yyyy", "d-M-yyyy", "MM/dd/yyyy", "dd.MM.yyyy", "yyyy-MM-dd HH:mm:ss", "dd/MM/yyyy HH:mm:ss", "dd-MM-yyyy HH:mm"
    )

    fun parseDate(s: String): Long? {
        val t = s.trim()
        if (t.isEmpty()) return null
        for (f in FORMATS) {
            val fmt = SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }
            val pos = java.text.ParsePosition(0)
            val d = fmt.parse(t, pos) ?: continue
            // "yyyy" happily reads "26" as the year 26 AD: try the next format.
            if (java.util.Calendar.getInstance().apply { time = d }.get(java.util.Calendar.YEAR) < 1990) continue
            if (pos.index == t.length || (pos.index >= t.length - 9 && !f.contains("HH"))) return d.time + if (f.contains("HH")) 0 else 12 * 3_600_000L
        }
        return null
    }

    /** "₹1,234.50", "(1,234.50)", "-1234.5", "1,234.50 Dr" → signed paise (negative = out). */
    fun parseAmount(s: String): Long? {
        var t = s.trim().replace("₹", "").replace(Regex("(?i)\\b(rs\\.?|inr)"), "").replace(",", "").replace(" ", "")
        if (t.isEmpty() || t == "-") return null
        var sign = 1
        if (t.startsWith("(") && t.endsWith(")")) { sign = -1; t = t.substring(1, t.length - 1) }
        when {
            t.endsWith("Dr", true) -> { sign = -1; t = t.dropLast(2) }
            t.endsWith("Cr", true) -> t = t.dropLast(2)
        }
        if (t.startsWith("-")) { sign = -sign; t = t.drop(1) } else if (t.startsWith("+")) t = t.drop(1)
        val paise = com.expensetracker.money.Money.parseToPaise(t) ?: return null
        return sign * paise
    }

    fun map(table: CsvTable, m: CsvMapping): Result {
        val rows = mutableListOf<ImportRow>(); val errors = mutableListOf<String>(); var skipped = 0
        table.rows.forEachIndexed { i, r ->
            fun cell(c: Int) = if (c >= 0) r.getOrElse(c) { "" } else ""
            val date = parseDate(cell(m.date))
            val signed: Long? = when (m.amountMode) {
                CsvMapping.AmountMode.SIGNED -> parseAmount(cell(m.amount))
                CsvMapping.AmountMode.ALL_SPENDING -> parseAmount(cell(m.amount))?.let { -kotlin.math.abs(it) }
                CsvMapping.AmountMode.SPLIT -> {
                    val out = parseAmount(cell(m.debit))?.let { kotlin.math.abs(it) } ?: 0
                    val inn = parseAmount(cell(m.credit))?.let { kotlin.math.abs(it) } ?: 0
                    when { out > 0 -> -out; inn > 0 -> inn; else -> null }
                }
                CsvMapping.AmountMode.DR_CR_COLUMN -> parseAmount(cell(m.amount))?.let { a ->
                    if (cell(m.drCr).trim().lowercase().let { it.startsWith("d") || it == "debit" }) -kotlin.math.abs(a) else kotlin.math.abs(a)
                }
            }
            if (date == null || signed == null || signed == 0L) {
                skipped++
                if (errors.size < 5) errors += "Row ${i + 1}: " + if (date == null) "date '${cell(m.date)}' not understood" else "no amount"
                return@forEachIndexed
            }
            rows += ImportRow(date, kotlin.math.abs(signed), if (signed < 0) Direction.DEBIT else Direction.CREDIT,
                cell(m.description).ifBlank { null }, cell(m.refNo).ifBlank { null }?.takeIf { it.any(Char::isDigit) })
        }
        return Result(rows, skipped, errors)
    }
}
