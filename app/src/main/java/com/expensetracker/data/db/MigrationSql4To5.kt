package com.expensetracker.data.db

/** v4 → v5 (Phase 5): Unrecognized inbox and per-sender SMS templates. New tables only. */
object MigrationSql4To5 {
    val STATEMENTS = listOf(
        "CREATE TABLE IF NOT EXISTS `unrecognized_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT, `body` TEXT, `received_at` INTEGER NOT NULL, `message_hash` TEXT NOT NULL)",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_unrecognized_messages_message_hash` ON `unrecognized_messages` (`message_hash`)",
        "CREATE INDEX IF NOT EXISTS `index_unrecognized_messages_received_at` ON `unrecognized_messages` (`received_at`)",
        "CREATE TABLE IF NOT EXISTS `sms_templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender_code` TEXT NOT NULL, `pattern` TEXT NOT NULL, `direction` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `hit_count` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_sms_templates_sender_code` ON `sms_templates` (`sender_code`)"
    )
}
