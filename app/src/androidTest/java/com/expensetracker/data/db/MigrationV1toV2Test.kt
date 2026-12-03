package com.expensetracker.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v1 → v2 with real sample data. `runMigrationsAndValidate` also checks the
 * resulting schema (tables, indices, spend_view) against app/schemas/.../2.json.
 */
@RunWith(AndroidJUnit4::class)
class MigrationV1toV2Test {

    private val dbName = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ExpenseDatabase::class.java
    )

    @Test
    fun migrate1To2_convertsMoneyBackfillsAccountsAndKeepsData() {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO categories (id, name, color_hex, icon_key, is_system) VALUES (1,'Food','#f00','food',1)")
            execSQL("INSERT INTO categories (id, name, color_hex, icon_key, is_system) VALUES (2,'Salary','#0f0','cash',1)")
            val cols = "(id, raw_source, raw_sender, raw_body, amount, currency, occurred_at, merchant, " +
                       "account_tail, category_id, confidence, needs_review, is_expense, hash)"
            execSQL("INSERT INTO transactions $cols VALUES (1,'SMS','JD-HDFCBK','Rs.500 debited a/c XX4321',500.0,'INR',1700000000000,'Swiggy','4321',1,0.9,0,1,'h1')")
            execSQL("INSERT INTO transactions $cols VALUES (2,'SMS','VM-HDFCBK','Rs.1234.57 debited a/c XX4321',1234.565,'INR',1700000100000,'Amazon','4321',1,0.9,0,1,'h2')")
            execSQL("INSERT INTO transactions $cols VALUES (3,'SMS','AX-ICICIB','Salary credited',123456.78,'INR',1700000200000,'ACME',NULL,2,0.9,0,0,'h3')")
            execSQL("INSERT INTO transactions $cols VALUES (4,'SMS','VM-HDFCBK','Rs.99.99 spent on Credit Card XX9999',99.99,'INR',1700000300000,'Uber','9999',NULL,0.3,1,1,'h4')")
            execSQL("INSERT INTO budgets (id, category_id, monthly_limit) VALUES (1, 1, 5000.5)")
            execSQL("INSERT INTO budgets (id, category_id, monthly_limit) VALUES (2, NULL, 25000)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 2, true, Migrations.MIGRATION_1_2)

        // Money → paise, direction/type/defaults
        db.query("SELECT id, amount_paise, direction, type, method, categorized_by, status, is_user_edited, exclude_from_stats, account_id FROM transactions ORDER BY id").use { c ->
            val expected = listOf(
                arrayOf(1L, 50_000L, "DEBIT", "EXPENSE"),
                arrayOf(2L, 123_457L, "DEBIT", "EXPENSE"),
                arrayOf(3L, 12_345_678L, "CREDIT", "INCOME"),
                arrayOf(4L, 9_999L, "DEBIT", "EXPENSE")
            )
            for (e in expected) {
                c.moveToNext()
                assertEquals(e[0], c.getLong(0)); assertEquals(e[1], c.getLong(1))
                assertEquals(e[2], c.getString(2)); assertEquals(e[3], c.getString(3))
                assertEquals("UNKNOWN", c.getString(4)); assertEquals("NONE", c.getString(5))
                assertEquals("POSTED", c.getString(6)); assertEquals(0, c.getInt(7)); assertEquals(0, c.getInt(8))
                if (e[0] == 3L) assertNull(c.getString(9)) else assertNotNull(c.getString(9))
            }
        }

        // Accounts: HDFCBK/4321 (savings, shared by txn 1 & 2) and HDFCBK/9999 (credit card)
        db.query("SELECT institution, last4, kind FROM accounts ORDER BY last4").use { c ->
            assertEquals(2, c.count)
            c.moveToNext(); assertEquals("HDFCBK", c.getString(0)); assertEquals("4321", c.getString(1)); assertEquals("SAVINGS", c.getString(2))
            c.moveToNext(); assertEquals("9999", c.getString(1)); assertEquals("CREDIT_CARD", c.getString(2))
        }
        db.query("SELECT COUNT(DISTINCT account_id) FROM transactions WHERE id IN (1,2)").use { c ->
            c.moveToFirst(); assertEquals(1, c.getInt(0))
        }

        // Budgets → paise
        db.query("SELECT monthly_limit_paise FROM budgets ORDER BY id").use { c ->
            c.moveToNext(); assertEquals(500_050L, c.getLong(0))
            c.moveToNext(); assertEquals(2_500_000L, c.getLong(0))
        }

        // spend_view works on migrated data
        db.query("SELECT kind, SUM(amount_paise) FROM spend_view GROUP BY kind ORDER BY kind").use { c ->
            c.moveToNext(); assertEquals("INCOME", c.getString(0)); assertEquals(12_345_678L, c.getLong(1))
            c.moveToNext(); assertEquals("SPEND", c.getString(0)); assertEquals(50_000L + 123_457L + 9_999L, c.getLong(1))
        }
        db.close()
    }
}
