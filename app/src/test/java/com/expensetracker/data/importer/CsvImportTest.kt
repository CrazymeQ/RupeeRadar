package com.expensetracker.data.importer

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImportTest {

    private val hdfc = """
        HDFC BANK Ltd.,,,,,,
        Account No : XXXX4321,,,,,,
        Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
        01/07/26,UPI-SWIGGY-swiggy@icici,401234567890,01/07/26,450.00,,"1,00,000.00"
        02/07/26,"NEFT CR-ACME, SALARY",N1234,02/07/26,,"1,25,000.00","2,19,070.00"
        bad,row,,,,,
    """.trimIndent()

    @Test fun findsHeaderAfterPreambleAndGuessesSplitColumns() {
        val t = CsvTable.parse(hdfc)
        assertEquals("Date", t.header[0]); assertEquals(3, t.rows.size)
        val m = CsvMapping.guess(t.header)
        assertEquals(CsvMapping(date = 0, description = 1, debit = 4, credit = 5, refNo = 2, amountMode = CsvMapping.AmountMode.SPLIT), m.copy(amount = -1, drCr = -1))
        val r = CsvRowMapper.map(t, m)
        assertEquals(2, r.rows.size); assertEquals(1, r.skipped)
        assertEquals(45_000L, r.rows[0].amountPaise); assertEquals(Direction.DEBIT, r.rows[0].direction)
        assertEquals(12_500_000L, r.rows[1].amountPaise); assertEquals(Direction.CREDIT, r.rows[1].direction)
        assertEquals("NEFT CR-ACME, SALARY", r.rows[1].description); assertEquals("401234567890", r.rows[0].refNo)
    }

    @Test fun signedAndDrCrAmounts() {
        assertEquals(-123_450L, CsvRowMapper.parseAmount("(1,234.50)"))
        assertEquals(-123_450L, CsvRowMapper.parseAmount("1,234.50 Dr"))
        assertEquals(123_450L, CsvRowMapper.parseAmount("₹1,234.50"))
        assertEquals(-50L, CsvRowMapper.parseAmount("-0.50"))
        assertNull(CsvRowMapper.parseAmount(""))
        val t = CsvTable.parse("Txn Date;Description;Amount;Dr/Cr\n05-Jul-2026;Zomato;250.00;DR\n06-Jul-2026;Refund;100;CR")
        val m = CsvMapping.guess(t.header)
        assertEquals(CsvMapping.AmountMode.DR_CR_COLUMN, m.amountMode)
        assertEquals(listOf(Direction.DEBIT, Direction.CREDIT), CsvRowMapper.map(t, m).rows.map { it.direction })
    }

    @Test fun dates() {
        listOf("05/07/2026", "05-07-26", "2026-07-05", "05 Jul 2026", "05-Jul-26", "2026-07-05 10:30:00").forEach {
            assertTrue(it, CsvRowMapper.parseDate(it) != null)
        }
        assertNull(CsvRowMapper.parseDate("32/13/2026"))
        val y = java.util.Calendar.getInstance().apply { timeInMillis = CsvRowMapper.parseDate("01/07/26")!! }
        assertEquals(2026, y.get(java.util.Calendar.YEAR)); assertEquals(6, y.get(java.util.Calendar.MONTH))
    }

    private fun tx(id: Long, paise: Long, at: Long, ref: String? = null, acc: Long? = 1) = TransactionEntity(
        id = id, rawSource = "SMS", rawSender = "X", rawBody = "b", amountPaise = paise, occurredAt = at, merchant = null,
        accountTail = null, accountId = acc, categoryId = null, confidence = 1f, needsReview = false,
        direction = Direction.DEBIT, type = TxnType.EXPENSE, hash = "h$id", refNo = ref)

    @Test fun dedupByRefThenDayAmountAndEachMatchUsedOnce() {
        val day = CsvRowMapper.parseDate("05/07/2026")!!
        val rows = listOf(
            ImportRow(day, 45_000, Direction.DEBIT, "Swiggy", "401234567890"),
            ImportRow(day, 9_900, Direction.DEBIT, "Coffee", null),
            ImportRow(day, 9_900, Direction.DEBIT, "Coffee", null),        // second identical coffee is real
            ImportRow(day, 9_900, Direction.CREDIT, "Refund", null)
        )
        val existing = listOf(tx(1, 45_000, day - 3 * 86_400_000L, ref = "401234567890"), tx(2, 9_900, day + 3_600_000))
        assertEquals(listOf("Coffee", "Refund"), ImportDedup.newRows(rows, existing, 1).map { it.description })
        // Different account → not the same payment.
        assertEquals(3, ImportDedup.newRows(rows.drop(1), listOf(tx(2, 9_900, day, acc = 7)), 1).size)
    }
}
