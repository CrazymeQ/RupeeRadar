package com.expensetracker.money

import com.expensetracker.money.Calculator.evaluate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    private fun type(keys: String) = keys.fold("") { e, k -> Calculator.press(e, k.toString()) }

    @Test fun precedenceAndDecimals() {
        assertEquals(1_550L, evaluate("10+2.75×2"))          // 10 + 5.50
        assertEquals(3_333L, evaluate("100÷3"))              // 33.33
        assertEquals(6_667L, evaluate("200÷3"))              // 66.67 (half up)
        assertEquals(12_000L, evaluate("250−130"))
        assertEquals(45_050L, evaluate("450.5"))
    }

    @Test fun invalidResults() {
        assertNull(evaluate("")); assertNull(evaluate("5÷0")); assertNull(evaluate("10−20")); assertNull(evaluate("0"))
    }

    @Test fun trailingOperatorIgnored() = assertEquals(1_000L, evaluate("10+"))

    @Test fun keypadRules() {
        assertEquals("12.5", type("12.5."))                   // one dot per number
        assertEquals("1.25", type("1.257"))                   // max 2 decimals
        assertEquals("7×", type("7+×"))                       // operator replaces operator
        assertEquals("", type("+"))                           // can't start with an operator
        assertEquals("5", type("05"))                         // no leading zero
        assertEquals("0.5", type(".5"))
        assertEquals("3+0.5", type("3+.5"))
    }
}
