package com.expensetracker.data.db

import com.expensetracker.parser.AccountIdentity

/**
 * SQL and pure logic for the v1 → v2 migration, kept free of Android types so
 * `MigrationSql1To2Test` can check every CREATE statement against the exported
 * schema (`app/schemas/.../2.json`) on the JVM.
 *
 * Steps (run in order by [Migrations.MIGRATION_1_2]):
 *  1. Rebuild `transactions`: amount (REAL rupees) → amount_paise (rounded, always
 *     positive); is_expense → direction + type (EXPENSE/INCOME); method UNKNOWN,
 *     categorized_by NONE (origin unknown for v1 rows), status POSTED,
 *     is_user_edited 0, exclude_from_stats 0.
 *  2. Rebuild `budgets`: monthly_limit → monthly_limit_paise.
 *  3. Create accounts, merchant_rules, merchant_aliases, recurring, spend_view.
 *  4. Backfill accounts from (sender, account_tail) and set transactions.account_id
 *     (Kotlin loop using [planAccounts]).
 *
 * "Drop amount-based learned rules": v1 `category_rules` has no amount fields and
 * no seeded BODY_REGEX matches on amounts, so there is nothing to drop or convert.
 */
object MigrationSql1To2 {

    const val CREATE_TRANSACTIONS_NEW =
        "CREATE TABLE IF NOT EXISTS `transactions_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`raw_source` TEXT NOT NULL, `raw_sender` TEXT, `raw_body` TEXT NOT NULL, `amount_paise` INTEGER NOT NULL, " +
        "`currency` TEXT NOT NULL, `occurred_at` INTEGER NOT NULL, `merchant` TEXT, `merchant_key` TEXT, " +
        "`account_tail` TEXT, `account_id` INTEGER, `category_id` INTEGER, `confidence` REAL NOT NULL, " +
        "`needs_review` INTEGER NOT NULL, `direction` TEXT NOT NULL, `type` TEXT NOT NULL, `method` TEXT NOT NULL, " +
        "`categorized_by` TEXT NOT NULL, `ref_no` TEXT, `hash` TEXT NOT NULL, `linked_txn_id` INTEGER, " +
        "`parent_id` INTEGER, `recurring_id` INTEGER, `note` TEXT, `tags` TEXT, `exclude_from_stats` INTEGER NOT NULL, " +
        "`is_user_edited` INTEGER NOT NULL, `status` TEXT NOT NULL)"

    const val COPY_TRANSACTIONS =
        "INSERT INTO `transactions_new` (id, raw_source, raw_sender, raw_body, amount_paise, currency, " +
        "occurred_at, merchant, merchant_key, account_tail, account_id, category_id, confidence, needs_review, " +
        "direction, type, method, categorized_by, ref_no, hash, linked_txn_id, parent_id, recurring_id, note, " +
        "tags, exclude_from_stats, is_user_edited, status) " +
        "SELECT id, raw_source, raw_sender, raw_body, CAST(ROUND(ABS(amount) * 100) AS INTEGER), currency, " +
        "occurred_at, merchant, NULL, account_tail, NULL, category_id, confidence, needs_review, " +
        "CASE WHEN is_expense = 1 THEN 'DEBIT' ELSE 'CREDIT' END, " +
        "CASE WHEN is_expense = 1 THEN 'EXPENSE' ELSE 'INCOME' END, " +
        "'UNKNOWN', 'NONE', NULL, hash, NULL, NULL, NULL, NULL, NULL, 0, 0, 'POSTED' " +
        "FROM `transactions`"

