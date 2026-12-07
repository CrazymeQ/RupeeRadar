package com.expensetracker.data.filter

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchSuggestionsTest {
    private val terms = listOf(
        SearchTerm("Swiggy", "Name", 40), SearchTerm("Swiggy Instamart", "Name", 5), SearchTerm("Big Swing Cafe", "Name", 90),
        SearchTerm("Amazon", "Name", 7), SearchTerm("Credit card", "Paid by", 100),
    )
    private fun fills(q: String) = SearchSuggestions.of(q, terms).map { it.fill }

    @Test fun `half a name suggests matches, beginnings first then most used`() {
        assertEquals(listOf("Swiggy", "Swiggy Instamart", "Big Swing Cafe"), fills("swi"))
        assertEquals(listOf("Swiggy Instamart"), fills("insta"))
        assertEquals(listOf("Amazon"), fills("maz"))
    }

    @Test fun `too short, unknown or already complete suggests nothing new`() {
        assertEquals(emptyList<String>(), fills("s"))
        assertEquals(emptyList<String>(), fills("zzz"))
        assertEquals(listOf("Swiggy Instamart"), fills("Swiggy"))
    }

    @Test fun `later words complete while earlier ones are kept`() {
        assertEquals(listOf("swiggy Credit card"), fills("swiggy cred"))
    }
}
