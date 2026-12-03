package com.expensetracker.data.recurring

import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnStatus
import com.expensetracker.data.db.TxnType
import com.expensetracker.parser.TxnKindDetector

/**
 * Finds monthly recurring payments (spec Phase 4). Pure Kotlin, unit-tested.
 *
 * An item is (merchant key, amount, day of month):
 *  - amounts within 10% of each other (exactly equal for SIPs);
 *  - days of month within ±4 (wrapping round month ends);
 *  - at most one payment per month (daily merchants like a canteen never qualify).
 * Keyword path (SIP, NACH, ACH, AutoPay, mandate, ECS, standing instruction, EMI):
 * paid in ≥2 of the last 3 months. Pattern path: ≥3 of the last 4 months.
 * Payments to people (P2P) always need the pattern path; merchants paid more
 * than 4 times a month (canteen, cabs) need a keyword. The last payment must
 * be within 45 days (still active). Items the user has (any status, including
 * DISMISSED) are never suggested again.
 */
object RecurringDetector {

    private const val TOLERANCE_PCT = 10
    private const val DAY_WINDOW = 4
    private const val ACTIVE_DAYS = 45

    private val KEYWORDS = Regex(
        """(?i)\b(sip|nach|ach|ecs|emi)\b|auto\s*pay|autodebit|auto\s*debit|e-?mandate|mandate|standing\s+instruction|si\s+executed"""
    )
    private val SUBSCRIPTION = Regex(
        """(?i)netflix|spotify|prime|hotstar|youtube|apple\.com|google\s*(one|play)|jio\s*(saavn|cinema)|zee5|sonyliv|icloud|linkedin|chatgpt|openai|claude|adobe|microsoft"""
    )
    private val BILL = Regex("""(?i)electricity|broadband|postpaid|airtel|jio|vodafone|\bvi\b|bescom|tata\s*power|adani|mahanagar|gas|water|dth|tata\s*play|insurance|lic\b|premium""")
    private val RENT = Regex("""(?i)\brent\b|nobroker|housing|landlord|society|maintenance""")

    data class Suggestion(
        val merchantKey: String,
        val label: String,
        val expectedPaise: Long,
        val tolerancePct: Int,
        val dayOfMonth: Int,
        val accountId: Long?,
        val kind: RecurringKind,
        val monthsSeen: Int
    ) {
        fun toEntity(now: Long) = RecurringEntity(
            merchantKey = merchantKey, label = label, expectedPaise = expectedPaise, tolerancePct = tolerancePct,
            dayOfMonth = dayOfMonth, accountId = accountId, status = RecurringStatus.DETECTED, kind = kind, createdAt = now
        )
    }

    /**
     * @param rows     transactions (any; filtered here)
     * @param existing all recurring items, including dismissed ones
     * @param isP2p    whether a merchant key is a person
     */
    fun detect(rows: List<TransactionEntity>, existing: List<RecurringEntity>, now: Long, isP2p: (String) -> Boolean): List<Suggestion> {
        val thisMonth = MonthMath.monthIndex(now)
        val debits = rows.filter {
            it.direction == Direction.DEBIT && it.status == TxnStatus.POSTED && it.parentId == null &&
            it.merchantKey != null && it.occurredAt <= now &&
            MonthMath.monthIndex(it.occurredAt) >= thisMonth - 3 &&
            (it.type == TxnType.EXPENSE || it.type == TxnType.INVESTMENT || it.type == TxnType.TRANSFER)
        }
        val out = mutableListOf<Suggestion>()
        for ((key, group) in debits.groupBy { it.merchantKey!! }) {
            val p2p = isP2p(key)
            if (group.any { it.type == TxnType.TRANSFER } && !p2p) continue        // own-account transfers
            // A merchant paid more than 4 times a month without a mandate (canteen, cabs) needs a keyword.
            val plain = group.filter { !KEYWORDS.containsMatchIn(it.rawBody) }
            val frequent = plain.size > 4 * group.map { MonthMath.monthIndex(it.occurredAt) }.distinct().size
            for (amountCluster in clusterByAmount(group)) {
                val sip = amountCluster.any { TxnKindDetector.isSipDebit(it.rawBody) }
                val cluster = if (sip) amountCluster.filter { it.amountPaise == amountCluster.first().amountPaise } else amountCluster
                // A merchant paid this amount more than 3 times in a month (canteen, cab) is not a bill.
                if (cluster.groupBy { MonthMath.monthIndex(it.occurredAt) }.values.any { it.size > 3 }) continue
                for (dayCluster in clusterByDay(cluster)) {
                    suggestion(key, dayCluster, sip, p2p, frequent, thisMonth, now)
                        ?.takeIf { s -> existing.none { covers(it, s) } && out.none { covers(it, s) } }
                        ?.let(out::add)
                }
            }
        }
        return out.sortedByDescending { it.expectedPaise }
    }

