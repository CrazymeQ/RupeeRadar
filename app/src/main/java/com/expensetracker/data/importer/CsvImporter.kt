package com.expensetracker.data.importer

import android.content.Context
import android.net.Uri
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnSource
import com.expensetracker.data.db.defaultTypeFor
import com.expensetracker.money.Money
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Imports transactions from a user-supplied CSV file.
 *
 * Expected CSV format (header row required, column order flexible):
 *   date, amount, merchant, category, note
 *
 * Date formats accepted:
 *   dd-MM-yyyy, yyyy-MM-dd, dd/MM/yyyy, d-M-yyyy, d/M/yyyy, dd-MM-yy
 *
 * Matching logic (per row):
 *  - If an existing transaction has the same calendar day AND amount within ₹0.50:
 *      → update its category + merchant with the values from the CSV
 *  - Otherwise:
 *      → insert a new IMPORT transaction (debit by default)
 *
 * Categories are looked up by name (case-insensitive). Unknown category names
 * are silently ignored and the transaction is marked needsReview.
 */
class CsvImporter(
    private val context: Context,
    private val txRepo: TransactionRepository,
    private val catRepo: CategoryRepository
) {

    data class ImportResult(
        val matched:  Int,          // existing transactions updated
        val inserted: Int,          // new IMPORT transactions created
        val skipped:  Int,          // rows skipped (parse errors)
        val errors:   List<String>  // human-readable error descriptions
    )

    private val DATE_FORMATS = listOf(
        SimpleDateFormat("dd-MM-yyyy", Locale.US),
        SimpleDateFormat("yyyy-MM-dd", Locale.US),
        SimpleDateFormat("dd/MM/yyyy", Locale.US),
        SimpleDateFormat("d-M-yyyy",   Locale.US),
        SimpleDateFormat("d/M/yyyy",   Locale.US),
        SimpleDateFormat("dd-MM-yy",   Locale.US),
        SimpleDateFormat("MM/dd/yyyy", Locale.US),
        SimpleDateFormat("dd MMM yyyy", Locale.US),
        SimpleDateFormat("d MMM yyyy",  Locale.US),
    )

    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val lines = try {
            context.contentResolver.openInputStream(uri)
                ?.use { it.bufferedReader().readLines() }
                ?: return@withContext ImportResult(0, 0, 0, listOf("Cannot open file"))
        } catch (e: Exception) {
            return@withContext ImportResult(0, 0, 0, listOf("File read error: ${e.message}"))
        }

        if (lines.size < 2) {
            return@withContext ImportResult(0, 0, 0, listOf("File is empty or has no data rows"))
        }

        // ── Parse header ──────────────────────────────────────────────────────
        val header = lines[0].trim().parseCsvRow().map { it.lowercase().trim() }
        val dateIdx     = header.indexOf("date")
        val amountIdx   = header.indexOfFirst { it in listOf("amount", "debit", "credit") }
        val merchantIdx = header.indexOfFirst { it in listOf("merchant", "description", "payee", "name") }
        val categoryIdx = header.indexOfFirst { it in listOf("category", "cat") }
        val noteIdx     = header.indexOfFirst { it in listOf("note", "notes", "memo", "remarks") }
        val typeIdx     = header.indexOfFirst { it in listOf("type", "txn type", "transaction type") }

        if (dateIdx < 0 || amountIdx < 0) {
            return@withContext ImportResult(
                0, 0, 0,
                listOf("CSV must have a 'date' column and an 'amount' column (got: $header)")
            )
        }

        // ── Load categories for name → id lookup ──────────────────────────────
        val categoryByName = catRepo.getAllSync().associateBy { it.name.lowercase() }

        var matched  = 0
        var inserted = 0
        var skipped  = 0
        val errors   = mutableListOf<String>()

        for ((idx, line) in lines.drop(1).withIndex()) {
            if (line.isBlank()) continue
            val rowNum = idx + 2   // 1-based, header = row 1
            val cols   = line.parseCsvRow()

            try {
                val amountRaw   = cols.getOrNull(amountIdx)?.trim()
                val amountPaise = amountRaw?.removePrefix("₹")?.let { Money.parseToPaise(it) }
                if (amountPaise == null || amountPaise <= 0L) {
                    errors += "Row $rowNum: invalid amount '$amountRaw'"
                    skipped++
                    continue
                }

                val dateStr  = cols.getOrNull(dateIdx)?.trim()
                val dayStart = dateStr?.let { parseDayStart(it) }
                if (dayStart == null) {
                    errors += "Row $rowNum: unrecognised date '${dateStr ?: ""}'"
                    skipped++
                    continue
                }
                val dayEnd = dayStart + 86_400_000L - 1

                val merchant   = merchantIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it)?.trim()?.ifBlank { null } }
                val catName    = categoryIdx.takeIf { it >= 0 }?.let { cols.getOrNull(it)?.trim()?.ifBlank { null } }
                val note       = noteIdx.takeIf     { it >= 0 }?.let { cols.getOrNull(it)?.trim()?.ifBlank { null } }
                val typeStr    = typeIdx.takeIf     { it >= 0 }?.let { cols.getOrNull(it)?.trim()?.lowercase() }
                val isExpense  = typeStr?.let { it !in listOf("income", "credit", "salary") } ?: true
                val direction  = if (isExpense) Direction.DEBIT else Direction.CREDIT

                val categoryId = catName?.let { categoryByName[it.lowercase()]?.id }

                // ── Try to match an existing transaction ──────────────────────
                val existing = txRepo.findByAmountAndDay(amountPaise, dayStart, dayEnd)

                if (existing != null) {
                    // Never overwrite a row the user edited by hand.
                    if (!existing.isUserEdited) {
                        val updated = existing.copy(
                            categoryId    = categoryId  ?: existing.categoryId,
                            merchant      = merchant    ?: existing.merchant,
                            needsReview   = if (categoryId != null) false else existing.needsReview,
                            confidence    = if (categoryId != null) 1.0f  else existing.confidence,
                            categorizedBy = if (categoryId != null) CategorizedBy.USER_MANUAL else existing.categorizedBy
                        )
                        txRepo.update(updated)
                    }
                    matched++
                } else {
                    // ── Insert new IMPORT transaction ─────────────────────────
                    val hash = "import_${dayStart}_${amountPaise}_${merchant ?: ""}_$idx"
                    val tx = TransactionEntity(
                        rawSource   = TxnSource.IMPORT,
                        rawSender   = null,
                        rawBody     = note ?: if (merchant != null) "Imported: $merchant" else "Imported from CSV",
                        amountPaise = amountPaise,
                        currency    = "INR",
                        occurredAt  = dayStart + 43_200_000L,  // noon on that day
                        merchant    = merchant,
                        accountTail = null,
                        categoryId  = categoryId,
                        confidence  = if (categoryId != null) 1.0f else 0.5f,
                        needsReview = categoryId == null,
                        direction   = direction,
                        type        = defaultTypeFor(direction),
                        categorizedBy = if (categoryId != null) CategorizedBy.USER_MANUAL else CategorizedBy.NONE,
                        note        = note,
                        hash        = hash
                    )
                    val id = txRepo.insert(tx)
                    if (id > 0L) inserted++ else skipped++
                }
            } catch (e: Exception) {
                errors += "Row $rowNum: ${e.message}"
                skipped++
            }
        }

        ImportResult(matched, inserted, skipped, errors)
    }

    private fun parseDayStart(dateStr: String): Long? {
        for (fmt in DATE_FORMATS) {
            val date = runCatching { fmt.parse(dateStr) }.getOrNull() ?: continue
            val cal  = Calendar.getInstance()
            cal.time = date
            // Fix 2-digit year (e.g. "26" → 2026)
            if (cal.get(Calendar.YEAR) < 100) cal.set(Calendar.YEAR, cal.get(Calendar.YEAR) + 2000)
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        return null
    }

    /** Splits a CSV row respecting quoted fields that may contain commas. */
    private fun String.parseCsvRow(): List<String> {
        val result   = mutableListOf<String>()
        val current  = StringBuilder()
        var inQuotes = false
        for (ch in this) {
            when {
                ch == '"'              -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { result += current.toString().trim(); current.clear() }
                else                   -> current.append(ch)
            }
        }
        result += current.toString().trim()
        return result
    }
}
