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

/** v4 → v5: new unrecognized_messages / sms_templates tables; existing data untouched. */
@RunWith(AndroidJUnit4::class)
class MigrationV4toV5Test {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ExpenseDatabase::class.java)

    @Test
    fun migrate4To5_addsTablesKeepsData() {
        helper.createDatabase("migration-test-4-5", 4).apply {
            execSQL("INSERT INTO recurring (id, merchant_key, label, expected_paise, tolerance_pct, day_of_month, account_id, status, kind, months_remaining, last_reminded_for, created_at) " +
                    "VALUES (1, 'netflix', 'Netflix', 64900, 10, 5, NULL, 'CONFIRMED', 'SUBSCRIPTION', NULL, NULL, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-4-5", 5, true, Migrations.MIGRATION_4_5)
        db.execSQL("INSERT INTO unrecognized_messages (sender, body, received_at, message_hash) VALUES ('AX-HDFCBK', 'Rs 1 x', 1, 'h')")
        db.execSQL("INSERT INTO sms_templates (sender_code, pattern, direction, created_at, hit_count) VALUES ('HDFCBK', 'p', 'DEBIT', 1, 0)")
        db.query("SELECT (SELECT COUNT(*) FROM recurring), (SELECT COUNT(*) FROM unrecognized_messages), (SELECT COUNT(*) FROM sms_templates)").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0)); assertEquals(1, c.getInt(1)); assertEquals(1, c.getInt(2))
        }
    }

    @Test
    fun migrateAll1To5_opensWithRoom() {
        helper.createDatabase("migration-test-1-5", 1).close()
        helper.runMigrationsAndValidate("migration-test-1-5", 5, true, *Migrations.ALL).close()
    }
}
