package com.expensetracker.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.expensetracker.AppLog

/**
 * Room database.
 *
 * Version history:
 *  1 — initial schema (transactions, categories, category_rules, budgets)
 *
 * Encryption is added in Step 7 via a SupportFactory backed by a
 * Keystore-generated AES-256-GCM key. The schema itself does not change.
 *
 * Schema JSON files are exported to app/schemas/ for migration testing.
 */
@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        CategoryRuleEntity::class,
        BudgetEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class ExpenseDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun categoryRuleDao(): CategoryRuleDao
    abstract fun budgetDao(): BudgetDao

    companion object {
        private const val TAG = "ExpenseDatabase"
        private const val DB_NAME = "expense_tracker.db"

        @Volatile
        private var INSTANCE: ExpenseDatabase? = null

        fun getInstance(context: Context): ExpenseDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }

        private fun buildDatabase(context: Context): ExpenseDatabase =
            Room.databaseBuilder(context, ExpenseDatabase::class.java, DB_NAME)
                // Destructive migration is intentionally NOT set.
                // All schema changes must provide explicit Migration objects.
                // .fallbackToDestructiveMigration()   ← do not uncomment
                .build()
                .also { AppLog.d(TAG, "Database instance created") }

        /**
         * For instrumentation tests only — builds a fresh in-memory DB with
         * no singleton side-effects. Do NOT call from production code.
         */
        fun buildInMemory(context: Context): ExpenseDatabase =
            Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}
