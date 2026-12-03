package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.DatabaseView

/**
 * THE inclusion filter for every spend / income total in the app (home, budgets,
 * analytics, insights). Screens must query this view through [SpendDao] and never
 * re-implement the filter on `transactions`.
 *
 * Rows with kind = 'SPEND':
 *  - type EXPENSE, status POSTED, not excluded, and not a split parent
 *    (split children are counted instead);
 *  - REFUNDs linked to such an expense, as a NEGATIVE amount in the original's
 *    category, so spend is net of refunds. Unlinked refunds are not counted.
 * Rows with kind = 'INCOME': type INCOME under the same status / exclusion / split rules.
 * TRANSFER, CC_BILL_PAYMENT and INVESTMENT never appear here.
 */
@DatabaseView(
    viewName = "spend_view",
    value = SpendView.SQL
)
data class SpendView(
    val id: Long,
    @ColumnInfo(name = "occurred_at")  val occurredAt: Long,
    @ColumnInfo(name = "category_id")  val categoryId: Long?,
    @ColumnInfo(name = "account_id")   val accountId: Long?,
    @ColumnInfo(name = "raw_sender")   val rawSender: String?,
    /** [KIND_SPEND] or [KIND_INCOME]. */
    val kind: String,
    /** Signed: refunds are negative. */
    @ColumnInfo(name = "amount_paise") val amountPaise: Long
) {
    companion object {
        const val KIND_SPEND  = "SPEND"
        const val KIND_INCOME = "INCOME"

        /** The view query. Also used verbatim by the v1→v2 migration. */
        const val SQL = """SELECT t.id AS id, t.occurred_at AS occurred_at, t.category_id AS category_id,
       t.account_id AS account_id, t.raw_sender AS raw_sender,
       'SPEND' AS kind, t.amount_paise AS amount_paise
FROM transactions t
WHERE t.type = 'EXPENSE' AND t.status = 'POSTED' AND t.exclude_from_stats = 0
  AND NOT EXISTS (SELECT 1 FROM transactions c WHERE c.parent_id = t.id)
UNION ALL
SELECT r.id, r.occurred_at, COALESCE(r.category_id, o.category_id),
       r.account_id, r.raw_sender,
       'SPEND', -r.amount_paise
FROM transactions r JOIN transactions o ON o.id = r.linked_txn_id
WHERE r.type = 'REFUND' AND r.status = 'POSTED' AND r.exclude_from_stats = 0
  AND o.type = 'EXPENSE' AND o.status = 'POSTED' AND o.exclude_from_stats = 0
UNION ALL
SELECT t.id, t.occurred_at, t.category_id, t.account_id, t.raw_sender,
       'INCOME', t.amount_paise
FROM transactions t
WHERE t.type = 'INCOME' AND t.status = 'POSTED' AND t.exclude_from_stats = 0
  AND NOT EXISTS (SELECT 1 FROM transactions c WHERE c.parent_id = t.id)"""
    }
}
