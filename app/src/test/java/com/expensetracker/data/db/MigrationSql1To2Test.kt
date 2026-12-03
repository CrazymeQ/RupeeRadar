package com.expensetracker.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * JVM checks on the v1→v2 migration: every table / index / view the migration
 * creates must be byte-identical to Room's exported v2 schema, otherwise Room's
 * post-migration validation fails on device. (The end-to-end run with data is
 * `MigrationV1toV2Test` in androidTest.)
 */
class MigrationSql1To2Test {

    private val schema = File("schemas/com.expensetracker.data.db.ExpenseDatabase/2.json").readText()

    /** All `createSql` values from the schema JSON, with placeholders resolved. */
    private fun schemaCreates(): List<String> {
        val out = mutableListOf<String>()
        val entity = Regex(""""(tableName|viewName)"\s*:\s*"([^"]+)"""")
        val create = Regex(""""createSql"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val names = entity.findAll(schema).map { it.range.first to it.groupValues[2] }.toList()
        for (m in create.findAll(schema)) {
            val sql = unescape(m.groupValues[1])
            // In Room's JSON the entity's tableName / viewName precedes its createSql and indices.
            val name = names.last { it.first < m.range.first }.second
            out += sql.replace("\${TABLE_NAME}", name).replace("\${VIEW_NAME}", name)
        }
        return out
    }

    private fun unescape(s: String) =
        s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\")

    private fun norm(s: String) = s.replace(Regex("\\s+"), " ").trim()

    @Test fun schema_isVersion2() {
        assertTrue(Regex(""""version"\s*:\s*2\b""").containsMatchIn(schema))
    }

    @Test fun everyNewOrRebuiltObject_matchesExportedSchema() {
        val ours = MigrationSql1To2.STATEMENTS
            .map { it.replace("`transactions_new`", "`transactions`").replace("`budgets_new`", "`budgets`") }
            .map(::norm).toSet()
        val untouched = setOf("categories", "category_rules")
        val expected = schemaCreates().filter { sql -> untouched.none { sql.contains("`$it`") } }
        assertTrue("schema parse found too little: ${expected.size}", expected.size >= 20)
        for (sql in expected) {
            assertTrue("migration is missing / differs from schema:\n$sql", norm(sql) in ours)
        }
    }

    @Test fun spendView_sqlMatchesSchemaExactly() {
        val view = schemaCreates().single { it.startsWith("CREATE VIEW") }
        assertEquals(view, MigrationSql1To2.CREATE_SPEND_VIEW)
    }

    @Test fun copy_convertsRupeesToRoundedPositivePaise() {
        val sql = MigrationSql1To2.COPY_TRANSACTIONS
        assertTrue(sql.contains("CAST(ROUND(ABS(amount) * 100) AS INTEGER)"))
        assertTrue(sql.contains("'UNKNOWN', 'NONE'"))
        assertTrue(MigrationSql1To2.COPY_BUDGETS.contains("CAST(ROUND(ABS(monthly_limit) * 100) AS INTEGER)"))
    }

    @Test fun planAccounts_groupsBySenderInstitutionAndTail() {
        val plan = MigrationSql1To2.planAccounts(listOf(
            MigrationSql1To2.TxnAccountRow(1, "JD-HDFCBK", "4321", "Rs.10 debited from a/c XX4321"),
            MigrationSql1To2.TxnAccountRow(2, "VM-HDFCBK", "4321", "Rs.20 debited from a/c XX4321"),
            MigrationSql1To2.TxnAccountRow(3, "VM-HDFCBK", "9999", "Rs.30 spent on HDFC Bank Credit Card XX9999"),
            MigrationSql1To2.TxnAccountRow(4, "AX-ICICIB", "4321", "Rs.40 debited from Acct XX4321")
        ))
        assertEquals(3, plan.size)
        val hdfc = plan.getValue(MigrationSql1To2.AccountKey("HDFCBK", "4321"))
        assertEquals(AccountKind.SAVINGS to listOf(1L, 2L), hdfc)
        assertEquals(AccountKind.CREDIT_CARD, plan.getValue(MigrationSql1To2.AccountKey("HDFCBK", "9999")).first)
        assertEquals(listOf(4L), plan.getValue(MigrationSql1To2.AccountKey("ICICIB", "4321")).second)
    }

    @Test fun planAccounts_creditCardWinsOverSavings() {
        val plan = MigrationSql1To2.planAccounts(listOf(
            MigrationSql1To2.TxnAccountRow(1, "HDFCBK", "1111", "Rs.10 debited"),
            MigrationSql1To2.TxnAccountRow(2, "HDFCBK", "1111", "Rs.10 spent on Credit Card XX1111")
        ))
        assertEquals(AccountKind.CREDIT_CARD, plan.values.single().first)
    }
}
