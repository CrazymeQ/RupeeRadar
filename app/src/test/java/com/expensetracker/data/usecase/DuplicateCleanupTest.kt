package com.expensetracker.data.usecase

import com.expensetracker.data.db.SameMessagePair
import org.junit.Assert.assertEquals
import org.junit.Test

class DuplicateCleanupTest {
    private fun p(a: Long, b: Long, ae: Boolean = false, be: Boolean = false) = SameMessagePair(a, b, ae, be)

    @Test fun keepsOlderByDefault() =
        assertEquals(mapOf(2L to 1L), DuplicateCleanup.plan(listOf(p(1, 2))))

    @Test fun keepsNewerWhenOnlyNewerWasEdited() =
        assertEquals(mapOf(1L to 2L), DuplicateCleanup.plan(listOf(p(1, 2, be = true))))

    @Test fun keepsBothWhenBothEdited() =
        assertEquals(emptyMap<Long, Long>(), DuplicateCleanup.plan(listOf(p(1, 2, ae = true, be = true))))

    @Test fun tripleCopiesKeepOne() =
        assertEquals(mapOf(2L to 1L, 3L to 1L), DuplicateCleanup.plan(listOf(p(1, 2), p(1, 3), p(2, 3))))

    @Test fun tripleWithEditedMiddleKeepsMiddle() {
        val plan = DuplicateCleanup.plan(listOf(p(1, 2, be = true), p(1, 3), p(2, 3, ae = true)))
        assertEquals(setOf(1L, 3L), plan.keys)
        assertEquals(2L, plan[3L])
    }
}
