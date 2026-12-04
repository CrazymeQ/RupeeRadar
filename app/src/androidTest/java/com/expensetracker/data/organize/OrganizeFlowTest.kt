package com.expensetracker.data.organize

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.LedgerDirection
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.SpendRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.SplitRules
import com.expensetracker.data.usecase.TransactionEditor
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Phase 6 part B on a real (in-memory) database. */
@RunWith(AndroidJUnit4::class)
class OrganizeFlowTest {
    private lateinit var db: ExpenseDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var editor: TransactionEditor
    private lateinit var ledger: LedgerService
    private lateinit var spend: SpendRepository

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = ExpenseDatabase.buildInMemory(ctx)
        repo = TransactionRepository(db.transactionDao())
        editor = TransactionEditor(repo, RecurringRepository(db.recurringDao()), db.ignoredMessageDao(), db.ledgerDao())
        ledger = LedgerService(db.ledgerDao(), repo)
        spend = SpendRepository(db.spendDao())
    }

    @After fun tearDown() = db.close()

    private suspend fun tx(paise: Long, at: Long, dir: Direction = Direction.DEBIT, key: String = "dinner") = repo.getById(repo.insert(
        TransactionEntity(rawSource = "SMS", rawSender = "AX-HDFCBK", rawBody = "x", amountPaise = paise, occurredAt = at, merchant = key,
            merchantKey = key, accountTail = null, categoryId = null, confidence = 1f, needsReview = false, direction = dir,
            type = if (dir == Direction.DEBIT) TxnType.EXPENSE else TxnType.INCOME, hash = "h$key$at")))!!

    private suspend fun spent() = spend.rows(0, Long.MAX_VALUE).filter { it.kind == SpendView.KIND_SPEND }.sumOf { it.amountPaise }
    private suspend fun income() = spend.rows(0, Long.MAX_VALUE).filter { it.kind == SpendView.KIND_INCOME }.sumOf { it.amountPaise }

    @Test fun owedSplitPartIsLentNotSpendAndRepaymentIsNotIncome() = runTest {
        val dinner = tx(3_000_00, 1_000)
        assertEquals(3_000_00L, spent())
        assertNull(editor.split(dinner, listOf(SplitRules.Part(1_000_00, null), SplitRules.Part(2_000_00, null, owedBy = "Rahul"))))
        assertEquals(1_000_00L, spent())                          // my share only
        val entry = db.ledgerDao().getAll().single()
        assertEquals("Rahul", entry.person); assertEquals(LedgerDirection.LENT, entry.direction); assertEquals(2_000_00L, entry.amountPaise)

        val back = tx(2_000_00, 5_000, Direction.CREDIT, "rahul")
        assertEquals(2_000_00L, income())
        assertEquals(back.id, ledger.repaymentCandidates(entry).first().id)
        ledger.settle(entry, back, now = 6_000)
        assertEquals(0L, income())
        assertTrue(repo.getById(back.id)!!.isUserEdited)
        assertNotNull(db.ledgerDao().getAll().single().settledAt)
    }

    @Test fun resplitDropsOpenEntryButKeepsSettledOnes() = runTest {
        val dinner = tx(3_000_00, 1_000)
        editor.split(dinner, listOf(SplitRules.Part(1_000_00, null), SplitRules.Part(2_000_00, null, owedBy = "Rahul")))
        editor.split(repo.getById(dinner.id)!!, listOf(SplitRules.Part(1_500_00, null), SplitRules.Part(1_500_00, null)))
        assertTrue(db.ledgerDao().getAll().isEmpty())
        assertEquals(3_000_00L, spent())
    }

    @Test fun subCategoriesMoveRulesAndDelete() = runTest {
        val cats = CategoryRepository(db.categoryDao())
        val food = cats.insert(CategoryEntity(name = "Food", colorHex = "#000", iconKey = "food", isSystem = false))
        val swiggy = cats.insert(CategoryEntity(name = "Swiggy", colorHex = "#000", iconKey = "food", isSystem = false))
        val fuel = cats.insert(CategoryEntity(name = "Fuel", colorHex = "#000", iconKey = "fuel", isSystem = false))
        assertNull(cats.setParent(swiggy, food))
        assertNotNull(cats.setParent(fuel, swiggy))               // not under a sub-category
        assertNotNull(cats.setParent(food, fuel))                 // has children
        cats.deleteWithChildren(food)
        assertNull(cats.getById(swiggy)!!.parentId)
    }
}
