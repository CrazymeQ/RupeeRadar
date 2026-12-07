package com.expensetracker.data.filter

/** Something that exists in the user's entries and can be searched for. */
data class SearchTerm(val label: String, val kind: String, val count: Int)

/** [fill] is what the search box becomes when this is picked. */
data class Suggestion(val term: SearchTerm, val fill: String)

/** Completions for a half-typed search, from the user's own entries. Pure. */
object SearchSuggestions {
    private const val MIN_CHARS = 2

    fun of(query: String, terms: List<SearchTerm>, limit: Int = 5): List<Suggestion> {
        val typed = query.trim()
        val whole = ranked(typed, terms, limit).map { Suggestion(it, it.label) }
        if (whole.isNotEmpty() || ' ' !in typed) return whole
        // "swiggy cre": keep the earlier words and complete the last one.
        val head = typed.substringBeforeLast(' ').trim()
        return ranked(typed.substringAfterLast(' '), terms, limit).map { Suggestion(it, "$head ${it.label}") }
    }

    private fun ranked(typed: String, terms: List<SearchTerm>, limit: Int): List<SearchTerm> {
        val q = typed.lowercase()
        if (q.length < MIN_CHARS) return emptyList()
        return terms.mapNotNull { term ->
            val name = term.label.lowercase()
            val rank = when {
                name == q -> return@mapNotNull null // already typed in full
                name.startsWith(q) -> 0
                name.split(' ', '.', '-', '@', '•').any { it.startsWith(q) } -> 1
                q.length >= 3 && q in name -> 2
                else -> return@mapNotNull null
            }
            rank to term
        }.sortedWith(compareBy<Pair<Int, SearchTerm>> { it.first }.thenByDescending { it.second.count }.thenBy { it.second.label.lowercase() })
            .take(limit).map { it.second }
    }
}
