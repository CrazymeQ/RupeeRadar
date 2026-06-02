package com.expensetracker.security

import android.content.Context
import android.net.Uri
import com.expensetracker.AppLog
import com.expensetracker.capture.NotificationPackages
import com.expensetracker.data.db.BudgetEntity
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.CategoryRuleEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.repo.BudgetRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.RuleRepository
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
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
 *     "rules":        [...],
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
    private val ruleRepo: RuleRepository,
    private val budgetRepo: BudgetRepository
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
        private const val VERSION   = 2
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
        val rules   = ruleRepo.getAllSync()
        val budgets = budgetRepo.observeAll().first()

        return JSONObject().apply {
            put("version",      VERSION)
            put("transactions", JSONArray().apply { txs.forEach     { put(txToJson(it)) } })
            put("categories",   JSONArray().apply { cats.forEach    { put(catToJson(it)) } })
            put("rules",        JSONArray().apply { rules.forEach   { put(ruleToJson(it)) } })
            put("budgets",      JSONArray().apply { budgets.forEach { put(budgetToJson(it)) } })
            put("settings",     buildSettings())
        }.toString()
    }

    private suspend fun parseAndInsert(json: String): Int {
        val root        = JSONObject(json)
        val txArray     = root.getJSONArray("transactions")
        val catArray    = root.getJSONArray("categories")
        val ruleArray   = root.getJSONArray("rules")
        val budgetArray = root.getJSONArray("budgets")

        // ── Categories first (FK dependency) — preserve original IDs ─────────
        val categories = (0 until catArray.length()).map { jsonToCat(catArray.getJSONObject(it)) }
        runCatching { catRepo.insertOrIgnoreAll(categories) }

        for (i in 0 until ruleArray.length()) {
            runCatching { ruleRepo.insert(jsonToRule(ruleArray.getJSONObject(i))) }
        }
        for (i in 0 until budgetArray.length()) {
            runCatching { budgetRepo.upsert(jsonToBudget(budgetArray.getJSONObject(i))) }
        }

        // ── Settings (optional — added in v2) ─────────────────────────────────
        root.optJSONObject("settings")?.let { restoreSettings(it) }

        // ── Transactions — categoryId references preserved IDs above ──────────
        var inserted = 0
        for (i in 0 until txArray.length()) {
            val id = runCatching { txRepo.insert(jsonToTx(txArray.getJSONObject(i))) }.getOrDefault(-1L)
            if (id > 0L) inserted++
        }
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
        put("id",           t.id)
        put("raw_source",   t.rawSource)
        put("raw_sender",   t.rawSender ?: JSONObject.NULL)
        put("raw_body",     t.rawBody)
        put("amount",       t.amount)
        put("currency",     t.currency)
        put("occurred_at",  t.occurredAt)
        put("merchant",     t.merchant ?: JSONObject.NULL)
        put("account_tail", t.accountTail ?: JSONObject.NULL)
        put("category_id",  t.categoryId ?: JSONObject.NULL)
        put("confidence",   t.confidence)
        put("needs_review", t.needsReview)
        put("is_expense",   t.isExpense)
        put("hash",         t.hash)
    }

    private fun jsonToTx(o: JSONObject) = TransactionEntity(
        rawSource   = o.getString("raw_source"),
        rawSender   = o.optString("raw_sender").ifBlank { null },
        rawBody     = o.getString("raw_body"),
        amount      = o.getDouble("amount"),
        currency    = o.optString("currency", "INR"),
        occurredAt  = o.getLong("occurred_at"),
        merchant    = o.optString("merchant").ifBlank { null },
        accountTail = o.optString("account_tail").ifBlank { null },
        categoryId  = if (o.isNull("category_id")) null else o.getLong("category_id"),
        confidence  = o.getDouble("confidence").toFloat(),
        needsReview = o.getBoolean("needs_review"),
        isExpense   = o.getBoolean("is_expense"),
        hash        = o.getString("hash")
    )

    private fun catToJson(c: CategoryEntity) = JSONObject().apply {
        put("id",       c.id)
        put("name",     c.name)
        put("color_hex",c.colorHex)
        put("icon_key", c.iconKey)
        put("is_system",c.isSystem)
    }

    private fun jsonToCat(o: JSONObject) = CategoryEntity(
        id       = o.optLong("id", 0L),   // preserve original ID so tx FK references stay valid
        name     = o.getString("name"),
        colorHex = o.getString("color_hex"),
        iconKey  = o.getString("icon_key"),
        isSystem = o.getBoolean("is_system")
    )

    private fun ruleToJson(r: CategoryRuleEntity) = JSONObject().apply {
        put("id",           r.id)
        put("match_type",   r.matchType)
        put("pattern",      r.pattern)
        put("category_id",  r.categoryId)
        put("priority",     r.priority)
        put("source",       r.source)
    }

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
        put("monthly_limit", b.monthlyLimit)
    }

    private fun jsonToBudget(o: JSONObject) = BudgetEntity(
        categoryId   = if (o.isNull("category_id")) null else o.getLong("category_id"),
        monthlyLimit = o.getDouble("monthly_limit")
    )
}
