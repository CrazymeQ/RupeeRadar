package com.expensetracker.parser

import com.expensetracker.money.Money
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
        amountPaise: Long,
        occurredAt: Long,
        accountTail: String?,
        merchant: String?
    ): String {
        val minuteBucket = occurredAt / 60_000L
        // Amount as "500.00" — identical to the v1 "%.2f" rupee text, so hashes of
        // rows stored before the paise migration still match.
        val input = "%s|%d|%s|%s".format(
            Money.toPlainRupees(amountPaise),
            minuteBucket,
            accountTail?.trim() ?: "",
            merchant?.trim()?.lowercase() ?: ""
        )
        return sha256(input)
    }

    /** Identity of one received message (for "deleted — don't re-import"). */
    fun messageHash(source: String, sender: String?, body: String): String =
        sha256("$source|${sender?.trim().orEmpty()}|${body.trim()}")

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes  = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
