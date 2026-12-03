package com.expensetracker.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(account: AccountEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(accounts: List<AccountEntity>)

    @Query("SELECT * FROM accounts WHERE institution = :institution AND last4 = :last4 LIMIT 1")
    suspend fun find(institution: String, last4: String): AccountEntity?

    @Query("SELECT * FROM accounts ORDER BY institution, last4")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY institution, last4")
    suspend fun getAllSync(): List<AccountEntity>

    /** Records a balance quoted in an SMS, unless a newer one is already stored. */
    @Query("UPDATE accounts SET last_known_balance_paise = :paise, balance_as_of = :at WHERE id = :id AND (balance_as_of IS NULL OR balance_as_of <= :at)")
    suspend fun updateBalance(id: Long, paise: Long, at: Long)

    /** Returns the id of the (institution, last4) account, creating it if needed. */
    @Transaction
    suspend fun findOrCreate(institution: String, last4: String, kind: AccountKind): Long {
        find(institution, last4)?.let { return it.id }
        val id = insert(AccountEntity(institution = institution, last4 = last4, kind = kind))
        return if (id > 0) id else find(institution, last4)!!.id
    }
}
