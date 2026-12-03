package com.expensetracker.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** v2 → v3: new tables exist, junk "null" accounts are removed, data kept. Validated against 3.json. */
@RunWith(AndroidJUnit4::class)
class MigrationV2toV3Test {

    private val dbName = "migration-test-2-3"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ExpenseDatabase::class.java)

    @Test
    fun migrate2To3_addsTablesAndClearsNullAccounts() {
        helper.createDatabase(dbName, 2).apply {
            execSQL("INSERT INTO accounts (id, institution, last4, kind, is_hidden) VALUES (1,'ICICIT','701','SAVINGS',0)")
            execSQL("INSERT INTO accounts (id, institution, last4, kind, is_hidden) VALUES (2,'SWIGGY','null','SAVINGS',0)")
            val cols = "(id, raw_source, raw_sender, raw_body, amount_paise, currency, occurred_at, merchant, account_tail, account_id, " +
                       "category_id, confidence, needs_review, direction, type, method, categorized_by, hash, exclude_from_stats, is_user_edited, status)"
            execSQL("INSERT INTO transactions $cols VALUES (1,'SMS','AX-ICICIT-S','Acct XX701 debited',50000,'INR',1700000000000,'A','701',1,NULL,1.0,0,'DEBIT','EXPENSE','UNKNOWN','NONE','h1',0,0,'POSTED')")
            execSQL("INSERT INTO transactions $cols VALUES (2,'SMS','VM-SWIGGY','Rs 99 paid',9900,'INR',1700000100000,'Swiggy','null',2,NULL,1.0,0,'DEBIT','EXPENSE','UNKNOWN','NONE','h2',0,1,'POSTED')")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 3, true, Migrations.MIGRATION_2_3)

        db.query("SELECT id, account_tail, account_id, amount_paise, is_user_edited FROM transactions ORDER BY id").use { c ->
            c.moveToNext(); assertEquals("701", c.getString(1)); assertEquals(1L, c.getLong(2)); assertEquals(50_000L, c.getLong(3))
            c.moveToNext(); assertNull(c.getString(1)); assertTrue(c.isNull(2)); assertEquals(9_900L, c.getLong(3)); assertEquals(1, c.getInt(4))
        }
        db.query("SELECT COUNT(*) FROM accounts").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.execSQL("INSERT INTO ignored_messages (message_hash, ignored_at) VALUES ('m1', 1)")
        db.execSQL("INSERT INTO card_statements (account_id, card_tail, total_due_paise, min_due_paise, due_date, received_at, message_hash) VALUES (1,'8800',824210,42000,NULL,1,'s1')")
        db.query("SELECT total_due_paise FROM card_statements").use { c -> c.moveToFirst(); assertEquals(731_540L, c.getLong(0)) }
    }

    @Test
    fun migrateAll1To3_opensWithRoom() {
        helper.createDatabase("migration-test-1-3", 1).close()
        helper.runMigrationsAndValidate("migration-test-1-3", 3, true, Migrations.MIGRATION_1_2, Migrations.MIGRATION_2_3).close()
    }
}
