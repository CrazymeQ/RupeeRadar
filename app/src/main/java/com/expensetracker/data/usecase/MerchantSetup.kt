package com.expensetracker.data.usecase

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.RuleRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.parser.MerchantAliases

/**
 * Phase 2 one-time data setup, run on every launch but gated by flags:
 *  - seed `merchant_aliases` from assets (re-seeds when [MerchantAliases.ASSET_VERSION] bumps);
 *  - move USER_TAUGHT merchant rules from v1 `category_rules` into `merchant_rules`
 *    (pattern → merchant key) and delete every `category_rules` row, retiring RuleSeed;
 *  - fill `merchant_key` on existing transactions. Category, type and
 *    user-edited rows are left as they are — only the key is added.
 * No schema change, so no Room migration.
 */
class MerchantSetup(
    private val context: Context,
    private val merchantRepository: MerchantRepository,
    private val ruleRepository: RuleRepository,
    private val transactionRepository: TransactionRepository
) {
    private val prefs get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun run() {
        if (prefs.getInt(KEY_ALIASES, 0) < MerchantAliases.ASSET_VERSION) {
            val lines = context.assets.open(MerchantAliases.ASSET).bufferedReader().use { it.readLines() }
            merchantRepository.seedAliases(lines)
            prefs.edit().putInt(KEY_ALIASES, MerchantAliases.ASSET_VERSION).apply()
        }
        if (!prefs.getBoolean(KEY_RULES, false)) {
            val moved = migrateCategoryRules(ruleRepository.getAllSync())
            ruleRepository.deleteAll()
            AppLog.d(TAG, "Moved $moved user rules to merchant_rules; category_rules cleared")
            prefs.edit().putBoolean(KEY_RULES, true).apply()
        }
        if (!prefs.getBoolean(KEY_KEYS, false)) {
            backfillMerchantKeys()
            prefs.edit().putBoolean(KEY_KEYS, true).apply()
        }
    }

    /** Sets merchant_key on rows that lack one (existing data, old backups). */
    suspend fun backfillMerchantKeys() {
        val rows = transactionRepository.getWithoutMerchantKey()
        rows.forEach { tx ->
            val key = merchantRepository.normalize(tx.merchant, tx.rawBody).key
            if (key != null) transactionRepository.setMerchantKey(tx.id, key)
        }
        AppLog.d(TAG, "Backfilled merchant_key on ${rows.size} rows")
    }

    /** Converts v1 rules (also used when restoring an old backup). Returns rules created. */
    suspend fun migrateCategoryRules(rules: List<CategoryRuleEntity>): Int {
        var n = 0
        for (r in rules) {
            if (r.source != CategoryRuleEntity.SOURCE_USER_TAUGHT) continue
            if (r.matchType != CategoryRuleEntity.TYPE_MERCHANT_CONTAINS &&
                r.matchType != CategoryRuleEntity.TYPE_MERCHANT_EXACT) continue
            val key = merchantRepository.normalize(r.pattern, null).key ?: continue
            if (merchantRepository.findRule(key) == null) {
                merchantRepository.upsertRule(key, r.categoryId)
                n++
            }
        }
        return n
    }

    companion object {
        private const val TAG = "MerchantSetup"
        private const val PREFS = "merchant_setup"
        private const val KEY_ALIASES = "aliases_version"
        private const val KEY_RULES   = "rules_migrated_v2"
        private const val KEY_KEYS    = "keys_backfilled_v2"
    }
}
