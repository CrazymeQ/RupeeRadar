package com.expensetracker.data.repo

import com.expensetracker.data.db.AccountDao
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.parser.AccountIdentity
import kotlinx.coroutines.flow.Flow

class AccountRepository(private val dao: AccountDao) {

    fun observeAll(): Flow<List<AccountEntity>> = dao.observeAll()

    suspend fun getAllSync(): List<AccountEntity> = dao.getAllSync()

    suspend fun upsertAll(accounts: List<AccountEntity>) = dao.upsertAll(accounts)

    /**
     * Account id for a captured message, creating the account on first sight.
     * Null when the message carries no account digits.
     */
    suspend fun resolve(sender: String?, accountTail: String?, body: String): Long? {
        val tail = accountTail?.takeIf { it.isNotBlank() } ?: return null
        return dao.findOrCreate(AccountIdentity.institution(sender), tail, AccountIdentity.kind(body))
    }
}
