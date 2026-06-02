package com.expensetracker.data.repo

import com.expensetracker.data.db.BudgetDao
import com.expensetracker.data.db.BudgetEntity
import kotlinx.coroutines.flow.Flow

class BudgetRepository(private val dao: BudgetDao) {

    /** Insert or replace (unique on category_id). */
    suspend fun upsert(budget: BudgetEntity): Long =
        dao.upsert(budget)

    suspend fun deleteById(id: Long) =
        dao.deleteById(id)

    fun observeAll(): Flow<List<BudgetEntity>> = dao.observeAll()

    suspend fun getByCategory(categoryId: Long): BudgetEntity? =
        dao.getByCategory(categoryId)

    suspend fun getTotalBudget(): BudgetEntity? =
        dao.getTotalBudget()
}
