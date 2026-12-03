package com.expensetracker.data.repo

import com.expensetracker.data.db.AccountDao
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.parser.AccountIdentity
import kotlinx.coroutines.flow.Flow

class AccountRepository(private val dao: AccountDao) {

    fun observeAll(): Flow<List<AccountEntity>> = dao.observeAll()

    suspend fun getAllSync(): List<AccountEntity> = dao.getAllSync()

    suspend fun upsertAll(accounts: List<AccountEntity>) = dao.upsertAll(accounts)

    suspend fun update(account: AccountEntity) = dao.upsertAll(listOf(account))

    /** Accounts with real digits: the user's own, for self-transfer detection. */
    suspend fun owned(): List<AccountEntity> = dao.getAllSync().filter { it.last4.length >= 3 && !it.isHidden }

    /** "It's my account": add (institution, last4) as an owned account. */
    suspend fun addOwned(sender: String?, tail: String): Long =
        dao.findOrCreate(AccountIdentity.institution(sender), tail, com.expensetracker.data.db.AccountKind.SAVINGS)

    /** Existing account for (sender, tail) — never creates one. */
    suspend fun find(sender: String?, tail: String?): com.expensetracker.data.db.AccountEntity? =
        tail?.takeIf { it.isNotBlank() }?.let { dao.find(AccountIdentity.institution(sender), it) }

    /** Balance quoted in an SMS (kept only if newer than the stored one). */
    suspend fun recordBalance(accountId: Long, paise: Long, at: Long) = dao.updateBalance(accountId, paise, at)

    /**
     * Account id for a captured message, creating the account on first sight.
     * Null when the message carries no account digits.
     */
    suspend fun resolve(sender: String?, accountTail: String?, body: String): Long? {
        val tail = accountTail?.takeIf { it.isNotBlank() } ?: return null
        return dao.findOrCreate(AccountIdentity.institution(sender), tail, AccountIdentity.kind(body))
    }
}
