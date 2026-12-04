package com.expensetracker.security

import android.content.Context
import android.net.Uri
import com.expensetracker.AppLog
import com.expensetracker.capture.NotificationPackages
import com.expensetracker.data.db.BudgetEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.AccountKind
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.db.defaultTypeFor
import com.expensetracker.data.db.MerchantRuleEntity
import com.expensetracker.data.db.RuleMatchType
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.BudgetRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.usecase.MerchantSetup
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.math.BigDecimal
import java.math.RoundingMode
import org.json.JSONObject

/**
 * Handles encrypted backup/restore of the app database (§9.3).
 *
 * **Backup format:**
 *   AES-256-GCM encrypted blob (see [CryptoHelper]) wrapping UTF-8 JSON:
 *   ```json
 *   {
 *     "version": 1,
 *     "transactions": [...],
 *     "categories":   [...],
 *     "merchant_rules": [...],   // v4; v1–v3 had "rules" (category_rules)
 *     "budgets":      [...]
 *   }
 *   ```
 *
 * **Security:**
 *   Key = PBKDF2WithHmacSHA256(user passphrase, random 32-byte salt, 150k iterations).
 *   Salt + IV are prepended to the ciphertext by [CryptoHelper.encrypt].
 *   Wrong passphrase → [javax.crypto.AEADBadTagException] at decrypt time.
 *
 * **Restore idempotency:**
 *   Transactions are inserted with [OnConflictStrategy.IGNORE] (dedup by hash).
 *   Categories/rules/budgets are inserted with IGNORE so existing data is not
 *   overwritten. Users can wipe first (Settings → Wipe) then restore for a
 *   full replacement.
 */
