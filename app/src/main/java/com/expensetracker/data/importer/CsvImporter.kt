package com.expensetracker.data.importer

import android.content.Context
import android.net.Uri
import com.expensetracker.AppLog
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.LearnCategoryUseCase
import com.expensetracker.data.usecase.Linker
import com.expensetracker.parser.HashComputer
import com.expensetracker.parser.MerchantExtractor
import com.expensetracker.parser.TransactionCandidate
import com.expensetracker.parser.toEntity
import com.expensetracker.sms.ExpenseCategorizer

/**
 * Bank-statement CSV import (spec Phase 5): read → user maps columns
 * ([CsvMapping]) → rows already in the app are skipped ([ImportDedup]) and
 * NEVER modified → the rest are inserted with source IMPORT, categorised like
 * captured messages, then linked (transfers, card payments, refunds).
 */
class CsvImporter(
    private val context: Context,
    private val txRepo: TransactionRepository,
    private val merchantRepository: MerchantRepository,
    private val categorizer: ExpenseCategorizer,
    private val learnCategoryUseCase: LearnCategoryUseCase,
    private val linker: Linker
) {
    data class Outcome(val added: Int, val alreadyThere: Int, val skipped: Int, val errors: List<String>)

    fun read(uri: Uri): CsvTable {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
        return CsvTable.parse(text)
    }

    suspend fun import(table: CsvTable, mapping: CsvMapping, accountId: Long?): Outcome {
        val mapped = CsvRowMapper.map(table, mapping)
        if (mapped.rows.isEmpty()) return Outcome(0, 0, mapped.skipped, mapped.errors)
        val day = 24 * 3_600_000L
        val existing = txRepo.inWindow(mapped.rows.minOf { it.occurredAt } - day, mapped.rows.maxOf { it.occurredAt } + day)
        val fresh = ImportDedup.newRows(mapped.rows, existing, accountId)

        val seen = HashMap<String, Int>()
        var added = 0
        for (r in fresh) {
            val desc = r.description.orEmpty()
            // Identical lines in one file (two coffees) get distinct hashes.
            val key = "${r.occurredAt}|${r.amountPaise}|${r.direction}|$desc"
            val n = seen.merge(key, 1, Int::plus)!!
            val candidate = TransactionCandidate(
                rawSource = SOURCE, rawSender = null, rawBody = desc, amountPaise = r.amountPaise,
                occurredAt = r.occurredAt, merchant = MerchantExtractor.extract(desc) ?: desc.take(40).ifBlank { null },
                accountTail = null, confidence = 1f, needsReview = false,
                isExpense = r.direction == com.expensetracker.data.db.Direction.DEBIT,
                hash = HashComputer.messageHash(SOURCE, null, "$key|$n"), refNo = r.refNo
            )
            val merchant = merchantRepository.normalize(candidate.merchant, desc)
            val rule = merchant.key?.let { merchantRepository.findRule(it) }
            val decision = categorizer.categorize(candidate, merchant, rule?.categoryId)
            val base = candidate.toEntity(decision.categoryId, decision.by, accountId)
            val id = txRepo.insert(base.copy(
                merchant = merchant.displayName ?: candidate.merchant, merchantKey = merchant.key,
                confidence = decision.confidence, needsReview = decision.needsReview || decision.categoryId == null,
                type = decision.type ?: base.type
            ))
            if (id > 0) added++
        }
        if (added > 0) { learnCategoryUseCase.reapplyAllMerchantRules(); linker.runAll() }
        AppLog.d("CsvImporter", "Import: added=$added already=${mapped.rows.size - fresh.size} skipped=${mapped.skipped}")
        return Outcome(added, mapped.rows.size - fresh.size, mapped.skipped, mapped.errors)
    }

    companion object { const val SOURCE = com.expensetracker.data.db.TxnSource.IMPORT }
}
