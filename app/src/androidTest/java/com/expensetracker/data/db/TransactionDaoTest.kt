package com.expensetracker.data.db

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionDaoTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var dao: TransactionDao

    @Before
    fun setUp() {
        db  = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        dao = db.transactionDao()
    }

    @After
    fun tearDown() = db.close()

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun tx(
        hash: String = "hash1",
        amountPaise: Long = 50_000L,
        merchant: String? = "Swiggy",
        categoryId: Long? = null,
        needsReview: Boolean = true,
        isExpense: Boolean = true,
        occurredAt: Long = 1_700_000_000_000L
    ) = TransactionEntity(
        rawSource   = "SMS",
        rawSender   = "JD-HDFCBK",
        rawBody     = "Rs.500 debited from a/c XX1234 at Swiggy on 15-Nov",
        amountPaise = amountPaise,
        occurredAt  = occurredAt,
        merchant    = merchant,
        accountTail = "1234",
        categoryId  = categoryId,
        confidence  = if (categoryId != null) 1.0f else 0.5f,
        needsReview = needsReview,
        direction   = if (isExpense) Direction.DEBIT else Direction.CREDIT,
        type        = if (isExpense) TxnType.EXPENSE else TxnType.INCOME,
        hash        = hash
    )

    // ── insert / dedup ────────────────────────────────────────────────────────

    @Test
    fun insert_returnsPositiveId() = runTest {
        val id = dao.insert(tx())
        assertTrue("Expected positive ID, got $id", id > 0)
    }

    @Test
    fun insert_duplicateHash_returnsMinusOne() = runTest {
        dao.insert(tx(hash = "dup"))
        val id2 = dao.insert(tx(hash = "dup"))
        assertEquals(-1L, id2)
    }

    @Test
    fun insertAll_skipsExistingHashes() = runTest {
        dao.insert(tx(hash = "a"))
        val ids = dao.insertAll(listOf(tx(hash = "a"), tx(hash = "b")))
        assertEquals(-1L, ids[0])  // duplicate
        assertTrue(ids[1] > 0)     // new
    }

    // ── observeAll ────────────────────────────────────────────────────────────

    @Test
    fun observeAll_emptyDb_returnsEmptyList() = runTest {
        val result = dao.observeAll().first()
        assertTrue(result.isEmpty())
    }

    @Test
    fun observeAll_returnsInsertedTransactions() = runTest {
        dao.insert(tx(hash = "x1"))
        dao.insert(tx(hash = "x2"))
        val result = dao.observeAll().first()
        assertEquals(2, result.size)
    }

    // ── observeNeedingReview ──────────────────────────────────────────────────

    @Test
    fun observeNeedingReview_onlyReturnsUnreviewed() = runTest {
        dao.insert(tx(hash = "r1", needsReview = true))
        dao.insert(tx(hash = "r2", needsReview = false))
        val result = dao.observeNeedingReview().first()
        assertEquals(1, result.size)
        assertTrue(result[0].needsReview)
    }

    @Test
    fun observeReviewCount_updatesAfterCategoryConfirmed() = runTest {
        val id = dao.insert(tx(hash = "rc1", needsReview = true))
        assertEquals(1, dao.observeReviewCount().first())

        dao.updateCategory(id, categoryId = 3L, confidence = 1.0f, needsReview = false)
        assertEquals(0, dao.observeReviewCount().first())
    }

    // ── updateCategory ────────────────────────────────────────────────────────

    @Test
    fun updateCategory_setsFieldsCorrectly() = runTest {
        val id = dao.insert(tx(hash = "uc1", categoryId = null, needsReview = true))
        dao.updateCategory(id, categoryId = 5L, confidence = 1.0f, needsReview = false)

        val updated = dao.getById(id)!!
        assertEquals(5L, updated.categoryId)
        assertEquals(1.0f, updated.confidence)
        assertFalse(updated.needsReview)
    }

    // ── applyRuleToUncategorised ──────────────────────────────────────────────

    @Test
    fun applyRuleToUncategorised_matchesCaseInsensitive() = runTest {
        dao.insert(tx(hash = "ar1", merchant = "SWIGGY", categoryId = null))
        dao.insert(tx(hash = "ar2", merchant = "Zomato", categoryId = null))

        val affected = dao.applyRuleToUncategorised("swiggy", categoryId = 1L)
        assertEquals(1, affected)

        val swiggy = dao.getByHash("ar1")!!
        assertEquals(1L, swiggy.categoryId)

        val zomato = dao.getByHash("ar2")!!
        assertNull(zomato.categoryId) // untouched
    }

    @Test
    fun applyRuleToUncategorised_doesNotOverwriteExistingCategory() = runTest {
        dao.insert(tx(hash = "ar3", merchant = "Swiggy", categoryId = 7L))
        val affected = dao.applyRuleToUncategorised("swiggy", categoryId = 1L)
        assertEquals(0, affected)

        val tx = dao.getByHash("ar3")!!
        assertEquals(7L, tx.categoryId) // unchanged
    }

    // Spend / income totals are tested in SpendViewTest (they read spend_view).

    // ── getByHash ─────────────────────────────────────────────────────────────

    @Test
    fun getByHash_returnsNullForMissingHash() = runTest {
        assertNull(dao.getByHash("no-such-hash"))
    }

    @Test
    fun getByHash_returnsCorrectRow() = runTest {
        dao.insert(tx(hash = "findme", merchant = "Netflix"))
        val found = dao.getByHash("findme")
        assertNotNull(found)
        assertEquals("Netflix", found!!.merchant)
    }

    // ── deleteById ────────────────────────────────────────────────────────────

    @Test
    fun deleteById_removesRow() = runTest {
        val id = dao.insert(tx(hash = "del1"))
        dao.deleteById(id)
        assertNull(dao.getById(id))
    }

    // ── observeByDateRange ────────────────────────────────────────────────────

    @Test
    fun observeByDateRange_filtersCorrectly() = runTest {
        val from = 1_700_000_000_000L
        val to   = 1_700_086_400_000L  // +1 day
        dao.insert(tx(hash = "dr1", occurredAt = from + 1000))
        dao.insert(tx(hash = "dr2", occurredAt = to   - 1000))
        dao.insert(tx(hash = "dr3", occurredAt = from - 1))    // before window
        dao.insert(tx(hash = "dr4", occurredAt = to   + 1))    // after window

        val result = dao.observeByDateRange(from, to).first()
        assertEquals(2, result.size)
        assertTrue(result.none { it.hash == "dr3" || it.hash == "dr4" })
    }

    // ── is_user_edited guard ──────────────────────────────────────────────────

    @Test
    fun applyUserRule_neverOverwritesUserEditedRows() = runTest {
        val edited = dao.insert(tx(hash = "ue1", merchant = "Swiggy"))
        val auto   = dao.insert(tx(hash = "ue2", merchant = "Swiggy"))
        dao.updateCategory(edited, 7L, 1.0f, false)   // manual edit → is_user_edited = 1
        dao.applyUserRule("Swiggy", 9L)

        val e = dao.getById(edited)!!
        assertEquals(7L, e.categoryId)
        assertTrue(e.isUserEdited)
        assertEquals(CategorizedBy.USER_MANUAL, e.categorizedBy)
        val a = dao.getById(auto)!!
        assertEquals(9L, a.categoryId)
        assertEquals(CategorizedBy.USER_RULE, a.categorizedBy)
    }
}
