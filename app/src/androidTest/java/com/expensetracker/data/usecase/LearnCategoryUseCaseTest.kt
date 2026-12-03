package com.expensetracker.data.usecase

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.sms.MerchantDictionary
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The Phase 2 learning loop: merchant-key rules, back-apply, user-edit guard, undo. */
@RunWith(AndroidJUnit4::class)
class LearnCategoryUseCaseTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var txRepo: TransactionRepository
    private lateinit var merchants: MerchantRepository
    private lateinit var useCase: LearnCategoryUseCase
    private var food = 0L
    private var grocery = 0L
    private var p2p = 0L

    @Before
    fun setUp() = runTest {
        db        = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        txRepo    = TransactionRepository(db.transactionDao())
        val dict  = MerchantDictionary.fromLines(listOf("SWIGGY,Food"))
        merchants = MerchantRepository(db.merchantRuleDao(), db.merchantAliasDao()) { dict }
        useCase   = LearnCategoryUseCase(txRepo, merchants, CategoryRepository(db.categoryDao()))
        food    = db.categoryDao().insert(cat("Food Delivery"))
        grocery = db.categoryDao().insert(cat("Groceries"))
        p2p     = db.categoryDao().insert(cat("Transfers - Personal"))
    }

    @After fun tearDown() = db.close()

    private fun cat(name: String) = CategoryEntity(name = name, colorHex = "#000000", iconKey = "x", isSystem = true)

    private var n = 0
    private suspend fun tx(
        key: String? = "swiggy", merchant: String = "Swiggy", categoryId: Long? = null,
        edited: Boolean = false, type: TxnType = TxnType.EXPENSE, body: String = "Rs.300 debited for $merchant"
    ): Long = txRepo.insert(TransactionEntity(
        rawSource = "SMS", rawSender = "JD-HDFCBK", rawBody = body, amountPaise = 30_000L,
        occurredAt = 1_700_000_000_000L + n, merchant = merchant, merchantKey = key, accountTail = "1234",
        categoryId = categoryId, confidence = 0.4f, needsReview = categoryId == null,
        direction = Direction.DEBIT, type = type, isUserEdited = edited, hash = "h${n++}"
    ))

    @Test fun setCategory_marksRowUserManualAndEdited() = runTest {
        val id = tx()
        useCase.setCategory(listOf(id), food, learn = false)
        val t = txRepo.getById(id)!!
        assertEquals(food, t.categoryId); assertTrue(t.isUserEdited); assertFalse(t.needsReview)
        assertEquals(CategorizedBy.USER_MANUAL, t.categorizedBy)
    }

    @Test fun learn_createsRuleAndBackAppliesToSameKeyOnly() = runTest {
        val id = tx(); val same = tx(); val other = tx(key = "zomato", merchant = "Zomato")
        val out = useCase.setCategory(listOf(id), food, learn = true)
        assertEquals(1, out.changedOthers)
        assertEquals(food, merchants.findRule("swiggy")!!.categoryId)
        val s = txRepo.getById(same)!!
        assertEquals(food, s.categoryId); assertEquals(CategorizedBy.USER_RULE, s.categorizedBy); assertFalse(s.isUserEdited)
        assertNull(txRepo.getById(other)!!.categoryId)
    }

    @Test fun learn_neverOverwritesUserEditedRows() = runTest {
        val id = tx(); val edited = tx(categoryId = grocery, edited = true)
        useCase.setCategory(listOf(id), food, learn = true)
        assertEquals(grocery, txRepo.getById(edited)!!.categoryId)
    }

    @Test fun learnFalse_noRuleAndOthersUntouched() = runTest {
        val id = tx(); val same = tx()
        useCase.setCategory(listOf(id), food, learn = false)
        assertNull(merchants.findRule("swiggy")); assertNull(txRepo.getById(same)!!.categoryId)
    }

    @Test fun undo_restoresRowsAndRemovesNewRule() = runTest {
        val id = tx(); val same = tx()
        val out = useCase.setCategory(listOf(id), food, learn = true)
        useCase.undo(out.undo)
        assertNull(txRepo.getById(id)!!.categoryId); assertFalse(txRepo.getById(id)!!.isUserEdited)
        assertNull(txRepo.getById(same)!!.categoryId)
        assertNull(merchants.findRule("swiggy"))
    }

    @Test fun undo_restoresPreviousRule() = runTest {
        merchants.upsertRule("swiggy", grocery)
        val out = useCase.setCategory(listOf(tx()), food, learn = true)
        assertEquals(food, merchants.findRule("swiggy")!!.categoryId)
        useCase.undo(out.undo)
        assertEquals(grocery, merchants.findRule("swiggy")!!.categoryId)
    }

    @Test fun preview_countsMatchesAndDefaultsOffForPeople() = runTest {
        val id = tx(); tx(); tx(edited = true, categoryId = grocery)
        val p = useCase.preview(listOf(id), food)!!
        assertEquals(1, p.matchCount); assertTrue(p.learnByDefault)

        val person = tx(key = "9876543210", merchant = "9876543210", body = "Rs.50 to 9876543210@ybl")
        val pp = useCase.preview(listOf(person), grocery)!!
        assertTrue(pp.isP2p); assertFalse(pp.learnByDefault)
    }

    @Test fun transferMovedToRealCategory_becomesExpense() = runTest {
        val id = tx(key = "9876543210", type = TxnType.TRANSFER, categoryId = p2p)
        useCase.setCategory(listOf(id), grocery, learn = false)
        assertEquals(TxnType.EXPENSE, txRepo.getById(id)!!.type)
    }

    @Test fun reapplyAllMerchantRules_skipsEditedRows() = runTest {
        val a = tx(); val e = tx(edited = true)
        merchants.upsertRule("swiggy", food)
        assertEquals(1, useCase.reapplyAllMerchantRules())
        assertEquals(food, txRepo.getById(a)!!.categoryId); assertNull(txRepo.getById(e)!!.categoryId)
    }

    @Test fun deleteRule_keepsCategories() = runTest {
        val id = tx(); tx()
        useCase.setCategory(listOf(id), food, learn = true)
        useCase.deleteRule(merchants.findRule("swiggy")!!.id)
        assertNull(merchants.findRule("swiggy")); assertEquals(food, txRepo.getById(id)!!.categoryId)
    }
}
