package com.expensetracker.capture

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.SmsTemplateDao
import com.expensetracker.data.db.UnrecognizedDao
import com.expensetracker.data.db.UnrecognizedMessageEntity
import com.expensetracker.parser.AccountIdentity
import com.expensetracker.parser.HashComputer
import com.expensetracker.parser.SmsTemplate
import com.expensetracker.parser.TransactionCandidate
import com.expensetracker.parser.TransactionParser
import com.expensetracker.parser.UnrecognizedFilter

/** The pipeline's view of the Unrecognized inbox: sender templates, and parking messages it could not read. */
class UnrecognizedStore(private val dao: UnrecognizedDao, private val templates: SmsTemplateDao) {

    /** A candidate from one of the sender's templates, or null. SMS only. */
    suspend fun fromTemplates(parser: TransactionParser, body: String, sender: String?, at: Long, source: String): TransactionCandidate? {
        if (source != "SMS") return null
        for (t in templates.forSender(AccountIdentity.institution(sender))) {
            val m = SmsTemplate.match(t.pattern, body) ?: continue
            templates.recordHit(t.id)
            return parser.fromTemplate(body, sender, at, source, m, isExpense = t.direction == Direction.DEBIT)
        }
        return null
    }

    /** Parks [body] in the inbox if it looks like a bank transaction. Returns true if it is a candidate. */
    suspend fun recordIfCandidate(source: String, sender: String?, body: String, at: Long): Boolean {
        if (!UnrecognizedFilter.isCandidate(source, sender, body)) return false
        dao.insert(UnrecognizedMessageEntity(sender = sender, body = body, receivedAt = at,
            messageHash = HashComputer.messageHash(source, sender, body)))
        return true
    }
}
