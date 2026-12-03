package com.expensetracker.data.repo

import com.expensetracker.data.db.AccountDao
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.AccountKind
import com.expensetracker.data.db.CardStatementDao
import com.expensetracker.data.db.CardStatementEntity
import com.expensetracker.parser.AccountIdentity
import com.expensetracker.parser.HashComputer
import com.expensetracker.parser.StatementParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar

/** Credit cards: their settings and the bank's statement SMS. */
class CardRepository(
    private val accountDao: AccountDao,
    private val statementDao: CardStatementDao
) {
    fun observeCards(): Flow<List<AccountEntity>> =
        accountDao.observeAll().map { all -> all.filter { it.kind == AccountKind.CREDIT_CARD && !it.isHidden } }

    fun observeStatements(accountId: Long): Flow<List<CardStatementEntity>> = statementDao.observeForAccount(accountId)
    fun observeAllStatements(): Flow<List<CardStatementEntity>> = statementDao.observeAssigned()
    suspend fun allStatements(): List<CardStatementEntity> = statementDao.getAssigned()
    suspend fun cards(): List<AccountEntity> = accountDao.getAllSync().filter { it.kind == com.expensetracker.data.db.AccountKind.CREDIT_CARD && !it.isHidden }

    suspend fun updateCard(card: AccountEntity) = accountDao.upsertAll(listOf(card))

    /**
     * Stores a statement SMS against its card (created if new). Fills the card's
     * billing / due day from the first statement if the user hasn't set them.
     */
    suspend fun saveStatement(source: String, sender: String?, body: String, receivedAt: Long, s: StatementParser.Statement) {
        val card = s.cardTail?.let { tail ->
            accountDao.getAllSync().firstOrNull { it.kind == AccountKind.CREDIT_CARD && (it.last4.endsWith(tail) || tail.endsWith(it.last4)) }
                ?: run {
                    val id = accountDao.findOrCreate(AccountIdentity.institution(sender), tail, AccountKind.CREDIT_CARD)
                    accountDao.getAllSync().first { it.id == id }
                }
        }
        statementDao.insert(
            CardStatementEntity(
                accountId = card?.id, cardTail = s.cardTail, totalDuePaise = s.totalDuePaise,
                minDuePaise = s.minDuePaise, dueDate = s.dueDate, receivedAt = receivedAt,
                messageHash = HashComputer.messageHash(source, sender, body)
            )
        )
        if (card != null && (card.billingDay == null || card.dueDay == null)) {
            val day = { ms: Long -> Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.DAY_OF_MONTH) }
            accountDao.upsertAll(listOf(card.copy(
                billingDay = card.billingDay ?: day(receivedAt),
                dueDay     = card.dueDay ?: s.dueDate?.let(day)
            )))
        }
    }
}
