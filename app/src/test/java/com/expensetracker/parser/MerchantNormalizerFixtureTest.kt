package com.expensetracker.parser

import com.expensetracker.sms.MerchantDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

/**
 * One test per line of `merchant_fixtures/cases.txt`, using the real alias and
 * dictionary assets. Every normalisation bug fixed adds a line.
 */
@RunWith(Parameterized::class)
class MerchantNormalizerFixtureTest(
    private val name: String,
    private val raw: String?,
    private val body: String?,
    private val expectedKey: String?,
    private val expectedP2p: Boolean
) {
    companion object {
        private val aliases = MerchantAliases.parse(File("src/main/assets/merchant_aliases.csv").readLines())
        private val dict    = MerchantDictionary.fromLines(File("src/main/assets/merchant_dictionary.csv").readLines())

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any?>> {
            val text = MerchantNormalizerFixtureTest::class.java.classLoader!!
                .getResource("merchant_fixtures/cases.txt")!!.readText()
            return text.lines()
                .filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
                .map { line ->
                    val p = line.split('|').map { it.trim() }
                    require(p.size == 4) { "bad fixture line: $line" }
                    arrayOf<Any?>(
                        "${p[0].ifEmpty { "<none>" }} → ${p[2]}",
                        p[0].ifEmpty { null }, p[1].ifEmpty { null },
                        p[2].takeUnless { it == "-" }, p[3].toBooleanStrict()
                    )
                }
        }
    }

    @Test fun normalizes() {
        val r = MerchantNormalizer.normalize(raw, body, aliases) { dict.isKnown(it) }
        assertEquals("key", expectedKey, r.key)
        assertEquals("p2p", expectedP2p, r.isP2p)
    }
}

class MerchantNormalizerFixtureCountTest {
    @Test fun atLeast40Cases() {
        assertTrue(MerchantNormalizerFixtureTest.cases().size >= 40)
    }
}
