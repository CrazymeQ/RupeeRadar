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
class CategoryRuleDaoTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var catDao: CategoryDao
    private lateinit var ruleDao: CategoryRuleDao

    @Before
    fun setUp() {
        db      = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        catDao  = db.categoryDao()
        ruleDao = db.categoryRuleDao()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun insertCategory(name: String = "Food"): Long =
        catDao.insert(CategoryEntity(name = name, colorHex = "#F4A261", iconKey = "food", isSystem = true))

    private fun rule(
        catId: Long,
        pattern: String = "swiggy",
        matchType: String = CategoryRuleEntity.TYPE_MERCHANT_CONTAINS,
        priority: Int = CategoryRuleEntity.PRIORITY_SEED,
        source: String = CategoryRuleEntity.SOURCE_SEED
    ) = CategoryRuleEntity(
        matchType  = matchType,
        pattern    = pattern,
        categoryId = catId,
        priority   = priority,
        source     = source
    )

    @Test
    fun insert_returnsPositiveId() = runTest {
        val catId = insertCategory()
        val id    = ruleDao.insert(rule(catId))
        assertTrue(id > 0)
    }

    @Test
    fun insertAll_andRetrieve() = runTest {
        val catId = insertCategory()
        ruleDao.insertAll(listOf(rule(catId, "swiggy"), rule(catId, "zomato")))
        val all = ruleDao.getAllSync()
        assertEquals(2, all.size)
        assertTrue(all.any { it.pattern == "swiggy" })
        assertTrue(all.any { it.pattern == "zomato" })
    }

    @Test
    fun getAllSync_orderedByPriorityDescending() = runTest {
        val catId = insertCategory()
        ruleDao.insert(rule(catId, "low",  priority = 10))
        ruleDao.insert(rule(catId, "high", priority = 100))
        ruleDao.insert(rule(catId, "mid",  priority = 50))

        val sorted = ruleDao.getAllSync()
        assertEquals(listOf(100, 50, 10), sorted.map { it.priority })
    }

    @Test
    fun deleteById_removesRule() = runTest {
        val catId = insertCategory()
        val id    = ruleDao.insert(rule(catId, "netflix"))
        ruleDao.deleteById(id)
        assertTrue(ruleDao.getAllSync().none { it.id == id })
    }

    @Test
    fun update_changesFields() = runTest {
        val catId = insertCategory()
        val id    = ruleDao.insert(rule(catId, "old-pattern"))
        val stored = ruleDao.getAllSync().first { it.id == id }
        ruleDao.update(stored.copy(pattern = "new-pattern", priority = 99))

        val updated = ruleDao.getAllSync().first { it.id == id }
        assertEquals("new-pattern", updated.pattern)
        assertEquals(99, updated.priority)
    }

    @Test
    fun observeByCategory_filtersCorrectly() = runTest {
        val cat1 = insertCategory("Food")
        val cat2 = insertCategory("Transport")
        ruleDao.insert(rule(cat1, "swiggy"))
        ruleDao.insert(rule(cat1, "zomato"))
        ruleDao.insert(rule(cat2, "uber"))

        val foodRules = ruleDao.observeByCategory(cat1).first()
        assertEquals(2, foodRules.size)
        assertTrue(foodRules.all { it.categoryId == cat1 })
    }

    @Test
    fun cascadeDelete_whenCategoryDeleted() = runTest {
        val catId = insertCategory("ToDelete")
        ruleDao.insert(rule(catId, "pattern"))
        assertEquals(1, ruleDao.count())

        catDao.deleteById(catId)   // FK CASCADE should delete the rule
        assertEquals(0, ruleDao.count())
    }

    @Test
    fun observeAll_liveupdatesOnInsert() = runTest {
        val catId = insertCategory()

        // Before insert
        val before = ruleDao.observeAll().first()
        assertEquals(0, before.size)

        ruleDao.insert(rule(catId))

        // After insert
        val after = ruleDao.observeAll().first()
        assertEquals(1, after.size)
    }

    @Test
    fun userTaughtRule_hasHigherPriorityThanSeed() = runTest {
        val catId = insertCategory()
        ruleDao.insert(rule(catId, "a", priority = CategoryRuleEntity.PRIORITY_SEED))
        ruleDao.insert(rule(catId, "b", priority = CategoryRuleEntity.PRIORITY_USER_TAUGHT,
            source = CategoryRuleEntity.SOURCE_USER_TAUGHT))

        val top = ruleDao.getAllSync().first()
        assertEquals(CategoryRuleEntity.PRIORITY_USER_TAUGHT, top.priority)
        assertEquals(CategoryRuleEntity.SOURCE_USER_TAUGHT, top.source)
    }
}
