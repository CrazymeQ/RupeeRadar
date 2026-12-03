package com.expensetracker.data.card

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.expensetracker.data.db.Direction
import com.expensetracker.money.Money
import java.io.File

/** Writes a card cycle as a simple A4 PDF with Android's own [PdfDocument] (no library). */
object StatementPdf {

    private const val W = 595; private const val H = 842; private const val M = 40f; private const val LINE = 16f

    fun write(file: File, title: String, summary: CardSummary, fmtDate: (Long) -> String) {
        val doc = PdfDocument()
        val text = Paint().apply { textSize = 10f; isAntiAlias = true }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        val head = Paint(bold).apply { textSize = 14f }
        var pageNo = 0
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, ++pageNo).create())
        var y = M + 10

        fun newPageIfNeeded() {
            if (y < H - M) return
            doc.finishPage(page)
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, ++pageNo).create()); y = M + 10
        }
        fun line(left: String, right: String = "", p: Paint = text) {
            newPageIfNeeded()
            page.canvas.drawText(left, M, y, p)
            if (right.isNotEmpty()) page.canvas.drawText(right, W - M - p.measureText(right), y, p)
            y += LINE
        }

        line(title, p = head)
        line("Cycle ${fmtDate(summary.cycle.start)} – ${fmtDate(summary.cycle.endInclusive)}")
        y += 6
        line("Charges", Money.format(summary.chargesPaise))
        line("Refunds / credits", "- " + Money.format(summary.creditsPaise))
        line("Billed (app)", Money.format(summary.billedPaise), bold)
        summary.bankStatement?.let { line("Statement total (bank)", Money.format(it.totalDuePaise), bold) }
        summary.mismatchPaise?.takeIf { it != 0L }?.let { line("Difference", Money.format(it)) }
        line("Payments received", Money.format(summary.paymentsPaise))
        y += 10
        line("Date", "Amount", bold)
        for (t in summary.items) {
            val sign = if (t.direction == Direction.DEBIT) "" else "- "
            line("${fmtDate(t.occurredAt)}   ${(t.merchant ?: "Unknown").take(48)}", sign + Money.format(t.amountPaise))
        }
        doc.finishPage(page)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }
}
