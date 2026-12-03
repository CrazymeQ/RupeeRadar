package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MerchantRuleDao {

    @Insert
    suspend fun insert(rule: MerchantRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<MerchantRuleEntity>)

    @Query("SELECT * FROM merchant_rules WHERE merchant_key = :key ORDER BY created_at DESC LIMIT 1")
    suspend fun findByKey(key: String): MerchantRuleEntity?

    @Query("DELETE FROM merchant_rules WHERE merchant_key = :key")
    suspend fun deleteByKey(key: String)

    @Query("DELETE FROM merchant_rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE merchant_rules SET hit_count = hit_count + 1 WHERE id = :id")
    suspend fun recordHit(id: Long)

    @Query("SELECT * FROM merchant_rules ORDER BY created_at DESC")
    fun observeAll(): Flow<List<MerchantRuleEntity>>

    @Query("SELECT * FROM merchant_rules ORDER BY created_at DESC")
    suspend fun getAllSync(): List<MerchantRuleEntity>

    /** One rule per merchant key: replaces any existing rule for [rule]'s key. Returns the new id. */
    @Transaction
    suspend fun upsert(rule: MerchantRuleEntity): Long {
        deleteByKey(rule.merchantKey)
        return insert(rule.copy(id = 0))
    }
}

@Dao
interface MerchantAliasDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(aliases: List<MerchantAliasEntity>)

    @Query("SELECT * FROM merchant_aliases")
    suspend fun getAll(): List<MerchantAliasEntity>

    @Query("SELECT COUNT(*) FROM merchant_aliases")
    suspend fun count(): Int
}
