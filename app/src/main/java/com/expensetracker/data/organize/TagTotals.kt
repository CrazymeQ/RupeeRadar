package com.expensetracker.data.organize

/** Spend per tag (spec Phase 6). A row with two tags counts for both. Pure; paise only. */
object TagTotals {
    data class Tag(val name: String, val totalPaise: Long, val count: Int, val lastAt: Long)

    /** [rows]: stored tags ("trip,goa") with the row's counted spend and date. Case-insensitive; biggest first. */
    fun compute(rows: List<Triple<String?, Long, Long>>): List<Tag> =
        rows.flatMap { (tags, paise, at) -> split(tags).map { Triple(it, paise, at) } }
            .groupBy { it.first.lowercase() }
            .map { (_, r) -> Tag(r.first().first, r.sumOf { it.second }, r.size, r.maxOf { it.third }) }
            .sortedByDescending { it.totalPaise }

    fun split(tags: String?): List<String> = tags.orEmpty().split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
}
