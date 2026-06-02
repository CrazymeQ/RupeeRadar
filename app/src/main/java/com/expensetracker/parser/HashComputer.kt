package com.expensetracker.parser

import java.security.MessageDigest

/**
 * Computes the dedup hash for a transaction candidate.
 *
 * Formula (§6 step 7):
 *   sha256( amount | minuteBucket | accountTail | merchant )
 *
 * Using a minute bucket (floor(epochMillis / 60_000)) rather than the
 * exact timestamp means two SMS about the same transaction arriving
 * within 60 seconds collapse to a single row — which is the desired
 * behaviour for duplicate notification + SMS pairs.
 *
 * Null fields contribute an empty string so the hash is still deterministic.
 *
 * No Android imports — uses java.security.MessageDigest (standard JVM).
 */
object HashComputer {

    fun compute(
        amount: Double,
        occurredAt: Long,
        accountTail: String?,
        merchant: String?
    ): String {
        val minuteBucket = occurredAt / 60_000L
        // Amount formatted to 2 d.p. so 500.0 and 500.00 produce the same hash
        val input = "%.2f|%d|%s|%s".format(
            amount,
            minuteBucket,
            accountTail?.trim() ?: "",
            merchant?.trim()?.lowercase() ?: ""
        )
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes  = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
