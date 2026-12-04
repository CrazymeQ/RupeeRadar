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
 *  2 — money in paise, transaction type/direction/status/linking columns,
 *       accounts, merchant_rules, merchant_aliases, recurring, spend_view
 *       ([Migrations.MIGRATION_1_2])
 *  3 — ignored_messages, card_statements; junk "null" account tails cleared
 *       ([Migrations.MIGRATION_2_3])
 *  4 — recurring: kind, months_remaining, last_reminded_for, created_at ([Migrations.MIGRATION_3_4])
 *  5 — unrecognized_messages, sms_templates ([Migrations.MIGRATION_4_5])
 *  6 — categories.parent_id, ledger_entries, savings_goals, goal_contributions ([Migrations.MIGRATION_5_6])
 *
 * Schema JSON files are exported to app/schemas/ for migration testing.
 */
@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        CategoryRuleEntity::class,
        BudgetEntity::class,
        AccountEntity::class,
        MerchantRuleEntity::class,
        MerchantAliasEntity::class,
        RecurringEntity::class,
        IgnoredMessageEntity::class,
        CardStatementEntity::class,
        UnrecognizedMessageEntity::class,
        SmsTemplateEntity::class,
        LedgerEntryEntity::class,
        SavingsGoalEntity::class,
        GoalContributionEntity::class
    ],
    views = [SpendView::class],
    version = 6,
    exportSchema = true
)
abstract class ExpenseDatabase : RoomDatabase() {

    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun categoryRuleDao(): CategoryRuleDao
    abstract fun budgetDao(): BudgetDao
    abstract fun spendDao(): SpendDao
    abstract fun accountDao(): AccountDao
    abstract fun merchantRuleDao(): MerchantRuleDao
    abstract fun merchantAliasDao(): MerchantAliasDao
    abstract fun recurringDao(): RecurringDao
    abstract fun ignoredMessageDao(): IgnoredMessageDao
    abstract fun cardStatementDao(): CardStatementDao
    abstract fun unrecognizedDao(): UnrecognizedDao
    abstract fun smsTemplateDao(): SmsTemplateDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun goalDao(): GoalDao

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
                .addMigrations(*Migrations.ALL)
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
