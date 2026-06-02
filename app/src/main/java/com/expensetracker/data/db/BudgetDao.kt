package com.expensetracker.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {

    // ── Writes ───────────────────────────────────────────────────────────────

    /**
     * Insert or replace — each (category_id) is unique by index,
     * so updating a budget for a category simply replaces the row.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(budget: BudgetEntity): Long

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun deleteById(id: Long)

    // ── Reads ─────────────────────────────────────────────────────────────────

    @Query("SELECT * FROM budgets ORDER BY CASE WHEN category_id IS NULL THEN 1 ELSE 0 END, category_id ASC")
    fun observeAll(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE category_id = :categoryId LIMIT 1")
    suspend fun getByCategory(categoryId: Long): BudgetEntity?

    /** Total budget (categoryId IS NULL). */
    @Query("SELECT * FROM budgets WHERE category_id IS NULL LIMIT 1")
    suspend fun getTotalBudget(): BudgetEntity?
}
