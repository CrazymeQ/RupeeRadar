package com.expensetracker.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class MerchantAliasesTest {

    @Test fun parse_cleansAliasesAndSkipsCommentsAndIdentity() {
        val m = MerchantAliases.parse(listOf(
            "alias,merchant_key", "# comment", "", "Bundl Technologies Pvt Ltd,swiggy", "uber,uber", "Blink Commerce,Blinkit"
        ))
        assertEquals(mapOf("bundl" to "swiggy", "blink commerce" to "blinkit"), m)
    }

    @Test fun assetSeed_hasSpecExamples() {
        val m = MerchantAliases.parse(File("src/main/assets/merchant_aliases.csv").readLines())
        assertEquals("blinkit", m["blink commerce"])
        assertEquals("swiggy", m["bundl"])
        assertFalse(m.isEmpty())
    }

    /** v1 USER_TAUGHT patterns (raw merchant text) → merchant keys, as MerchantSetup does. */
    @Test fun v1RulePatterns_mapToMerchantKeys() {
        val aliases = MerchantAliases.parse(File("src/main/assets/merchant_aliases.csv").readLines())
        fun key(p: String) = MerchantNormalizer.normalize(p, null, aliases).key
        assertEquals("swiggy", key("Swiggy"))
        assertEquals("swiggy", key("BUNDL TECHNOLOGIES PRIVATE LIMITED"))
        assertEquals("zomato", key("ZOMATO MEDIA PVT LTD"))
        assertEquals("ramesh kirana store", key("Ramesh Kirana Store"))
    }
}
