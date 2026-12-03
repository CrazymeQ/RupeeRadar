package com.expensetracker.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

/**
 * Runs every SMS / notification fixture in `src/test/resources/sms_fixtures/`
 * through [TransactionParser]. One test per file.
 *
 * Fixture format (plain text — org.json is not available in JVM unit tests):
 * ```
 * id: hdfc_debit_at_merchant
 * sender: JD-HDFCBK
 * source: SMS                 # SMS | NOTIFICATION
 * expect: SUCCESS             # SUCCESS | REJECTED
 * direction: DEBIT            # DEBIT | CREDIT          (SUCCESS only)
 * amount_paise: 50000         # integer paise           (SUCCESS only)
 * merchant_contains: Swiggy   # optional, case-insensitive
 * account_tail: 4321          # optional
 * ref_no: 401234567890       # optional; "-" = must be null
 * kind: CC_BILL_PAYMENT       # optional TxnKindDetector type; "-" = no override
 * failure: FAILED             # optional FAILED | REVERSED; "-" = none
 * counterpart_tail: 123       # optional; own-account transfer "& Acct XX123 credited"
 * known_gap: reason           # optional — skipped, documents a parser gap
 * ---
 * <message body, may span several lines>
 * ```
 *
 * Every parsing bug fixed must add a fixture here (see CLAUDE.md).
 */
@RunWith(Parameterized::class)
class SmsFixtureTest(private val fixture: SmsFixture) {

    @Test
    fun parsesAsExpected() {
        assumeFalse("known gap: ${fixture.knownGap}", fixture.knownGap != null)

        val result = TransactionParser().parse(
            body       = fixture.body,
            sender     = fixture.sender,
            receivedAt = RECEIVED_AT,
            source     = fixture.source
        )

        if (fixture.expect == "REJECTED") {
            assertTrue(
                "[${fixture.id}] expected REJECTED but parsed: $result",
                result is ParseResult.Rejected
            )
            return
        }

        assertTrue(
            "[${fixture.id}] expected SUCCESS but got: $result",
            result is ParseResult.Success
        )
        val tx = (result as ParseResult.Success).candidate

        fixture.direction?.let { dir ->
            assertEquals("[${fixture.id}] direction", dir == "DEBIT", tx.isExpense)
        }
        fixture.amountPaise?.let { paise ->
            assertEquals("[${fixture.id}] amount (paise)", paise, tx.amountPaise)
        }
        fixture.merchantContains?.let { m ->
            assertTrue(
                "[${fixture.id}] merchant should contain '$m' but was '${tx.merchant}'",
                tx.merchant?.contains(m, ignoreCase = true) == true
            )
        }
        fixture.accountTail?.let { tail ->
            assertEquals("[${fixture.id}] account tail", tail, tx.accountTail)
        }
        fixture.refNo?.let { ref ->
            assertEquals("[${fixture.id}] ref no", ref.takeIf { it != "-" }, tx.refNo)
        }
        val d = TxnKindDetector.detect(tx.rawBody, tx.isExpense)
        fixture.kind?.let { k ->
            assertEquals("[${fixture.id}] kind", k.takeIf { it != "-" }, d.type?.name)
        }
        fixture.failure?.let { f ->
            assertEquals("[${fixture.id}] failure", f.takeIf { it != "-" }, d.failure?.name)
        }
        fixture.counterpartTail?.let { c ->
            assertEquals("[${fixture.id}] counterpart tail", c, d.counterpartTail)
        }
    }

    companion object {
        /** Fixed receive time so results are deterministic. */
        private const val RECEIVED_AT = 1_700_000_000_000L

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun fixtures(): List<SmsFixture> {
            val dir = SmsFixtureTest::class.java.classLoader!!
                .getResource("sms_fixtures")
                ?.let { File(it.toURI()) }
                ?: error("sms_fixtures resource folder not found")
            val files = dir.listFiles { f -> f.extension == "txt" }.orEmpty().sortedBy { it.name }
            check(files.isNotEmpty()) { "No fixtures in $dir" }
            return files.map { SmsFixture.parse(it.readText(Charsets.UTF_8), it.name) }
        }
    }
}

/** One parsed fixture file. See [SmsFixtureTest] for the format. */
data class SmsFixture(
    val id: String,
    val sender: String?,
    val source: String,
    val expect: String,
    val direction: String?,
    val amountPaise: Long?,
    val merchantContains: String?,
    val accountTail: String?,
    val knownGap: String?,
    val body: String,
    val refNo: String? = null,
    val kind: String? = null,
    val failure: String? = null,
    val counterpartTail: String? = null
) {
    override fun toString() = id

    companion object {
        private const val SEPARATOR = "\n---\n"

        fun parse(text: String, fileName: String): SmsFixture {
            val normalized = text.replace("\r\n", "\n")
            val split = normalized.indexOf(SEPARATOR)
            require(split >= 0) { "$fileName: missing '---' separator" }

            val headers = normalized.substring(0, split).lines()
                .map { it.substringBefore('#').trim() }
                .filter { it.isNotEmpty() }
                .associate { line ->
                    val key = line.substringBefore(':').trim()
                    require(line.contains(':')) { "$fileName: bad header line '$line'" }
                    key to line.substringAfter(':').trim()
                }
            val body = normalized.substring(split + SEPARATOR.length).trimEnd('\n')

            val expect = headers["expect"] ?: error("$fileName: missing 'expect'")
            require(expect == "SUCCESS" || expect == "REJECTED") { "$fileName: bad expect '$expect'" }
            headers["direction"]?.let {
                require(it == "DEBIT" || it == "CREDIT") { "$fileName: bad direction '$it'" }
            }

            return SmsFixture(
                id               = headers["id"] ?: fileName.removeSuffix(".txt"),
                sender           = headers["sender"],
                source           = headers["source"] ?: "SMS",
                expect           = expect,
                direction        = headers["direction"],
                amountPaise      = headers["amount_paise"]?.toLong(),
                merchantContains = headers["merchant_contains"],
                accountTail      = headers["account_tail"],
                knownGap         = headers["known_gap"],
                body             = body,
                refNo            = headers["ref_no"],
                kind             = headers["kind"],
                failure          = headers["failure"],
                counterpartTail  = headers["counterpart_tail"]
            )
        }
    }
}
