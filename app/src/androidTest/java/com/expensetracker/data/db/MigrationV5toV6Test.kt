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

/** v5 → v6: categories.parent_id (all top-level), ledger, goals; existing data untouched. */
@RunWith(AndroidJUnit4::class)
class MigrationV5toV6Test {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ExpenseDatabase::class.java)

    @Test
    fun migrate5To6_keepsCategoriesTopLevelAndAddsTables() {
        helper.createDatabase("migration-test-5-6", 5).apply {
            execSQL("INSERT INTO categories (id, name, color_hex, icon_key, is_system) VALUES (1, 'Dining', '#F00', 'food', 1)")
            execSQL("INSERT INTO categories (id, name, color_hex, icon_key, is_system) VALUES (2, 'Mine', '#0F0', 'other', 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-5-6", 6, true, Migrations.MIGRATION_5_6)
        db.query("SELECT COUNT(*), SUM(parent_id IS NULL) FROM categories").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(2, c.getInt(0)); assertEquals(2, c.getInt(1))
        }
        db.execSQL("UPDATE categories SET parent_id = 1 WHERE id = 2")
        db.execSQL("INSERT INTO ledger_entries (person, direction, amount_paise, occurred_at) VALUES ('Rahul', 'LENT', 50000, 1)")
        db.execSQL("INSERT INTO savings_goals (id, name, target_paise, created_at, archived) VALUES (1, 'Goa', 3000000, 1, 0)")
        db.execSQL("INSERT INTO goal_contributions (goal_id, amount_paise, at) VALUES (1, 500000, 2)")
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL("DELETE FROM savings_goals WHERE id = 1")      // contributions go with the goal
        db.query("SELECT (SELECT COUNT(*) FROM ledger_entries), (SELECT COUNT(*) FROM goal_contributions)").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0)); assertEquals(0, c.getInt(1))
        }
    }

    @Test
    fun migrateAll1To6_opensWithRoom() {
        helper.createDatabase("migration-test-1-6", 1).close()
        helper.runMigrationsAndValidate("migration-test-1-6", 6, true, *Migrations.ALL).close()
    }
}
