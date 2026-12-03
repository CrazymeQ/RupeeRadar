package com.expensetracker.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {

    @Test fun parse_wholeRupees() = assertEquals(50_000L, Money.parseToPaise("500"))
    @Test fun parse_twoDecimals() = assertEquals(50_050L, Money.parseToPaise("500.50"))
    @Test fun parse_oneDecimal() = assertEquals(50L, Money.parseToPaise("0.5"))
    @Test fun parse_leadingDot() = assertEquals(75L, Money.parseToPaise(".75"))
    @Test fun parse_indianGrouping() = assertEquals(12_345_678L, Money.parseToPaise("1,23,456.78"))
    @Test fun parse_westernGrouping() = assertEquals(123_456_700L, Money.parseToPaise("1,234,567"))
    @Test fun parse_extraDecimalsTruncated() = assertEquals(1_099L, Money.parseToPaise("10.999"))
    @Test fun parse_noFloatError() = assertEquals(29L, Money.parseToPaise("0.29"))   // 0.29*100 = 28.999… as a Double
    @Test fun parse_trimsSpaces() = assertEquals(100L, Money.parseToPaise("  1  "))
    @Test fun parse_blank() = assertNull(Money.parseToPaise(""))
    @Test fun parse_dotOnly() = assertNull(Money.parseToPaise("."))
    @Test fun parse_negative() = assertNull(Money.parseToPaise("-5"))
    @Test fun parse_letters() = assertNull(Money.parseToPaise("12a"))

    @Test fun format_whole() = assertEquals("₹500", Money.format(50_000))
    @Test fun format_withPaise() = assertEquals("₹500.05", Money.format(50_005))
    @Test fun format_lakh() = assertEquals("₹1,23,456.78", Money.format(12_345_678))
    @Test fun format_crore() = assertEquals("₹1,00,00,000", Money.format(1_000_000_000))
    @Test fun format_zero() = assertEquals("₹0", Money.format(0))
    @Test fun format_negative() = assertEquals("-₹1,200", Money.format(-120_000))

    @Test fun compact_small() = assertEquals("₹950", Money.formatCompact(95_000))
    @Test fun compact_thousands() = assertEquals("₹1.2K", Money.formatCompact(123_456))
    @Test fun compact_lakh() = assertEquals("₹1.2L", Money.formatCompact(12_345_678))
    @Test fun compact_crore() = assertEquals("₹3.4Cr", Money.formatCompact(3_456_789_000))
    @Test fun compact_truncatesNotRounds() = assertEquals("₹9.9K", Money.formatCompact(999_999))

    @Test fun plainRupees() = assertEquals("500.00", Money.toPlainRupees(50_000))
    @Test fun plainRupees_paise() = assertEquals("0.01", Money.toPlainRupees(1))
    @Test fun groupIndian_short() = assertEquals("999", Money.groupIndian(999))
    @Test fun groupIndian_long() = assertEquals("12,34,567", Money.groupIndian(1_234_567))
}
