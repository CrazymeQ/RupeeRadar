package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {
    @Insert suspend fun insert(e: LedgerEntryEntity): Long
    @Insert suspend fun insertAll(e: List<LedgerEntryEntity>)
    @Update suspend fun update(e: LedgerEntryEntity)
    @Query("DELETE FROM ledger_entries WHERE id = :id") suspend fun deleteById(id: Long)
    @Query("SELECT * FROM ledger_entries ORDER BY occurred_at DESC") fun observeAll(): Flow<List<LedgerEntryEntity>>
    @Query("SELECT * FROM ledger_entries ORDER BY occurred_at DESC") suspend fun getAll(): List<LedgerEntryEntity>
    @Query("SELECT * FROM ledger_entries WHERE source_txn_id = :txnId") suspend fun forSource(txnId: Long): List<LedgerEntryEntity>
    @Query("DELETE FROM ledger_entries WHERE source_txn_id IN (:txnIds) AND settled_at IS NULL")
    suspend fun deleteOpenForSources(txnIds: List<Long>)
}

@Dao
interface GoalDao {
    @Insert suspend fun insert(g: SavingsGoalEntity): Long
    @Insert suspend fun insertAllGoals(g: List<SavingsGoalEntity>)
    @Update suspend fun update(g: SavingsGoalEntity)
    @Delete suspend fun delete(g: SavingsGoalEntity)
    @Query("SELECT * FROM savings_goals ORDER BY archived, created_at") fun observeGoals(): Flow<List<SavingsGoalEntity>>
    @Query("SELECT * FROM savings_goals") suspend fun getGoals(): List<SavingsGoalEntity>

    @Insert suspend fun insertContribution(c: GoalContributionEntity): Long
    @Insert suspend fun insertAllContributions(c: List<GoalContributionEntity>)
    @Query("DELETE FROM goal_contributions WHERE id = :id") suspend fun deleteContribution(id: Long)
    @Query("SELECT * FROM goal_contributions ORDER BY at DESC") fun observeContributions(): Flow<List<GoalContributionEntity>>
    @Query("SELECT * FROM goal_contributions") suspend fun getContributions(): List<GoalContributionEntity>
}
