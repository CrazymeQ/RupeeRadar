package com.expensetracker.data.repo

import com.expensetracker.data.db.CategoryDao
import com.expensetracker.data.db.CategoryEntity
import kotlinx.coroutines.flow.Flow

class CategoryRepository(private val dao: CategoryDao) {

    /** Seed categories on first launch; returns name→id map for [RuleRepository.seed]. */
    suspend fun seed(categories: List<CategoryEntity>): Map<String, Long> {
        val ids = dao.insertAll(categories)
        return categories.zip(ids).associate { (cat, id) -> cat.name to id }
    }

    suspend fun insert(category: CategoryEntity): Long =
        dao.insert(category)

    /**
     * Insert a list of categories, skipping any whose id already exists.
     * Used by backup restore to preserve original IDs so transaction FKs stay valid.
     */
    suspend fun insertOrIgnoreAll(categories: List<CategoryEntity>): List<Long> =
        dao.insertAll(categories)

    suspend fun update(category: CategoryEntity) =
        dao.update(category)

    suspend fun deleteById(id: Long) =
        dao.deleteById(id)

    fun observeAll(): Flow<List<CategoryEntity>> = dao.observeAll()

    /** Moves [id] under [parentId] (null = top-level). Returns an error message, or null when done. */
    suspend fun setParent(id: Long, parentId: Long?): String? {
        val all = dao.getAllSync()
        com.expensetracker.data.organize.CategoryTree.moveError(id, parentId, all)?.let { return it }
        val cat = all.firstOrNull { it.id == id } ?: return "Unknown category"
        dao.update(cat.copy(parentId = parentId))
        return null
    }

    /** Deletes a category; its sub-categories become top-level. */
    suspend fun deleteWithChildren(id: Long) {
        dao.getAllSync().filter { it.parentId == id }.forEach { dao.update(it.copy(parentId = null)) }
        dao.deleteById(id)
    }

    suspend fun getAllSync(): List<CategoryEntity> = dao.getAllSync()

    suspend fun getById(id: Long): CategoryEntity? = dao.getById(id)

    suspend fun getByName(name: String): CategoryEntity? = dao.getByName(name)

    suspend fun count(): Int = dao.count()
}
