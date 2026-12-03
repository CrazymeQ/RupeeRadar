package com.expensetracker.ui.util

import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.usecase.LearnCategoryUseCase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LabelsTest {

    @Test fun categoryReason() {
        assertEquals("Your rule", Labels.categoryReason(CategorizedBy.USER_RULE, 1f, true, false))
        assertEquals("Dictionary", Labels.categoryReason(CategorizedBy.DICTIONARY, 1f, true, false))
        assertEquals("AI · 82%", Labels.categoryReason(CategorizedBy.MODEL, 0.823f, true, false))
        assertEquals("You chose this", Labels.categoryReason(CategorizedBy.USER_MANUAL, 1f, true, false))
        assertEquals("AI unsure (45%) — needs review", Labels.categoryReason(CategorizedBy.NONE, 0.45f, false, true))
    }

    @Test fun tags_normalize() {
        assertEquals("food,Trip", Labels.normalizeTags(" food, Trip ,FOOD,, "))
        assertNull(Labels.normalizeTags(" , "))
        assertEquals("food, Trip", Labels.displayTags("food,Trip"))
    }

    @Test fun transferBecomesExpenseWhenGivenARealCategory() {
        assertEquals(TxnType.EXPENSE,
            LearnCategoryUseCase.typeAfterCategory(TxnType.TRANSFER, Direction.DEBIT, "Groceries"))
        assertEquals(TxnType.INCOME,
            LearnCategoryUseCase.typeAfterCategory(TxnType.TRANSFER, Direction.CREDIT, "Salary"))
        assertEquals(TxnType.TRANSFER,
            LearnCategoryUseCase.typeAfterCategory(TxnType.TRANSFER, Direction.DEBIT, "Transfers - Personal"))
        assertEquals(TxnType.CC_BILL_PAYMENT,
            LearnCategoryUseCase.typeAfterCategory(TxnType.CC_BILL_PAYMENT, Direction.DEBIT, "Groceries"))
    }

    @Test fun badgeOnlyForNonSpendRows() {
        val posted = com.expensetracker.data.db.TxnStatus.POSTED
        assertEquals(null, Labels.badge(TxnType.EXPENSE, posted))
        assertEquals(null, Labels.badge(TxnType.INCOME, posted))
        assertEquals("Transfer", Labels.badge(TxnType.TRANSFER, posted))
        assertEquals("Card payment", Labels.badge(TxnType.CC_BILL_PAYMENT, posted))
        assertEquals("Investment", Labels.badge(TxnType.INVESTMENT, posted))
        assertEquals("Refund", Labels.badge(TxnType.REFUND, posted))
        assertEquals("Failed", Labels.badge(TxnType.EXPENSE, com.expensetracker.data.db.TxnStatus.FAILED))
        assertEquals("Reversed", Labels.badge(TxnType.EXPENSE, com.expensetracker.data.db.TxnStatus.REVERSED))
    }
}