    val TRANSACTION_INDICES = listOf(
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_hash` ON `transactions` (`hash`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_occurred_at` ON `transactions` (`occurred_at`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_category_id` ON `transactions` (`category_id`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_needs_review` ON `transactions` (`needs_review`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_merchant_key` ON `transactions` (`merchant_key`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_ref_no` ON `transactions` (`ref_no`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_account_id` ON `transactions` (`account_id`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_parent_id` ON `transactions` (`parent_id`)",
        "CREATE INDEX IF NOT EXISTS `index_transactions_linked_txn_id` ON `transactions` (`linked_txn_id`)"
    )

    const val CREATE_BUDGETS_NEW =
        "CREATE TABLE IF NOT EXISTS `budgets_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`category_id` INTEGER, `monthly_limit_paise` INTEGER NOT NULL, FOREIGN KEY(`category_id`) " +
        "REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

    const val COPY_BUDGETS =
        "INSERT INTO `budgets_new` (id, category_id, monthly_limit_paise) " +
        "SELECT id, category_id, CAST(ROUND(ABS(monthly_limit) * 100) AS INTEGER) FROM `budgets`"

    const val BUDGET_INDEX =
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_budgets_category_id` ON `budgets` (`category_id`)"

    val NEW_TABLES = listOf(
        "CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`institution` TEXT NOT NULL, `last4` TEXT NOT NULL, `kind` TEXT NOT NULL, `nickname` TEXT, " +
            "`is_hidden` INTEGER NOT NULL, `billing_day` INTEGER, `due_day` INTEGER, `credit_limit_paise` INTEGER, " +
            "`last_known_balance_paise` INTEGER, `balance_as_of` INTEGER)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_institution_last4` ON `accounts` (`institution`, `last4`)",
        "CREATE TABLE IF NOT EXISTS `merchant_rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`merchant_key` TEXT NOT NULL, `match_type` TEXT NOT NULL, `category_id` INTEGER NOT NULL, " +
            "`min_amount_paise` INTEGER, `max_amount_paise` INTEGER, `hit_count` INTEGER NOT NULL, " +
            "`created_at` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_merchant_rules_merchant_key` ON `merchant_rules` (`merchant_key`)",
        "CREATE INDEX IF NOT EXISTS `index_merchant_rules_category_id` ON `merchant_rules` (`category_id`)",
        "CREATE TABLE IF NOT EXISTS `merchant_aliases` (`alias` TEXT NOT NULL, `merchant_key` TEXT NOT NULL, " +
            "PRIMARY KEY(`alias`))",
        "CREATE TABLE IF NOT EXISTS `recurring` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`merchant_key` TEXT NOT NULL, `label` TEXT NOT NULL, `expected_paise` INTEGER NOT NULL, " +
            "`tolerance_pct` INTEGER NOT NULL, `day_of_month` INTEGER NOT NULL, `account_id` INTEGER, " +
            "`status` TEXT NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_recurring_merchant_key` ON `recurring` (`merchant_key`)"
    )

    /** Must equal Room's `CREATE VIEW` for [SpendView] — Room compares the SQL text. */
    val CREATE_SPEND_VIEW: String = "CREATE VIEW `spend_view` AS " + SpendView.SQL.trim()

    /** All statements of steps 1–3, in order. */
    val STATEMENTS: List<String> = buildList {
        add(CREATE_TRANSACTIONS_NEW)
        add(COPY_TRANSACTIONS)
        add("DROP TABLE `transactions`")
        add("ALTER TABLE `transactions_new` RENAME TO `transactions`")
        addAll(TRANSACTION_INDICES)
        add(CREATE_BUDGETS_NEW)
        add(COPY_BUDGETS)
        add("DROP TABLE `budgets`")
        add("ALTER TABLE `budgets_new` RENAME TO `budgets`")
        add(BUDGET_INDEX)
        addAll(NEW_TABLES)
        add(CREATE_SPEND_VIEW)
    }

    /** Step 4 input: one row per transaction that has an account tail. */
    data class TxnAccountRow(val txnId: Long, val sender: String?, val tail: String, val body: String)

    data class AccountKey(val institution: String, val last4: String)

    /**
     * Groups transactions into accounts. An account is CREDIT_CARD if any of its
     * messages says so, else WALLET if any says wallet, else SAVINGS.
     */
    fun planAccounts(rows: List<TxnAccountRow>): Map<AccountKey, Pair<AccountKind, List<Long>>> {
        val kinds = LinkedHashMap<AccountKey, AccountKind>()
        val txns  = LinkedHashMap<AccountKey, MutableList<Long>>()
        for (r in rows) {
            val key  = AccountKey(AccountIdentity.institution(r.sender), r.tail)
            val kind = AccountIdentity.kind(r.body)
            kinds[key] = strongest(kinds[key], kind)
            txns.getOrPut(key) { mutableListOf() } += r.txnId
        }
        return kinds.mapValues { (key, kind) -> kind to txns.getValue(key).toList() }
    }

    private fun strongest(a: AccountKind?, b: AccountKind): AccountKind {
        val rank = listOf(AccountKind.SAVINGS, AccountKind.CASH, AccountKind.WALLET, AccountKind.CREDIT_CARD)
        return if (a == null || rank.indexOf(b) > rank.indexOf(a)) b else a
    }
}
