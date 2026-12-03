package com.expensetracker.data.db

/**
 * v3 → v4 (Phase 4): recurring items get a kind, EMI months remaining, the
 * last-reminded due date and a creation time. Existing items (from Phase 2
 * "Mark as recurring") become kind OTHER, created now.
 */
object MigrationSql3To4 {
    val STATEMENTS = listOf(
        "ALTER TABLE recurring ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'OTHER'",
        "ALTER TABLE recurring ADD COLUMN `months_remaining` INTEGER",
        "ALTER TABLE recurring ADD COLUMN `last_reminded_for` INTEGER",
        "ALTER TABLE recurring ADD COLUMN `created_at` INTEGER NOT NULL DEFAULT 0",
        "UPDATE recurring SET created_at = CAST(strftime('%s','now') AS INTEGER) * 1000"
    )
}