    private fun suggestion(key: String, rows: List<TransactionEntity>, sip: Boolean, p2p: Boolean, frequent: Boolean, thisMonth: Int, now: Long): Suggestion? {
        val byMonth = rows.groupBy { MonthMath.monthIndex(it.occurredAt) }
        if (byMonth.values.any { it.size > 1 }) return null                       // more than monthly
        val last = rows.maxBy { it.occurredAt }
        if (now - last.occurredAt > ACTIVE_DAYS * MonthMath.DAY) return null
        // A SIP mandate is strong evidence even if the normaliser thinks the payee is a person.
        val keyword = sip || (!p2p && rows.any { KEYWORDS.containsMatchIn(it.rawBody) })
        val in3 = byMonth.keys.count { it >= thisMonth - 2 }
        val in4 = byMonth.keys.count { it >= thisMonth - 3 }
        if (!((keyword && in3 >= 2) || (!frequent && in4 >= 3))) return null
        val body = rows.joinToString(" ") { it.rawBody + " " + (it.merchant ?: "") }
        val kind = when {
            sip || last.type == TxnType.INVESTMENT -> RecurringKind.SIP
            Regex("""(?i)\bemi\b""").containsMatchIn(body) -> RecurringKind.EMI
            SUBSCRIPTION.containsMatchIn(body) -> RecurringKind.SUBSCRIPTION
            RENT.containsMatchIn(body) -> RecurringKind.RENT
            BILL.containsMatchIn(body) -> RecurringKind.BILL
            else -> RecurringKind.OTHER
        }
        val days = rows.map { MonthMath.dayOfMonth(it.occurredAt) }.sorted()
        return Suggestion(
            merchantKey = key,
            label = last.merchant ?: key,
            expectedPaise = last.amountPaise,
            tolerancePct = if (sip) 0 else TOLERANCE_PCT,
            dayOfMonth = days[days.size / 2],
            accountId = last.accountId,
            kind = kind,
            monthsSeen = byMonth.size
        )
    }

    /** True if [item] already describes [s] (same merchant, amount in tolerance, day ±4). */
    fun covers(item: RecurringEntity, s: Suggestion): Boolean =
        item.merchantKey == s.merchantKey && amountMatches(item.expectedPaise, maxOf(item.tolerancePct, s.tolerancePct), s.expectedPaise) &&
        MonthMath.dayDistance(item.dayOfMonth, s.dayOfMonth) <= DAY_WINDOW

    private fun covers(a: Suggestion, b: Suggestion) =
        a.merchantKey == b.merchantKey && a.expectedPaise == b.expectedPaise && MonthMath.dayDistance(a.dayOfMonth, b.dayOfMonth) <= DAY_WINDOW

    fun amountMatches(expected: Long, tolerancePct: Int, actual: Long): Boolean =
        if (tolerancePct <= 0) actual == expected
        else kotlin.math.abs(actual - expected) * 100 <= expected * tolerancePct

    private fun clusterByAmount(rows: List<TransactionEntity>): List<List<TransactionEntity>> {
        val clusters = mutableListOf<MutableList<TransactionEntity>>()
        for (r in rows.sortedBy { it.amountPaise }) {
            val c = clusters.lastOrNull()
            if (c != null && amountMatches(c.first().amountPaise, TOLERANCE_PCT, r.amountPaise)) c += r else clusters += mutableListOf(r)
        }
        return clusters
    }

    /** Greedy: anchor on the day with most neighbours (±4, wrapping), take them, repeat. */
    private fun clusterByDay(rows: List<TransactionEntity>): List<List<TransactionEntity>> {
        val left = rows.toMutableList()
        val out = mutableListOf<List<TransactionEntity>>()
        while (left.isNotEmpty()) {
            val anchor = left.maxBy { a -> left.count { MonthMath.dayDistance(MonthMath.dayOfMonth(it.occurredAt), MonthMath.dayOfMonth(a.occurredAt)) <= DAY_WINDOW } }
            val d = MonthMath.dayOfMonth(anchor.occurredAt)
            val take = left.filter { MonthMath.dayDistance(MonthMath.dayOfMonth(it.occurredAt), d) <= DAY_WINDOW }
            out += take; left.removeAll(take.toSet())
        }
        return out
    }
}
