package com.expensetracker.data.usecase

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.SplitRules.Part
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitRulesTest {

    private val parent = TransactionEntity(
        id = 7, rawSource = "SMS", rawSender = "HDFCBK", rawBody = "b", amountPaise = 100_000L,
        occurredAt = 1L, merchant = "Amazon", accountTail = "1", categoryId = 1L, confidence = 0.9f,
        needsReview = true, direction = Direction.DEBIT, type = TxnType.EXPENSE, hash = "ph",
        linkedTxnId = 3L, recurringId = 4L
    )

    @Test fun validate_requiresExactSum() {
        assertNull(SplitRules.validate(100_000, listOf(Part(60_000, 1), Part(40_000, 2))))
        assertNotNull(SplitRules.validate(100_000, listOf(Part(60_000, 1), Part(39_999, 2))))
        assertNotNull(SplitRules.validate(100_000, listOf(Part(60_000, 1), Part(40_001, 2))))
    }

    @Test fun validate_requiresTwoPositiveParts() {
        assertNotNull(SplitRules.validate(100_000, listOf(Part(100_000, 1))))
        assertNotNull(SplitRules.validate(100_000, listOf(Part(100_000, 1), Part(0, 2))))
    }

    @Test fun remainder_isSigned() {
        assertEquals(1L, SplitRules.remainder(100, listOf(Part(60, null), Part(39, null))))
        assertEquals(-1L, SplitRules.remainder(100, listOf(Part(60, null), Part(41, null))))
    }

    @Test fun buildChildren_inheritsAndMarksUserEdited() {
        val kids = SplitRules.buildChildren(parent, listOf(Part(60_000, 1), Part(40_000, 2, "gift")))
        assertEquals(2, kids.size)
        assertEquals(100_000L, kids.sumOf { it.amountPaise })
        kids.forEach {
            assertEquals(0L, it.id); assertEquals(7L, it.parentId); assertTrue(it.isUserEdited)
            assertEquals(CategorizedBy.USER_MANUAL, it.categorizedBy); assertNull(it.linkedTxnId); assertNull(it.recurringId)
            assertEquals(parent.occurredAt, it.occurredAt); assertEquals(parent.type, it.type)
        }
        assertEquals("hashes must be unique", 2, kids.map { it.hash }.toSet().size)
        assertEquals("gift", kids[1].note)
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildChildren_rejectsInvalidSplit() {
        SplitRules.buildChildren(parent, listOf(Part(1, 1), Part(1, 2)))
    }
}
