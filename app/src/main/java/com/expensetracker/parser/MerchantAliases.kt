package com.expensetracker.parser

/** Parses `assets/merchant_aliases.csv` (`alias,merchant_key`). Pure — shared by seeding and tests. */
object MerchantAliases {

    /** Bump when the asset changes so existing installs re-seed. */
    const val ASSET_VERSION = 1
    const val ASSET = "merchant_aliases.csv"

    /** Alias (cleaned like merchant text) → merchant key. Blank and `#` lines are skipped. */
    fun parse(lines: List<String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("alias,")) continue
            val idx = line.lastIndexOf(',')
            if (idx < 1) continue
            val alias = MerchantNormalizer.cleanText(line.substring(0, idx)) ?: continue
            val key   = line.substring(idx + 1).trim().lowercase()
            if (key.isNotEmpty() && alias != key) out[alias] = key
        }
        return out
    }
}