class BackupManager(
    private val context: Context,
    private val txRepo:   TransactionRepository,
    private val catRepo:  CategoryRepository,
    private val budgetRepo: BudgetRepository,
    private val accountRepo: AccountRepository,
    private val merchantRepo: MerchantRepository,
    private val merchantSetup: MerchantSetup,
    private val ignoredMessageDao: com.expensetracker.data.db.IgnoredMessageDao,
    private val recurringDao: com.expensetracker.data.db.RecurringDao,
    private val smsTemplateDao: com.expensetracker.data.db.SmsTemplateDao,
    private val ledgerDao: com.expensetracker.data.db.LedgerDao? = null,
    private val goalDao: com.expensetracker.data.db.GoalDao? = null
) {

    companion object {
        private const val TAG       = "BackupManager"
        const val BACKUP_MIME_TYPE  = "application/octet-stream"
        const val BACKUP_EXTENSION  = ".etbak"
        /**
         * v1 — original (transactions + categories + rules + budgets)
         * v2 — preserves category IDs on restore; adds `settings` section
         *       (notification packages); transaction categoryId changes included
         */
        /**
         * 3 — paise amounts + v2 transaction fields + accounts (2 = rupees, still restorable)
         * 4 — `merchant_rules` replaces `rules`; old `rules` are converted on restore
         * 5 — `ignored_messages`: deleted messages stay deleted after restore + re-scan
         * 6 — `recurring` items (incl. dismissed ones, so they are not re-suggested)
         * 7 — `sms_templates` (user-taught SMS formats). Unrecognized message texts are not backed up.
         * 8 — category `parent_id`; `ledger` (lend/borrow), `goals` with their `contributions`
         */
        private const val VERSION   = 8
    }

    sealed class BackupResult {
        object Success                           : BackupResult()
        data class Failure(val message: String)  : BackupResult()
    }

    sealed class RestoreResult {
        data class Success(val imported: Int)        : RestoreResult()
        data class WrongPassphrase(val message: String) : RestoreResult()
        data class Failure(val message: String)      : RestoreResult()
    }

    // ── Export ────────────────────────────────────────────────────────────────

    /**
     * Serialise all DB rows → JSON → AES-256-GCM encrypt → write to [uri].
     *
     * [passphrase] is cleared (zeroed) after use regardless of success/failure.
     */
    suspend fun backup(uri: Uri, passphrase: CharArray): BackupResult =
        withContext(Dispatchers.IO) {
            try {
                val json = buildJson()
                AppLog.d(TAG, "Backup JSON built: ${json.length} chars")

                val plaintext  = json.toByteArray(Charsets.UTF_8)
                val ciphertext = CryptoHelper.encrypt(plaintext, passphrase)
                passphrase.fill('\u0000')

                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(ciphertext)
                } ?: return@withContext BackupResult.Failure("Cannot open output stream")

                AppLog.d(TAG, "Backup written: ${ciphertext.size} bytes")
                BackupResult.Success
            } catch (e: Exception) {
                passphrase.fill('\u0000')
                AppLog.e(TAG, "Backup failed", e)
                BackupResult.Failure(e.message ?: "Unknown error")
            }
        }

    // ── Restore ───────────────────────────────────────────────────────────────

    /**
     * Read encrypted blob from [uri], decrypt, parse JSON, insert to DB.
     *
     * Returns [RestoreResult.WrongPassphrase] when the GCM tag fails
     * (bad passphrase or corrupted file). Returns [RestoreResult.Success]
     * with the count of newly inserted transactions.
     */
    suspend fun restore(uri: Uri, passphrase: CharArray): RestoreResult =
        withContext(Dispatchers.IO) {
            try {
                val blob = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext RestoreResult.Failure("Cannot open backup file")

                val plaintext = try {
                    CryptoHelper.decrypt(blob, passphrase)
                } catch (e: javax.crypto.AEADBadTagException) {
                    passphrase.fill('\u0000')
                    return@withContext RestoreResult.WrongPassphrase("Wrong passphrase or corrupted file")
                } finally {
                    passphrase.fill('\u0000')
                }

                val imported = parseAndInsert(String(plaintext, Charsets.UTF_8))
                AppLog.d(TAG, "Restore complete: $imported transactions imported")
                RestoreResult.Success(imported)
            } catch (e: Exception) {
                passphrase.fill('\u0000')
                AppLog.e(TAG, "Restore failed", e)
                RestoreResult.Failure(e.message ?: "Unknown error")
            }
        }

    // ── JSON serialisation ────────────────────────────────────────────────────

    /**
     * Export the full database as a plain JSON string.
     * Used by [DriveAutoBackupWorker] to write an unencrypted snapshot to a
     * user-selected Drive/cloud folder via SAF.
     */
    suspend fun exportJsonString(): String = buildJson()

    /**
     * Restore from a plain JSON string (Drive auto-backup format).
     * Used by auto-restore on fresh install and by [DriveAutoBackupWorker].
     * Returns the number of transactions newly inserted.
     */
    suspend fun restoreFromJson(json: String): Int = withContext(Dispatchers.IO) {
        parseAndInsert(json)
    }

    private suspend fun buildJson(): String {
        val txs     = txRepo.observeAll().first()
        val cats    = catRepo.getAllSync()
        val rules   = merchantRepo.getAllRules()
        val budgets = budgetRepo.observeAll().first()
        val accounts = accountRepo.getAllSync()

        return JSONObject().apply {
            put("version",      VERSION)
            put("transactions", JSONArray().apply { txs.forEach     { put(txToJson(it)) } })
            put("categories",   JSONArray().apply { cats.forEach    { put(catToJson(it)) } })
            put("merchant_rules", JSONArray().apply { rules.forEach { put(merchantRuleToJson(it)) } })
            put("budgets",      JSONArray().apply { budgets.forEach { put(budgetToJson(it)) } })
            put("accounts",     JSONArray().apply { accounts.forEach { put(accountToJson(it)) } })
            put("settings",     buildSettings())
            put("ignored_messages", JSONArray().apply { ignoredMessageDao.getAll().forEach { put(it.messageHash) } })
            put("recurring",    JSONArray().apply { recurringDao.getAll().forEach { put(recurringToJson(it)) } })
            put("ledger", JSONArray().apply { ledgerDao?.getAll()?.forEach { e -> put(JSONObject().apply {
                put("person", e.person); put("direction", e.direction.name); put("amount_paise", e.amountPaise)
                put("occurred_at", e.occurredAt); put("note", e.note ?: JSONObject.NULL)
                put("source_txn_id", e.sourceTxnId ?: JSONObject.NULL); put("settled_at", e.settledAt ?: JSONObject.NULL)
                put("settle_txn_id", e.settleTxnId ?: JSONObject.NULL) }) } })
            put("goals", JSONArray().apply {
                val contrib = goalDao?.getContributions().orEmpty().groupBy { it.goalId }
                goalDao?.getGoals()?.forEach { g -> put(JSONObject().apply {
                    put("name", g.name); put("target_paise", g.targetPaise); put("created_at", g.createdAt); put("archived", g.archived)
                    put("contributions", JSONArray().apply { contrib[g.id].orEmpty().forEach { c -> put(JSONObject().apply {
                        put("amount_paise", c.amountPaise); put("at", c.at); put("note", c.note ?: JSONObject.NULL) }) } })
                }) }
            })
            put("sms_templates", JSONArray().apply { smsTemplateDao.getAll().forEach { t -> put(JSONObject().apply {
                put("sender_code", t.senderCode); put("pattern", t.pattern); put("direction", t.direction.name)
                put("created_at", t.createdAt); put("hit_count", t.hitCount) }) } })
        }.toString()
    }

    private suspend fun parseAndInsert(json: String): Int {
        val root        = JSONObject(json)
        val txArray     = root.getJSONArray("transactions")
        val catArray    = root.getJSONArray("categories")
        val budgetArray = root.getJSONArray("budgets")

        // ── Categories first (FK dependency) — preserve original IDs ─────────
        val categories = (0 until catArray.length()).map { jsonToCat(catArray.getJSONObject(it)) }
        runCatching { catRepo.insertOrIgnoreAll(categories) }

        // Rules: v4 merchant rules as-is; v1–v3 category rules converted (user-taught only)
        root.optJSONArray("merchant_rules")?.let { arr ->
            val rules = (0 until arr.length()).map { jsonToMerchantRule(arr.getJSONObject(it)) }
            runCatching { merchantRepo.insertAllRules(rules) }
        }
        root.optJSONArray("rules")?.let { arr ->
            val old = (0 until arr.length()).mapNotNull { runCatching { jsonToRule(arr.getJSONObject(it)) }.getOrNull() }
            runCatching { merchantSetup.migrateCategoryRules(old) }
        }
        // Accounts (v3+) — preserve IDs so transactions.account_id stays valid
        root.optJSONArray("accounts")?.let { arr ->
            val accounts = (0 until arr.length()).map { jsonToAccount(arr.getJSONObject(it)) }
            runCatching { accountRepo.upsertAll(accounts) }
        }

        for (i in 0 until budgetArray.length()) {
            runCatching { budgetRepo.upsert(jsonToBudget(budgetArray.getJSONObject(i))) }
        }

        root.optJSONArray("ignored_messages")?.let { arr ->
            val now = System.currentTimeMillis()
            runCatching { ignoredMessageDao.insertAll((0 until arr.length()).map {
                com.expensetracker.data.db.IgnoredMessageEntity(arr.getString(it), now) }) }
        }

        // Recurring (v6) — before transactions, keeping ids so recurring_id stays valid
        root.optJSONArray("recurring")?.let { arr ->
            val items = (0 until arr.length()).mapNotNull { runCatching { jsonToRecurring(arr.getJSONObject(it)) }.getOrNull() }
            val have = recurringDao.getAll().map { it.id }.toSet()
            runCatching { recurringDao.insertAll(items.filter { it.id !in have }) }
        }

        // Ledger (v8) — skip entries already present (same person, direction, amount, date)
        root.optJSONArray("ledger")?.let { arr ->
            val dao = ledgerDao ?: return@let
            val have = dao.getAll().map { listOf(it.person.lowercase(), it.direction.name, it.amountPaise, it.occurredAt) }.toSet()
            for (i in 0 until arr.length()) runCatching {
                val o = arr.getJSONObject(i)
                val e = com.expensetracker.data.db.LedgerEntryEntity(person = o.getString("person"),
                    direction = com.expensetracker.data.db.LedgerDirection.valueOf(o.getString("direction")),
                    amountPaise = o.getLong("amount_paise"), occurredAt = o.getLong("occurred_at"),
                    note = o.optStringOrNull("note"), sourceTxnId = o.optLongOrNull("source_txn_id"),
                    settledAt = o.optLongOrNull("settled_at"), settleTxnId = o.optLongOrNull("settle_txn_id"))
                if (listOf(e.person.lowercase(), e.direction.name, e.amountPaise, e.occurredAt) !in have) dao.insert(e)
            }
        }

        // Goals (v8) — a goal already present (same name + created time) is left as it is
        root.optJSONArray("goals")?.let { arr ->
            val dao = goalDao ?: return@let
            val have = dao.getGoals().map { it.name to it.createdAt }.toSet()
            for (i in 0 until arr.length()) runCatching {
                val o = arr.getJSONObject(i)
                val g = com.expensetracker.data.db.SavingsGoalEntity(name = o.getString("name"), targetPaise = o.getLong("target_paise"),
                    createdAt = o.getLong("created_at"), archived = o.optBoolean("archived"))
                if ((g.name to g.createdAt) in have) return@runCatching
                val id = dao.insert(g)
                val cs = o.optJSONArray("contributions") ?: return@runCatching
                dao.insertAllContributions((0 until cs.length()).map { j -> cs.getJSONObject(j).let { c ->
                    com.expensetracker.data.db.GoalContributionEntity(goalId = id, amountPaise = c.getLong("amount_paise"),
                        at = c.getLong("at"), note = c.optStringOrNull("note")) } })
            }
        }

        // SMS templates (v7) — skip ones already present
        root.optJSONArray("sms_templates")?.let { arr ->
            val have = smsTemplateDao.getAll().map { it.senderCode to it.pattern }.toSet()
            for (i in 0 until arr.length()) runCatching {
                val o = arr.getJSONObject(i)
                val t = com.expensetracker.data.db.SmsTemplateEntity(senderCode = o.getString("sender_code"), pattern = o.getString("pattern"),
                    direction = com.expensetracker.data.db.Direction.valueOf(o.getString("direction")),
                    createdAt = o.optLong("created_at"), hitCount = o.optInt("hit_count"))
                if ((t.senderCode to t.pattern) !in have) smsTemplateDao.insert(t)
            }
        }

        // ── Settings (optional — added in v2) ─────────────────────────────────
        root.optJSONObject("settings")?.let { restoreSettings(it) }

        // ── Transactions — categoryId references preserved IDs above ──────────
        var inserted = 0
        for (i in 0 until txArray.length()) {
            val id = runCatching { txRepo.insert(jsonToTx(txArray.getJSONObject(i))) }.getOrDefault(-1L)
            if (id > 0L) inserted++
        }
        // Older backups have no merchant_key — derive it so rules apply.
        runCatching { merchantSetup.backfillMerchantKeys() }
        return inserted
    }

    // ── Settings serialisation ────────────────────────────────────────────────

    private fun buildSettings() = JSONObject().apply {
        put("allowed_notification_packages", JSONArray().apply {
            NotificationPackages.loadAllowed(context).forEach { put(it) }
        })
    }

    private fun restoreSettings(obj: JSONObject) {
        obj.optJSONArray("allowed_notification_packages")?.let { arr ->
            val pkgs = (0 until arr.length()).map { arr.getString(it) }.toSet()
            if (pkgs.isNotEmpty()) NotificationPackages.saveAllowed(context, pkgs)
        }
    }

    // ── Entity ↔ JSON converters ──────────────────────────────────────────────

    private fun txToJson(t: TransactionEntity) = JSONObject().apply {
        put("id",                 t.id)
        put("raw_source",         t.rawSource)
        put("raw_sender",         t.rawSender ?: JSONObject.NULL)
        put("raw_body",           t.rawBody)
        put("amount_paise",       t.amountPaise)
        put("currency",           t.currency)
        put("occurred_at",        t.occurredAt)
        put("merchant",           t.merchant ?: JSONObject.NULL)
        put("merchant_key",       t.merchantKey ?: JSONObject.NULL)
        put("account_tail",       t.accountTail ?: JSONObject.NULL)
        put("account_id",         t.accountId ?: JSONObject.NULL)
        put("category_id",        t.categoryId ?: JSONObject.NULL)
        put("confidence",         t.confidence)
        put("needs_review",       t.needsReview)
        put("direction",          t.direction.name)
        put("type",               t.type.name)
        put("method",             t.method.name)
        put("categorized_by",     t.categorizedBy.name)
        put("ref_no",             t.refNo ?: JSONObject.NULL)
        put("hash",               t.hash)
        put("linked_txn_id",      t.linkedTxnId ?: JSONObject.NULL)
        put("parent_id",          t.parentId ?: JSONObject.NULL)
        put("recurring_id",       t.recurringId ?: JSONObject.NULL)
        put("note",               t.note ?: JSONObject.NULL)
        put("tags",               t.tags ?: JSONObject.NULL)
        put("exclude_from_stats", t.excludeFromStats)
        put("is_user_edited",     t.isUserEdited)
        put("status",             t.status.name)
    }

    /** Reads v3 (paise + full fields) and v2 (rupee `amount`, `is_expense`) backups. */
    private fun jsonToTx(o: JSONObject): TransactionEntity {
        val direction = o.optStringOrNull("direction")?.let { Direction.valueOf(it) }
            ?: if (o.optBoolean("is_expense", true)) Direction.DEBIT else Direction.CREDIT
        return TransactionEntity(
            rawSource        = o.getString("raw_source"),
            rawSender        = o.optStringOrNull("raw_sender"),
            rawBody          = o.getString("raw_body"),
            amountPaise      = if (o.has("amount_paise")) o.getLong("amount_paise") else rupeesToPaise(o.get("amount")),
            currency         = o.optString("currency", "INR"),
            occurredAt       = o.getLong("occurred_at"),
            merchant         = o.optStringOrNull("merchant"),
            merchantKey      = o.optStringOrNull("merchant_key"),
            accountTail      = o.optStringOrNull("account_tail"),
            accountId        = o.optLongOrNull("account_id"),
            categoryId       = o.optLongOrNull("category_id"),
            confidence       = o.getDouble("confidence").toFloat(),
            needsReview      = o.getBoolean("needs_review"),
            direction        = direction,
            type             = o.optStringOrNull("type")?.let { TxnType.valueOf(it) } ?: defaultTypeFor(direction),
            method           = o.optStringOrNull("method")?.let { PaymentMethod.valueOf(it) } ?: PaymentMethod.UNKNOWN,
            categorizedBy    = o.optStringOrNull("categorized_by")?.let { CategorizedBy.valueOf(it) } ?: CategorizedBy.NONE,
            refNo            = o.optStringOrNull("ref_no"),
            hash             = o.getString("hash"),
            linkedTxnId      = o.optLongOrNull("linked_txn_id"),
            parentId         = o.optLongOrNull("parent_id"),
            recurringId      = o.optLongOrNull("recurring_id"),
            note             = o.optStringOrNull("note"),
            tags             = o.optStringOrNull("tags"),
            excludeFromStats = o.optBoolean("exclude_from_stats", false),
            isUserEdited     = o.optBoolean("is_user_edited", false),
            status           = o.optStringOrNull("status")?.let { TxnStatus.valueOf(it) } ?: TxnStatus.POSTED
        )
    }

    private fun accountToJson(a: AccountEntity) = JSONObject().apply {
        put("id",                       a.id)
        put("institution",              a.institution)
        put("last4",                    a.last4)
        put("kind",                     a.kind.name)
        put("nickname",                 a.nickname ?: JSONObject.NULL)
        put("is_hidden",                a.isHidden)
        put("billing_day",              a.billingDay ?: JSONObject.NULL)
        put("due_day",                  a.dueDay ?: JSONObject.NULL)
        put("credit_limit_paise",       a.creditLimitPaise ?: JSONObject.NULL)
        put("last_known_balance_paise", a.lastKnownBalancePaise ?: JSONObject.NULL)
        put("balance_as_of",            a.balanceAsOf ?: JSONObject.NULL)
    }

    private fun jsonToAccount(o: JSONObject) = AccountEntity(
        id                    = o.getLong("id"),
        institution           = o.getString("institution"),
        last4                 = o.getString("last4"),
        kind                  = AccountKind.valueOf(o.getString("kind")),
        nickname              = o.optStringOrNull("nickname"),
        isHidden              = o.optBoolean("is_hidden", false),
        billingDay            = o.optLongOrNull("billing_day")?.toInt(),
        dueDay                = o.optLongOrNull("due_day")?.toInt(),
        creditLimitPaise      = o.optLongOrNull("credit_limit_paise"),
        lastKnownBalancePaise = o.optLongOrNull("last_known_balance_paise"),
        balanceAsOf           = o.optLongOrNull("balance_as_of")
    )

    private fun recurringToJson(r: com.expensetracker.data.db.RecurringEntity) = JSONObject().apply {
        put("id", r.id); put("merchant_key", r.merchantKey); put("label", r.label)
        put("expected_paise", r.expectedPaise); put("tolerance_pct", r.tolerancePct); put("day_of_month", r.dayOfMonth)
        put("account_id", r.accountId ?: JSONObject.NULL); put("status", r.status.name); put("kind", r.kind.name)
        put("months_remaining", r.monthsRemaining ?: JSONObject.NULL); put("created_at", r.createdAt)
    }

    private fun jsonToRecurring(o: JSONObject) = com.expensetracker.data.db.RecurringEntity(
        id = o.getLong("id"), merchantKey = o.getString("merchant_key"), label = o.getString("label"),
        expectedPaise = o.getLong("expected_paise"), tolerancePct = o.optInt("tolerance_pct", 10),
        dayOfMonth = o.getInt("day_of_month"), accountId = o.optLongOrNull("account_id"),
        status = com.expensetracker.data.db.RecurringStatus.valueOf(o.getString("status")),
        kind = runCatching { com.expensetracker.data.db.RecurringKind.valueOf(o.getString("kind")) }
            .getOrDefault(com.expensetracker.data.db.RecurringKind.OTHER),
        monthsRemaining = if (o.isNull("months_remaining")) null else o.optInt("months_remaining"),
        createdAt = o.optLong("created_at", 0)
    )

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key).ifBlank { null }

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (!has(key) || isNull(key)) null else getLong(key)

    /** v2 backups stored rupees as a JSON number; convert exactly via its decimal text. */
    private fun rupeesToPaise(value: Any): Long =
        BigDecimal(value.toString()).abs().movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()

    private fun catToJson(c: CategoryEntity) = JSONObject().apply {
        put("id",       c.id)
        put("name",     c.name)
        put("color_hex",c.colorHex)
        put("icon_key", c.iconKey)
        put("is_system",c.isSystem)
        put("parent_id",c.parentId ?: JSONObject.NULL)
    }

    private fun jsonToCat(o: JSONObject) = CategoryEntity(
        id       = o.optLong("id", 0L),   // preserve original ID so tx FK references stay valid
        name     = o.getString("name"),
        colorHex = o.getString("color_hex"),
        iconKey  = o.getString("icon_key"),
        isSystem = o.getBoolean("is_system"),
        parentId = o.optLongOrNull("parent_id")
    )

    private fun merchantRuleToJson(r: MerchantRuleEntity) = JSONObject().apply {
        put("id",               r.id)
        put("merchant_key",     r.merchantKey)
        put("match_type",       r.matchType.name)
        put("category_id",      r.categoryId)
        put("min_amount_paise", r.minAmountPaise ?: JSONObject.NULL)
        put("max_amount_paise", r.maxAmountPaise ?: JSONObject.NULL)
        put("hit_count",        r.hitCount)
        put("created_at",       r.createdAt)
    }

    private fun jsonToMerchantRule(o: JSONObject) = MerchantRuleEntity(
        id             = o.getLong("id"),
        merchantKey    = o.getString("merchant_key"),
        matchType      = RuleMatchType.valueOf(o.getString("match_type")),
        categoryId     = o.getLong("category_id"),
        minAmountPaise = o.optLongOrNull("min_amount_paise"),
        maxAmountPaise = o.optLongOrNull("max_amount_paise"),
        hitCount       = o.optInt("hit_count", 0),
        createdAt      = o.optLong("created_at", System.currentTimeMillis())
    )

    private fun jsonToRule(o: JSONObject) = CategoryRuleEntity(
        matchType  = o.getString("match_type"),
        pattern    = o.getString("pattern"),
        categoryId = o.getLong("category_id"),
        priority   = o.getInt("priority"),
        source     = o.getString("source")
    )

    private fun budgetToJson(b: BudgetEntity) = JSONObject().apply {
        put("id",            b.id)
        put("category_id",   b.categoryId ?: JSONObject.NULL)
        put("monthly_limit_paise", b.monthlyLimitPaise)
    }

    private fun jsonToBudget(o: JSONObject) = BudgetEntity(
        categoryId   = if (o.isNull("category_id")) null else o.getLong("category_id"),
        monthlyLimitPaise = if (o.has("monthly_limit_paise")) o.getLong("monthly_limit_paise")
                            else rupeesToPaise(o.get("monthly_limit"))
    )
}
