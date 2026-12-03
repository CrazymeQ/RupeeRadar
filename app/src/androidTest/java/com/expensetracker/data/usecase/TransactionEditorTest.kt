package com.expensetracker.data.usecase

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionEditorTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var editor: TransactionEditor
    private val t0 = 1_700_000_000_000L

    @Before fun setUp() {
        db     = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        repo   = TransactionRepository(db.transactionDao())
        editor = TransactionEditor(repo, RecurringRepository(db.recurringDao()), db.ignoredMessageDao())
    }

    @After fun tearDown() = db.close()

    private suspend fun add(paise: Long = 100_000L, hash: String = "p") = repo.getById(repo.insert(TransactionEntity(
        rawSource = "SMS", rawSender = "HDFCBK", rawBody = "b", amountPaise = paise, occurredAt = t0,
        merchant = "Amazon", accountTail = "1", categoryId = 1L, confidence = 1f, needsReview = false,
        direction = Direction.DEBIT, type = TxnType.EXPENSE, hash = hash
    )))!!

    private suspend fun spend() = db.spendDao().total(SpendView.KIND_SPEND, t0 - 1, t0 + 1)

    @Test fun split_replacesParentInTotals() = runTest {
        val p = add()
        assertNull(editor.split(p, listOf(SplitRules.Part(70_000, 2), SplitRules.Part(30_000, 3))))
        assertEquals(100_000L, spend())
        assertEquals(mapOf(2L to 70_000L, 3L to 30_000L),
            db.spendDao().spendByCategory(t0 - 1, t0 + 1).associate { it.categoryId to it.total })
        assertTrue(repo.getById(p.id)!!.isUserEdited)
    }

    @Test fun split_rejectsWrongSum() = runTest {
        val p = add()
        assertNotNull(editor.split(p, listOf(SplitRules.Part(70_000, 2), SplitRules.Part(1, 3))))
        assertTrue(editor.children(p.id).isEmpty())
    }

    @Test fun resplitAndRemoveSplit() = runTest {
        val p = add()
        editor.split(p, listOf(SplitRules.Part(50_000, 2), SplitRules.Part(50_000, 3)))
        editor.split(p, listOf(SplitRules.Part(10_000, 2), SplitRules.Part(90_000, 3)))
        assertEquals(2, editor.children(p.id).size)
        editor.removeSplit(p)
        assertTrue(editor.children(p.id).isEmpty())
        assertEquals(100_000L, spend())
    }

    @Test fun deleteAndRestore_includingChildren() = runTest {
        val p = add()
        editor.split(p, listOf(SplitRules.Part(50_000, 2), SplitRules.Part(50_000, 3)))
        val deleted = editor.delete(listOf(p.id))
        assertNull(repo.getById(p.id)); assertEquals(0L, spend())
        editor.restore(deleted)
        assertNotNull(repo.getById(p.id)); assertEquals(2, editor.children(p.id).size); assertEquals(100_000L, spend())
    }

    @Test fun deletedMessageIsIgnoredUntilRestored() = runTest {
        val p = add()
        val hash = com.expensetracker.parser.HashComputer.messageHash("SMS", "HDFCBK", "b")
        val deleted = editor.delete(listOf(p.id))
        assertTrue(db.ignoredMessageDao().isIgnored(hash))
        editor.restore(deleted)
        assertFalse(db.ignoredMessageDao().isIgnored(hash))
    }

    @Test fun mergeDuplicate_keepsOneAndMovesLinks() = runTest {
        val keep = add(hash = "k"); val dup = add(hash = "d")
        val refund = repo.getById(repo.insert(dup.copy(id = 0, hash = "r", direction = Direction.CREDIT,
            type = TxnType.REFUND, amountPaise = 10_000, linkedTxnId = dup.id)))!!
        assertTrue(editor.duplicateCandidates(keep).any { it.id == dup.id })
        val deleted = editor.mergeDuplicate(keep, dup)
        assertNull(repo.getById(dup.id))
        assertEquals(keep.id, repo.getById(refund.id)!!.linkedTxnId)
        assertEquals(90_000L, spend())                          // 100k − linked 10k refund
        editor.restore(deleted)
        assertNotNull(repo.getById(dup.id))
    }

    @Test fun excludeAndType_markUserEdited() = runTest {
        val p = add()
        editor.setExcluded(listOf(p.id), true)
        assertEquals(0L, spend())
        editor.setType(listOf(p.id), TxnType.TRANSFER)
        val t = repo.getById(p.id)!!
        assertTrue(t.excludeFromStats); assertEquals(TxnType.TRANSFER, t.type); assertTrue(t.isUserEdited)
    }

    @Test fun recurringMarkAndUnmark() = runTest {
        val p = add()
        val marked = editor.markRecurring(p)
        val rid = marked.recurringId!!
        assertEquals(100_000L, db.recurringDao().getById(rid)!!.expectedPaise)
        editor.unmarkRecurring(marked)
        assertNull(repo.getById(p.id)!!.recurringId); assertNull(db.recurringDao().getById(rid))
    }

    @Test fun linkRefundToPurchase_netsSpend() = runTest {
        val purchase = add(hash = "a")
        val refund = repo.getById(repo.insert(purchase.copy(id = 0, hash = "r", amountPaise = 40_000,
            direction = Direction.CREDIT, type = TxnType.REFUND)))!!
        editor.link(refund, purchase)
        assertEquals(60_000L, spend())
        assertTrue(editor.linkCandidates(refund).any { it.id == purchase.id })
    }
}
