package com.expensetracker.data.db

/**
 * v2 → v3 (Phase 3). Pure SQL so it can be dry-run with sqlite3.
 *  - ignored_messages: deleted messages a re-scan must not bring back.
 *  - card_statements: bank statement SMS (total / minimum due / due date).
 *  - v1 stored the text "null" as account_tail for messages without one, which
 *    created junk accounts (one per sender: SWIGGY, ZEPTON, …). Clear those;
 *    `AccountRepair` re-extracts tails from the message text at startup.
 */
object MigrationSql2To3 {
    val STATEMENTS = listOf(
        "CREATE TABLE IF NOT EXISTS `ignored_messages` (`message_hash` TEXT NOT NULL, `ignored_at` INTEGER NOT NULL, PRIMARY KEY(`message_hash`))",
        "CREATE TABLE IF NOT EXISTS `card_statements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `account_id` INTEGER, `card_tail` TEXT, `total_due_paise` INTEGER NOT NULL, `min_due_paise` INTEGER, `due_date` INTEGER, `received_at` INTEGER NOT NULL, `message_hash` TEXT NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_card_statements_message_hash` ON `card_statements` (`message_hash`)",
        "CREATE INDEX IF NOT EXISTS `index_card_statements_account_id` ON `card_statements` (`account_id`)",
        "UPDATE transactions SET account_id = NULL WHERE account_id IN (SELECT id FROM accounts WHERE last4 = 'null')",
        "UPDATE transactions SET account_tail = NULL WHERE account_tail = 'null'",
        "DELETE FROM accounts WHERE last4 = 'null'"
    )
}
