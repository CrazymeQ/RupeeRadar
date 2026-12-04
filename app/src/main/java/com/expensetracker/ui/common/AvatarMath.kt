package com.expensetracker.ui.common

/** Pure helpers for merchant avatars (Phase 7). */
object AvatarMath {
    /** Up to two letters: "Swiggy" → "SW", "Big Bazaar" → "BB", "₹ 7-Eleven" → "7E", "" → "?". */
    fun initials(name: String?): String {
        val words = name.orEmpty().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        return when {
            words.isEmpty() -> "?"
            words.size == 1 -> words[0].take(2).uppercase()
            else            -> (words[0].take(1) + words[1].take(1)).uppercase()
        }
    }

    /** Stable palette slot for a merchant key (FNV-1a, so it never changes between runs or devices). */
    fun colorIndex(key: String?, paletteSize: Int): Int {
        if (paletteSize <= 0) return 0
        var h = 0x811C9DC5.toInt()
        key.orEmpty().lowercase().forEach { c -> h = (h xor c.code) * 0x01000193 }
        return ((h.toLong() and 0xFFFFFFFFL) % paletteSize).toInt()
    }
}
