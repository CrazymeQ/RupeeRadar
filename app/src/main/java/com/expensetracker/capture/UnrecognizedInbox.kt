package com.expensetracker.capture

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.IgnoredMessageDao
import com.expensetracker.data.db.IgnoredMessageEntity
import com.expensetracker.data.db.SmsTemplateDao
import com.expensetracker.data.db.SmsTemplateEntity
import com.expensetracker.data.db.UnrecognizedDao
import com.expensetracker.data.db.UnrecognizedMessageEntity
import com.expensetracker.parser.AccountIdentity
import com.expensetracker.parser.HashComputer
import com.expensetracker.parser.SmsTemplate
import kotlinx.coroutines.flow.Flow

/**
 * Unrecognized inbox actions: teach a sender's format (template → re-read
 * every waiting message from that sender), ignore a message, and the 30-day
 * text cleanup.
 */
class UnrecognizedInbox(
    private val dao: UnrecognizedDao,
    private val templateDao: SmsTemplateDao,
    private val pipeline: TransactionIngestionPipeline,
    private val ignoredMessageDao: IgnoredMessageDao
) {
    fun observeAll(): Flow<List<UnrecognizedMessageEntity>> = dao.observeAll()
    fun observeOpenCount(): Flow<Int> = dao.observeOpenCount()
    fun observeTemplates(): Flow<List<SmsTemplateEntity>> = templateDao.observeAll()

    data class Taught(val read: Int, val stillWaiting: Int)

    /**
     * Saves a template from [msg] (amount and optional merchant marked by the
     * user) and re-reads every waiting message from the same sender. Null if
     * the template would not even match [msg] itself.
     */
    suspend fun teach(msg: UnrecognizedMessageEntity, amount: IntRange, merchant: IntRange?, direction: Direction): Taught? {
        val body = msg.body ?: return null
        val pattern = SmsTemplate.build(body, amount, merchant)
        if (SmsTemplate.match(pattern, body) == null) return null
        val code = AccountIdentity.institution(msg.sender)
        templateDao.insert(SmsTemplateEntity(senderCode = code, pattern = pattern, direction = direction, createdAt = System.currentTimeMillis()))
        return reread(code)
    }

    /** Re-runs waiting messages from [code] through the pipeline; read ones leave the inbox. */
    suspend fun reread(code: String): Taught {
        var read = 0; var waiting = 0
        for (m in dao.getOpen().filter { AccountIdentity.institution(it.sender) == code }) {
            when (pipeline.ingest(m.body!!, m.sender, m.receivedAt, "SMS")) {
                is IngestResult.Inserted, IngestResult.Duplicate -> { dao.deleteById(m.id); read++ }
                is IngestResult.Rejected -> waiting++
            }
        }
        return Taught(read, waiting)
    }

    /** Not a transaction: drop it and never park it again on a re-scan. */
    suspend fun ignore(msg: UnrecognizedMessageEntity) {
        msg.body?.let { ignoredMessageDao.insertAll(listOf(IgnoredMessageEntity(HashComputer.messageHash("SMS", msg.sender, it), System.currentTimeMillis()))) }
        dao.deleteById(msg.id)
    }

    suspend fun deleteTemplate(id: Long) = templateDao.delete(id)

    /** Text goes after 30 days (the entry stays as a record); empty entries go after 180. */
    suspend fun cleanup(now: Long = System.currentTimeMillis()) {
        dao.clearBodiesBefore(now - 30 * DAY)
        dao.deleteEmptyBefore(now - 180 * DAY)
    }

    private companion object { const val DAY = 24 * 60 * 60 * 1000L }
}
