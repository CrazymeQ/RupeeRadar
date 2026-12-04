package com.expensetracker.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** All schema migrations. Every schema change adds one here plus a MigrationTestHelper test. */
object Migrations {

    /** v1 → v2: paise, transaction type/direction/status/linking, accounts, spend_view. See [MigrationSql1To2]. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MigrationSql1To2.STATEMENTS.forEach { db.execSQL(it) }
            backfillAccounts(db)
        }
    }

    /** v2 → v3: ignored_messages, card_statements, junk-account cleanup. See [MigrationSql2To3]. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MigrationSql2To3.STATEMENTS.forEach { db.execSQL(it) }
        }
    }

    /** v3 → v4: recurring kind / months_remaining / last_reminded_for / created_at. See [MigrationSql3To4]. */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MigrationSql3To4.STATEMENTS.forEach { db.execSQL(it) }
        }
    }

    /** v4 → v5: Unrecognized inbox + sender templates. See [MigrationSql4To5]. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MigrationSql4To5.STATEMENTS.forEach { db.execSQL(it) }
        }
    }

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            MigrationSql5To6.STATEMENTS.forEach { db.execSQL(it) }
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)

    private fun backfillAccounts(db: SupportSQLiteDatabase) {
        val rows = mutableListOf<MigrationSql1To2.TxnAccountRow>()
        db.query(
            "SELECT id, raw_sender, account_tail, raw_body FROM transactions " +
            "WHERE account_tail IS NOT NULL AND account_tail != ''"
        ).use { c ->
            while (c.moveToNext()) {
                rows += MigrationSql1To2.TxnAccountRow(
                    txnId  = c.getLong(0),
                    sender = if (c.isNull(1)) null else c.getString(1),
                    tail   = c.getString(2),
                    body   = c.getString(3)
                )
            }
        }

        for ((key, value) in MigrationSql1To2.planAccounts(rows)) {
            val (kind, txnIds) = value
            db.execSQL(
                "INSERT OR IGNORE INTO accounts (institution, last4, kind, is_hidden) VALUES (?, ?, ?, 0)",
                arrayOf<Any>(key.institution, key.last4, kind.name)
            )
            val accountId = db.query(
                "SELECT id FROM accounts WHERE institution = ? AND last4 = ?",
                arrayOf<Any>(key.institution, key.last4)
            ).use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: continue
            txnIds.forEach { id ->
                db.execSQL("UPDATE transactions SET account_id = ? WHERE id = ?", arrayOf<Any>(accountId, id))
            }
        }
    }
}
