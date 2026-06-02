package com.expensetracker.capture

import android.content.Context
import com.expensetracker.AppLog
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.io.File

/**
 * Reads the JSON file produced by tools/sms_classify.py and inserts every
 * classified transaction into the local database.
 *
 * File location (no extra permission needed — app's own external files dir):
 *   /sdcard/Android/data/com.expensetracker/files/classified_sms.json
 *
 * The same UNIQUE hash index that deduplicates the live SMS parser also
 * deduplicates here, so this can be run multiple times safely.
 */
class OllamaImportManager(
    private val context: Context,
    private val txRepo: TransactionRepository,
    private val catRepo: CategoryRepository
) {

    companion object {
        private const val TAG       = "OllamaImport"
        private const val FILE_NAME = "classified_sms.json"
    }

    data class ImportResult(
        val inserted:   Int = 0,
        val duplicates: Int = 0,
        val skipped:    Int = 0,
        val error:      String? = null
    )

    suspend fun run(): ImportResult {
        val file = File(context.getExternalFilesDir(null), FILE_NAME)
        if (!file.exists()) {
            AppLog.w(TAG, "classified_sms.json not found at ${file.absolutePath}")
            return ImportResult(error = "File not found. Run tools/sms_classify.py first.")
        }

        val json = runCatching { file.readText(Charsets.UTF_8) }.getOrElse {
            return ImportResult(error = "Cannot read file: ${it.message}")
        }

        val root = runCatching { JSONObject(json) }.getOrElse {
            return ImportResult(error = "Invalid JSON: ${it.message}")
        }

        val txArray = root.optJSONArray("transactions")
            ?: return ImportResult(error = "No 'transactions' array in file.")

        // Build a name→id map from the current categories
        val categories = catRepo.observeAll().first()
        val catByName  = categories.associateBy { it.name.lowercase() }

        var inserted   = 0
        var duplicates = 0
        var skipped    = 0

        for (i in 0 until txArray.length()) {
            val obj = txArray.optJSONObject(i) ?: continue

            val amount = obj.optDouble("amount", -1.0)
            if (amount <= 0.0) { skipped++; continue }

            val occurredAt  = obj.optLong("occurred_at", 0L)
            val merchant    = obj.optString("merchant").takeIf { it.isNotBlank() && it != "null" }
            val accountTail = obj.optString("account_tail").takeIf { it.isNotBlank() && it != "null" }
            val isExpense   = obj.optBoolean("is_expense", true)
            val rawSender   = obj.optString("raw_sender").takeIf { it.isNotBlank() }
            val rawBody     = obj.optString("raw_body", "")
            val confidence  = obj.optDouble("confidence", 0.95).toFloat()
            val needsReview = obj.optBoolean("needs_review", false)
            val hash        = obj.optString("hash").takeIf { it.isNotBlank() && it != "null" }
                ?: continue   // hash is mandatory for dedup

            val categoryName = obj.optString("category_name", "Other").lowercase()
            val categoryId   = catByName[categoryName]?.id

            val entity = TransactionEntity(
                rawSource   = "SMS",
                rawSender   = rawSender,
                rawBody     = rawBody,
                amount      = amount,
                currency    = "INR",
                occurredAt  = occurredAt,
                merchant    = merchant,
                accountTail = accountTail,
                categoryId  = categoryId,
                confidence  = confidence,
                needsReview = needsReview,
                isExpense   = isExpense,
                hash        = hash
            )

            val id = txRepo.insert(entity)
            if (id > 0) {
                inserted++
                AppLog.d(TAG, "Inserted id=$id amount=$amount merchant=$merchant")
            } else {
                duplicates++
                AppLog.d(TAG, "Duplicate skipped hash=$hash")
            }
        }

        AppLog.d(TAG, "Import done — inserted=$inserted duplicates=$duplicates skipped=$skipped")
        // Delete the file so it isn't re-imported accidentally on next tap
        file.delete()
        return ImportResult(inserted = inserted, duplicates = duplicates, skipped = skipped)
    }
}
