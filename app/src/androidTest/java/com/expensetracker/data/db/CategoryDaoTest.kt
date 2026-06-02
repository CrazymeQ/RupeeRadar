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
class CategoryDaoTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var dao: CategoryDao

    @Before
    fun setUp() {
        db  = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        dao = db.categoryDao()
    }

    @After
    fun tearDown() = db.close()

    private fun cat(name: String, isSystem: Boolean = true) = CategoryEntity(
        name     = name,
        colorHex = "#F4A261",
        iconKey  = "food",
        isSystem = isSystem
    )

    @Test
    fun insert_and_getById() = runTest {
        val id = dao.insert(cat("Food"))
        assertTrue(id > 0)
        val found = dao.getById(id)
        assertNotNull(found)
        assertEquals("Food", found!!.name)
    }

    @Test
    fun insertAll_returnsAllIds() = runTest {
        val ids = dao.insertAll(listOf(cat("A"), cat("B"), cat("C")))
        assertEquals(3, ids.size)
        assertTrue(ids.all { it > 0 })
    }

    @Test
    fun observeAll_orderedAlphabetically() = runTest {
        dao.insert(cat("Zomato"))
        dao.insert(cat("Apple"))
        dao.insert(cat("Mango"))
        val names = dao.observeAll().first().map { it.name }
        assertEquals(listOf("Apple", "Mango", "Zomato"), names)
    }

    @Test
    fun update_changesFields() = runTest {
        val id = dao.insert(cat("Old Name"))
        val original = dao.getById(id)!!
        dao.update(original.copy(name = "New Name", colorHex = "#264653"))
        val updated = dao.getById(id)!!
        assertEquals("New Name", updated.name)
        assertEquals("#264653", updated.colorHex)
    }

    @Test
    fun deleteById_removesCategory() = runTest {
        val id = dao.insert(cat("ToDelete"))
        dao.deleteById(id)
        assertNull(dao.getById(id))
    }

    @Test
    fun getByName_returnsCorrectRow() = runTest {
        dao.insert(cat("Transport"))
        val found = dao.getByName("Transport")
        assertNotNull(found)
        assertEquals("Transport", found!!.name)
    }

    @Test
    fun getByName_missingName_returnsNull() = runTest {
        assertNull(dao.getByName("Ghost"))
    }

    @Test
    fun count_reflectsInserts() = runTest {
        assertEquals(0, dao.count())
        dao.insert(cat("X"))
        dao.insert(cat("Y"))
        assertEquals(2, dao.count())
    }

    @Test
    fun getAllSync_returnsAllRows() = runTest {
        dao.insertAll(listOf(cat("P"), cat("Q"), cat("R")))
        val all = dao.getAllSync()
        assertEquals(3, all.size)
    }
}
