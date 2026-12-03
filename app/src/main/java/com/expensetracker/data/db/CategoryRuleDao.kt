package com.expensetracker.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryRuleDao {

    // ── Writes ───────────────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: CategoryRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rules: List<CategoryRuleEntity>): List<Long>

    @Update
    suspend fun update(rule: CategoryRuleEntity)

    @Query("DELETE FROM category_rules")
    suspend fun deleteAll()

    @Query("DELETE FROM category_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    // ── Reads ─────────────────────────────────────────────────────────────────

    /** Live list ordered by priority desc — used in the Rules settings screen. */
    @Query("SELECT * FROM category_rules ORDER BY priority DESC, id ASC")
    fun observeAll(): Flow<List<CategoryRuleEntity>>

    /**
     * Non-reactive snapshot ordered by priority desc — used by the rule
     * engine during parsing (called from a suspend context in the parser).
     */
    @Query("SELECT * FROM category_rules ORDER BY priority DESC, id ASC")
    suspend fun getAllSync(): List<CategoryRuleEntity>

    @Query("SELECT * FROM category_rules WHERE category_id = :categoryId ORDER BY priority DESC")
    fun observeByCategory(categoryId: Long): Flow<List<CategoryRuleEntity>>

    /**
     * Only the rules the user has personally taught (priority 100).
     * These override the ML classifier during ingestion.
     */
    @Query("SELECT * FROM category_rules WHERE source = 'USER_TAUGHT' ORDER BY priority DESC, id ASC")
    suspend fun getUserTaughtSync(): List<CategoryRuleEntity>

    @Query("SELECT COUNT(*) FROM category_rules")
    suspend fun count(): Int
}
