package com.expensetracker.data.repo

import com.expensetracker.data.db.MerchantAliasDao
import com.expensetracker.data.db.MerchantAliasEntity
import com.expensetracker.data.db.MerchantRuleDao
import com.expensetracker.data.db.MerchantRuleEntity
import com.expensetracker.data.db.RuleMatchType
import com.expensetracker.parser.MerchantAliases
import com.expensetracker.parser.MerchantNormalizer
import com.expensetracker.sms.MerchantDictionary
import kotlinx.coroutines.flow.Flow

/**
 * Merchant identity (normaliser + aliases + dictionary) and user merchant rules.
 * [dictionary] is lazy because loading it reads an asset.
 */
class MerchantRepository(
    private val ruleDao: MerchantRuleDao,
    private val aliasDao: MerchantAliasDao,
    private val dictionary: () -> MerchantDictionary
) {
    @Volatile private var aliasCache: Map<String, String>? = null

    private suspend fun aliases(): Map<String, String> =
        aliasCache ?: aliasDao.getAll().associate { it.alias to it.merchantKey }.also { aliasCache = it }

    suspend fun normalize(rawMerchant: String?, body: String?): MerchantNormalizer.Result {
        val dict = dictionary()
        return MerchantNormalizer.normalize(rawMerchant, body, aliases()) { dict.isKnown(it) }
    }

    /** Seeds aliases from the asset lines (REPLACE, so asset edits win). */
    suspend fun seedAliases(lines: List<String>) {
        val parsed = MerchantAliases.parse(lines)
        aliasDao.upsertAll(parsed.map { (alias, key) -> MerchantAliasEntity(alias, key) })
        aliasCache = null
    }

    // ── Rules ────────────────────────────────────────────────────────────────

    suspend fun findRule(merchantKey: String): MerchantRuleEntity? = ruleDao.findByKey(merchantKey)

    suspend fun recordHit(ruleId: Long) = ruleDao.recordHit(ruleId)

    /** Creates or replaces the rule for [merchantKey]; returns the new rule id. */
    suspend fun upsertRule(merchantKey: String, categoryId: Long, now: Long = System.currentTimeMillis()): Long =
        ruleDao.upsert(
            MerchantRuleEntity(
                merchantKey = merchantKey,
                matchType   = RuleMatchType.EXACT,
                categoryId  = categoryId,
                createdAt   = now
            )
        )

    suspend fun restoreRule(rule: MerchantRuleEntity) = ruleDao.upsert(rule)

    suspend fun deleteRule(id: Long) = ruleDao.deleteById(id)

    suspend fun deleteRuleForKey(merchantKey: String) = ruleDao.deleteByKey(merchantKey)

    suspend fun insertAllRules(rules: List<MerchantRuleEntity>) = ruleDao.insertAll(rules)

    fun observeRules(): Flow<List<MerchantRuleEntity>> = ruleDao.observeAll()

    suspend fun getAllRules(): List<MerchantRuleEntity> = ruleDao.getAllSync()
}
