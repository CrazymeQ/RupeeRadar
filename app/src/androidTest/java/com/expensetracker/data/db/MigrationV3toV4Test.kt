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

/** v3 → v4: recurring gains kind / months_remaining / last_reminded_for / created_at; rows kept. */
@RunWith(AndroidJUnit4::class)
class MigrationV3toV4Test {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ExpenseDatabase::class.java)

    @Test
    fun migrate3To4_keepsRecurringAndAddsDefaults() {
        helper.createDatabase("migration-test-3-4", 3).apply {
            execSQL("INSERT INTO recurring (id, merchant_key, label, expected_paise, tolerance_pct, day_of_month, account_id, status) " +
                    "VALUES (1, 'netflix', 'Netflix', 64900, 10, 5, NULL, 'CONFIRMED')")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-3-4", 4, true, Migrations.MIGRATION_3_4)
        db.query("SELECT merchant_key, expected_paise, status, kind, months_remaining, last_reminded_for, created_at FROM recurring").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("netflix", c.getString(0)); assertEquals(64_900L, c.getLong(1)); assertEquals("CONFIRMED", c.getString(2))
            assertEquals("OTHER", c.getString(3)); assertTrue(c.isNull(4)); assertTrue(c.isNull(5)); assertTrue(c.getLong(6) > 0)
        }
    }

    @Test
    fun migrateAll1To4_opensWithRoom() {
        helper.createDatabase("migration-test-1-4", 1).close()
        helper.runMigrationsAndValidate("migration-test-1-4", 4, true, Migrations.MIGRATION_1_2, Migrations.MIGRATION_2_3, Migrations.MIGRATION_3_4).close()
    }
}
