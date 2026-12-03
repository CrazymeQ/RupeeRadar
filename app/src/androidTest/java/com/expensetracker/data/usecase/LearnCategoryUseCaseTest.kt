package com.expensetracker.data.usecase

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.CategoryRuleEntity.Companion.PRIORITY_SEED
import com.expensetracker.data.db.CategoryRuleEntity.Companion.PRIORITY_USER_TAUGHT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_SEED
import com.expensetracker.data.db.CategoryRuleEntity.Companion.SOURCE_USER_TAUGHT
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_CONTAINS
import com.expensetracker.data.db.CategoryRuleEntity.Companion.TYPE_MERCHANT_EXACT
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.RuleRepository
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 15 on-device integration tests for [LearnCategoryUseCase].
 *
 * Uses an in-memory Room DB so every test starts from a clean state.
 * The tests cover:
 *  - learnCategory: transaction confirmed, rule created, backfill applied
 *  - learnCategory with createRule=false
 *  - learnCategory with null/blank merchant
 *  - Rule upsert (same merchant → latest category wins)
 *  - reapplyAllMerchantRules: bulk categorisation
 *  - deleteRule
 */
@RunWith(AndroidJUnit4::class)
class LearnCategoryUseCaseTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var useCase: LearnCategoryUseCase
    private lateinit var txRepo: TransactionRepository
    private lateinit var ruleRepo: RuleRepository

    // Fixed category IDs for determinism — inserted in @Before.
    private var catFoodId    = 0L
    private var catGroceryId = 0L

    @Before
    fun setUp() = runTest {
        db       = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        txRepo   = TransactionRepository(db.transactionDao())
        ruleRepo = RuleRepository(db.categoryRuleDao())
        useCase  = LearnCategoryUseCase(txRepo, ruleRepo)

        // Seed two categories so FK constraints are satisfied.
        catFoodId    = db.categoryDao().insert(category("Food",     "#F4A261"))
        catGroceryId = db.categoryDao().insert(category("Grocery",  "#2A9D8F"))
    }

    @After
    fun tearDown() = db.close()

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun category(name: String, color: String) = CategoryEntity(
        name     = name,
        colorHex = color,
        iconKey  = name.lowercase(),
        isSystem = true
    )

    private suspend fun insertTx(
        hash: String,
        merchant: String?  = "Swiggy",
        categoryId: Long?  = null,
        needsReview: Boolean = true
    ): Long = txRepo.insert(
        TransactionEntity(
            rawSource   = "SMS",
            rawSender   = "JD-HDFCBK",
            rawBody     = "Rs.300 debited for $merchant",
            amountPaise = 30_000L,
            occurredAt  = 1_700_000_000_000L,
            merchant    = merchant,
            accountTail = "1234",
            categoryId  = categoryId,
            confidence  = if (categoryId != null) 1.0f else 0.4f,
            needsReview = needsReview,
            direction   = Direction.DEBIT,
            type        = TxnType.EXPENSE,
            hash        = hash
        )
    )

    private suspend fun seedRule(
        pattern: String,
        categoryId: Long,
        matchType: String = TYPE_MERCHANT_CONTAINS,
        priority: Int = PRIORITY_SEED,
        source: String = SOURCE_SEED
    ) = ruleRepo.insert(
        CategoryRuleEntity(
            matchType  = matchType,
            pattern    = pattern,
            categoryId = categoryId,
            priority   = priority,
            source     = source
        )
    )

    // ── learnCategory: basic flow ─────────────────────────────────────────────

    @Test
    fun learnCategory_confirmsTransaction() = runTest {
        val id = insertTx("learn1")
        useCase.learnCategory(id, catFoodId, "Swiggy")

        val tx = txRepo.getById(id)!!
        assertEquals(catFoodId, tx.categoryId)
        assertEquals(1.0f, tx.confidence)
        assertFalse(tx.needsReview)
    }

    @Test
    fun learnCategory_createsUserTaughtRule() = runTest {
        insertTx("learn2")
        useCase.learnCategory(1L, catFoodId, "Swiggy")

        val rules = ruleRepo.getAllSync()
        val userRule = rules.firstOrNull { it.source == SOURCE_USER_TAUGHT && it.pattern == "Swiggy" }
        assertNotNull("USER_TAUGHT rule should be created", userRule)
        assertEquals(catFoodId, userRule!!.categoryId)
        assertEquals(PRIORITY_USER_TAUGHT, userRule.priority)
        assertEquals(TYPE_MERCHANT_CONTAINS, userRule.matchType)
    }

    @Test
    fun learnCategory_recategorisesAllPastTransactionsFromMerchant() = runTest {
        // Two uncategorised Swiggy txs + one auto-misfiled Swiggy + one Zomato
        val id1 = insertTx("bf1", merchant = "Swiggy")
        val id2 = insertTx("bf2", merchant = "Swiggy")
        val id3 = insertTx("bf3", merchant = "Swiggy", categoryId = catGroceryId) // auto-misfiled
        val id4 = insertTx("bf4", merchant = "Zomato")

        // Learn on tx id1 — every other Swiggy row follows the rule; Zomato untouched
        val updated = useCase.learnCategory(id1, catFoodId, "Swiggy")

        // id1 is confirmed directly; the return value counts OTHER rows updated
        assertEquals(2, updated)  // id2 + id3

        assertEquals(catFoodId, txRepo.getById(id2)!!.categoryId)
        assertEquals(catFoodId, txRepo.getById(id3)!!.categoryId)  // fixed
        assertEquals(null, txRepo.getById(id4)!!.categoryId)        // other merchant untouched
    }

    // ── learnCategory: createRule = false ─────────────────────────────────────

    @Test
    fun learnCategory_createRuleFalse_doesNotCreateRule() = runTest {
        val id = insertTx("noRule1")
        useCase.learnCategory(id, catFoodId, "Swiggy", createRule = false)

        val rules = ruleRepo.getAllSync()
        assertTrue("No rules should be created when createRule=false",
            rules.none { it.source == SOURCE_USER_TAUGHT })
    }

    @Test
    fun learnCategory_createRuleFalse_stillConfirmsTransaction() = runTest {
        val id = insertTx("noRule2")
        useCase.learnCategory(id, catFoodId, "Swiggy", createRule = false)

        val tx = txRepo.getById(id)!!
        assertEquals(catFoodId, tx.categoryId)
        assertFalse(tx.needsReview)
    }

    @Test
    fun learnCategory_createRuleFalse_returnsZero() = runTest {
        val id = insertTx("noRule3")
        val updated = useCase.learnCategory(id, catFoodId, "Swiggy", createRule = false)
        assertEquals(0, updated)
    }

    // ── learnCategory: null / blank merchant ─────────────────────────────────

    @Test
    fun learnCategory_nullMerchant_noRuleCreated() = runTest {
        val id = insertTx("nullMerchant", merchant = null)
        val updated = useCase.learnCategory(id, catFoodId, null)

        assertEquals(0, updated)
        assertTrue(ruleRepo.getAllSync().isEmpty())

        // Transaction is still confirmed
        val tx = txRepo.getById(id)!!
        assertEquals(catFoodId, tx.categoryId)
    }

    @Test
    fun learnCategory_blankMerchant_noRuleCreated() = runTest {
        val id = insertTx("blankMerchant", merchant = "   ")
        val updated = useCase.learnCategory(id, catFoodId, "   ")

        assertEquals(0, updated)
        assertTrue(ruleRepo.getAllSync().isEmpty())
    }

    // ── learnCategory: rule upsert (latest choice wins) ───────────────────────

    @Test
    fun learnCategory_samePatternDifferentCategory_upserts() = runTest {
        val id1 = insertTx("ups1", merchant = "Swiggy")
        val id2 = insertTx("ups2", merchant = "Swiggy")

        // First: categorise as Food
        useCase.learnCategory(id1, catFoodId, "Swiggy")
        val rulesAfterFirst = ruleRepo.getAllSync()
            .filter { it.pattern == "Swiggy" && it.source == SOURCE_USER_TAUGHT }
        assertEquals(1, rulesAfterFirst.size)
        assertEquals(catFoodId, rulesAfterFirst[0].categoryId)

        // Second: user changes mind → categorise as Grocery
        useCase.learnCategory(id2, catGroceryId, "Swiggy")
        val rulesAfterSecond = ruleRepo.getAllSync()
            .filter { it.pattern == "Swiggy" && it.source == SOURCE_USER_TAUGHT }
        // Should still be exactly one rule (upserted), with updated category
        assertEquals(1, rulesAfterSecond.size)
        assertEquals(catGroceryId, rulesAfterSecond[0].categoryId)
    }

    // ── reapplyAllMerchantRules ───────────────────────────────────────────────

    @Test
    fun reapplyAllMerchantRules_noRules_returnsZero() = runTest {
        insertTx("rp1")
        val updated = useCase.reapplyAllMerchantRules()
        assertEquals(0, updated)
    }

    @Test
    fun reapplyAllMerchantRules_appliesSeedRules() = runTest {
        seedRule("swiggy", catFoodId)
        seedRule("zomato", catGroceryId)

        insertTx("rp2", merchant = "Swiggy")
        insertTx("rp3", merchant = "Zomato")
        insertTx("rp4", merchant = "Amazon")  // no matching rule

        val updated = useCase.reapplyAllMerchantRules()
        assertEquals(2, updated)

        val all = db.transactionDao().observeAll().first()
        assertNotNull(all.first { it.hash == "rp2" }.categoryId)
        assertNotNull(all.first { it.hash == "rp3" }.categoryId)
        assertNull(all.first { it.hash == "rp4" }.categoryId)
    }

    @Test
    fun reapplyAllMerchantRules_skipsAlreadyCategorised() = runTest {
        seedRule("swiggy", catFoodId)

        insertTx("rp5", merchant = "Swiggy", categoryId = catGroceryId)  // already has category

        val updated = useCase.reapplyAllMerchantRules()
        assertEquals(0, updated)

        val tx = txRepo.getByHash("rp5")!!
        assertEquals(catGroceryId, tx.categoryId)  // unchanged
    }

    @Test
    fun reapplyAllMerchantRules_ignoresNonMerchantContainsRules() = runTest {
        // A MERCHANT_EXACT rule should NOT be picked up by reapplyAllMerchantRules
        seedRule("Swiggy", catFoodId, matchType = TYPE_MERCHANT_EXACT)
        insertTx("rp6", merchant = "Swiggy")

        val updated = useCase.reapplyAllMerchantRules()
        assertEquals(0, updated)  // EXACT rule is skipped; only CONTAINS rules are applied
    }

    // ── deleteRule ────────────────────────────────────────────────────────────

    @Test
    fun deleteRule_removesRuleFromDb() = runTest {
        val ruleId = seedRule("swiggy", catFoodId)
        assertEquals(1, ruleRepo.count())

        useCase.deleteRule(ruleId)
        assertEquals(0, ruleRepo.count())
    }

    @Test
    fun deleteRule_doesNotUncategoriseExistingTransactions() = runTest {
        val ruleId = seedRule("swiggy", catFoodId)
        val txId   = insertTx("del1", merchant = "Swiggy", categoryId = catFoodId)

        useCase.deleteRule(ruleId)

        // The transaction should retain its category after the rule is deleted
        val tx = txRepo.getById(txId)!!
        assertEquals(catFoodId, tx.categoryId)
    }
}
