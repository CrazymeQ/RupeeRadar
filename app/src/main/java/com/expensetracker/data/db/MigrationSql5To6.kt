package com.expensetracker.data.db

/**
 * v5 → v6 (Phase 6): category parent (all existing categories stay top-level),
 * lend/borrow ledger, savings goals + contributions. No existing data changes.
 */
object MigrationSql5To6 {
    val STATEMENTS = listOf(
        "ALTER TABLE `categories` ADD COLUMN `parent_id` INTEGER",
        "CREATE INDEX IF NOT EXISTS `index_categories_parent_id` ON `categories` (`parent_id`)",
        "CREATE TABLE IF NOT EXISTS `ledger_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `person` TEXT NOT NULL, `direction` TEXT NOT NULL, `amount_paise` INTEGER NOT NULL, `occurred_at` INTEGER NOT NULL, `note` TEXT, `source_txn_id` INTEGER, `settled_at` INTEGER, `settle_txn_id` INTEGER)",
        "CREATE INDEX IF NOT EXISTS `index_ledger_entries_person` ON `ledger_entries` (`person`)",
        "CREATE INDEX IF NOT EXISTS `index_ledger_entries_settled_at` ON `ledger_entries` (`settled_at`)",
        "CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `target_paise` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `archived` INTEGER NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `goal_contributions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `goal_id` INTEGER NOT NULL, `amount_paise` INTEGER NOT NULL, `at` INTEGER NOT NULL, `note` TEXT, FOREIGN KEY(`goal_id`) REFERENCES `savings_goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        "CREATE INDEX IF NOT EXISTS `index_goal_contributions_goal_id` ON `goal_contributions` (`goal_id`)"
    )
}
