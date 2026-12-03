package com.expensetracker.parser

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest

/** The paise hash must equal the v1 Double hash so existing rows still dedupe. */
class HashComputerTest {

    private fun v1Hash(amount: Double, ts: Long, tail: String?, merchant: String?): String {
        val minute = ts / 60_000L
        val input  = "%.2f|%d|%s|%s".format(amount, minute, tail?.trim() ?: "", merchant?.trim()?.lowercase() ?: "")
        return MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    @Test fun paiseHash_matchesV1Format() {
        val ts = 1_700_000_123_456L
        for ((rupees, paise) in listOf(500.0 to 50_000L, 1234.56 to 123_456L, 0.5 to 50L, 123456.78 to 12_345_678L)) {
            assertEquals(v1Hash(rupees, ts, "4321", "Swiggy"), HashComputer.compute(paise, ts, "4321", "Swiggy"))
        }
    }
}
