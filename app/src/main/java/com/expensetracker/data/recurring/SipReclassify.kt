package com.expensetracker.data.recurring

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.parser.TxnKindDetector

/**
 * One-time Phase 4 change the user explicitly approved (2026-12-03): SIP debits
 * the user edited by hand also become INVESTMENT — but only mandate / AutoPay /
 * SIP debits to a fund platform whose amount matches a SIP (the same merchant
 * and exact amount debited as a SIP at least twice). Only `type` changes; the
 * category and the user-edited flag stay. Runs once at upgrade, so a later
 * manual change back to EXPENSE is respected. Pure.
 */
object SipReclassify {

    fun changes(rows: List<TransactionEntity>): List<TransactionEntity> {
        val sips = rows.filter {
            it.direction == Direction.DEBIT && it.status == TxnStatus.POSTED && it.merchantKey != null &&
            TxnKindDetector.isSipDebit(it.rawBody)
        }
        val sipAmounts = sips.groupBy { it.merchantKey!! to it.amountPaise }.filterValues { it.size >= 2 }.keys
        return sips.filter {
            it.isUserEdited && it.type != TxnType.INVESTMENT && (it.merchantKey!! to it.amountPaise) in sipAmounts
        }.map { it.copy(type = TxnType.INVESTMENT) }
    }
}
