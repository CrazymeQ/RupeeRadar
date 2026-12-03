package com.expensetracker.data.repo

import com.expensetracker.data.db.CategoryRuleDao
import com.expensetracker.data.db.CategoryRuleEntity
import kotlinx.coroutines.flow.Flow

class RuleRepository(private val dao: CategoryRuleDao) {

    suspend fun seed(rules: List<CategoryRuleEntity>) {
        dao.insertAll(rules)
    }

    /** Returns new rule ID. */
    suspend fun insert(rule: CategoryRuleEntity): Long =
        dao.insert(rule)

    suspend fun update(rule: CategoryRuleEntity) =
        dao.update(rule)

    suspend fun deleteAll() = dao.deleteAll()

    suspend fun deleteById(id: Long) =
        dao.deleteById(id)

    fun observeAll(): Flow<List<CategoryRuleEntity>> = dao.observeAll()

    /**
     * Non-reactive snapshot — used by the rule engine when a new transaction
     * arrives and needs to be categorised immediately.
     */
    suspend fun getAllSync(): List<CategoryRuleEntity> = dao.getAllSync()

    /** Only user-confirmed rules (source = USER_TAUGHT, priority 100). */
    suspend fun getUserTaughtSync(): List<CategoryRuleEntity> = dao.getUserTaughtSync()

    suspend fun count(): Int = dao.count()
}
