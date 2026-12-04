package com.expensetracker.di

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.expensetracker.AppLog
import com.expensetracker.capture.SmsBackfillWorker
import com.expensetracker.capture.TransactionIngestionPipeline
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.importer.CsvImporter
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.BudgetRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.RuleRepository
import com.expensetracker.data.repo.SpendRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.LearnCategoryUseCase
import com.expensetracker.data.usecase.MerchantSetup
import com.expensetracker.data.usecase.TransactionEditor
import com.expensetracker.parser.seed.CategorySeed
import com.expensetracker.security.BackupManager
import com.expensetracker.security.DriveAutoBackupPrefs
import com.expensetracker.security.DriveAutoBackupWorker
import com.expensetracker.sms.ExpenseCategorizer

/**
 * Manual dependency injection container (§4 — no Hilt/Dagger).
 *
 * Created once in [com.expensetracker.ExpenseApp.onCreate] and accessed
 * from ViewModels via the Application reference.
 *
 * Object graph (Step 5 additions marked with ★):
 *   ExpenseDatabase
 *     ├── TransactionRepository
 *     ├── CategoryRepository
 *     ├── RuleRepository
 *     ├── BudgetRepository
 *     ★── TransactionIngestionPipeline (parse → merchant → rule/dict/ML → insert)
 *     └── LearnCategoryUseCase         (learning loop: rule + back-apply + undo)
 */
class AppContainer(private val context: Context) {

    private val db = ExpenseDatabase.getInstance(context)

    // ── Repositories ─────────────────────────────────────────────────────────
    val transactionRepository = TransactionRepository(db.transactionDao())
    val categoryRepository    = CategoryRepository(db.categoryDao())
    val ruleRepository        = RuleRepository(db.categoryRuleDao())
    val budgetRepository      = BudgetRepository(db.budgetDao())
    val accountRepository     = AccountRepository(db.accountDao())
    /** All spend / income totals (shared spend_view). */
    val spendRepository       = SpendRepository(db.spendDao())

    // ── Use-cases / pipelines (Step 5) ───────────────────────────────────────
    /** Offline categorizer (CategoryDecider: rule → dictionary → keywords → ML). */
    val expenseCategorizer = ExpenseCategorizer(context, categoryRepository)

    /** Merchant keys, aliases and user merchant rules. */
    val merchantRepository = MerchantRepository(
        db.merchantRuleDao(), db.merchantAliasDao()
    ) { expenseCategorizer.dictionary }

    /** One-time alias seed, v1 rule move, merchant_key backfill. */
    val merchantSetup = MerchantSetup(context, merchantRepository, ruleRepository, transactionRepository)
    val duplicateCleanup = com.expensetracker.data.usecase.DuplicateCleanup(context, transactionRepository)

    /** Credit cards: settings + statement SMS (Phase 3). */
    val cardRepository = com.expensetracker.data.repo.CardRepository(db.accountDao(), db.cardStatementDao())

    /** Transfer / card payment / refund / failure detection and links (Phase 3). */
    val linker = com.expensetracker.data.usecase.Linker(context, transactionRepository, accountRepository, merchantRepository, cardRepository)

    /** Full ingest pipeline used by SmsReceiver, NotificationListener, Backfill. */
    val ingestionPipeline = TransactionIngestionPipeline(
        transactionRepository,
        accountRepository,
        merchantRepository,
        expenseCategorizer,
        linker,
        cardRepository,
        db.ignoredMessageDao(),
        com.expensetracker.capture.UnrecognizedStore(db.unrecognizedDao(), db.smsTemplateDao())
    )

    /** Phase 5: named Transactions filters. */
    val savedFilters by lazy { com.expensetracker.data.filter.SavedFilterStore(context) }

    /** Phase 6: safe-to-spend, forecast, insight cards, monthly report card. */
    val insightService by lazy { com.expensetracker.data.insights.InsightService(
        spendRepository, budgetRepository, categoryRepository, transactionRepository, recurringRepository, recurringService) }
    val reportCardSender by lazy { com.expensetracker.data.insights.ReportCardSender(context, insightService) }

    val balanceBackfill = com.expensetracker.data.usecase.BalanceBackfill(context, transactionRepository, accountRepository)

    /** Phase 5: Unrecognized SMS inbox + sender templates. */
    val unrecognizedInbox = com.expensetracker.capture.UnrecognizedInbox(
        db.unrecognizedDao(), db.smsTemplateDao(), ingestionPipeline, db.ignoredMessageDao())

    /** Learning-loop use case called from the review screen ViewModel (Step 6). */
    val learnCategoryUseCase = LearnCategoryUseCase(
        transactionRepository,
        merchantRepository,
        categoryRepository
    )

    /** Edit sheet / bulk actions: save edits, split, link, recurring, delete + undo. */
    val recurringRepository = RecurringRepository(db.recurringDao())
    val transactionEditor = TransactionEditor(transactionRepository, recurringRepository, db.ignoredMessageDao(), db.ledgerDao())

    /** Phase 6: lend/borrow ledger and savings goals. */
    val ledgerService by lazy { com.expensetracker.data.organize.LedgerService(db.ledgerDao(), transactionRepository) }
    val goalDao get() = db.goalDao()

    /** Phase 4: recurring detection, SIP upgrade, reminders. */
    val recurringService = com.expensetracker.data.recurring.RecurringService(
        context, transactionRepository, recurringRepository, merchantRepository, cardRepository, linker)

    /** CSV import: match + merge with existing SMS transactions, or insert as IMPORT. */
    val csvImporter by lazy { CsvImporter(context, transactionRepository, merchantRepository, expenseCategorizer, learnCategoryUseCase, linker) }

    /** Encrypted backup / restore (Step 7). */
    val backupManager = BackupManager(
        context        = context,
        txRepo         = transactionRepository,
        catRepo        = categoryRepository,
        budgetRepo     = budgetRepository,
        accountRepo    = accountRepository,
        merchantRepo   = merchantRepository,
        merchantSetup  = merchantSetup,
        ignoredMessageDao = db.ignoredMessageDao(),
        recurringDao   = db.recurringDao(),
        smsTemplateDao = db.smsTemplateDao(),
        ledgerDao      = db.ledgerDao(),
        goalDao        = db.goalDao()
    )

    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Seeds categories + rules on first launch, then schedules the one-time
     * SMS backfill. Both operations are idempotent — safe to call every start.
     *
     * Must be called from a coroutine (Dispatchers.IO recommended).
     */
    suspend fun seedIfEmpty() {
        if (categoryRepository.count() > 0) {
            seedMissingCategories()
            merchantSetup.run()
            duplicateCleanup.runOnce()
            linker.runHistoryOnce()
            recurringService.upgradeOnce()
            recurringService.detectIfDue()
            unrecognizedInbox.cleanup()
            balanceBackfill.runOnce()
            com.expensetracker.data.recurring.RecurringWorker.schedule(context)
            scheduleBackfill()
            return
        }

        // DB is empty (fresh install / after wipe).
        // Auto-restore from Drive backup if one was previously configured.
        if (tryAutoRestoreFromDrive()) {
            AppLog.d(TAG, "Auto-restored from Drive backup — skipping default seed")
            seedMissingCategories()          // patch any newly-added system categories
            expenseCategorizer.invalidateCategoryCache()
            merchantSetup.run()
            duplicateCleanup.runOnce()
            linker.runHistoryOnce()
            recurringService.upgradeOnce()
            recurringService.detectIfDue()
            unrecognizedInbox.cleanup()
            balanceBackfill.runOnce()
            com.expensetracker.data.recurring.RecurringWorker.schedule(context)
            scheduleBackfill()
            return
        }

        AppLog.d(TAG, "First launch — seeding categories")
        val categoryIdMap = categoryRepository.seed(CategorySeed.categories)
        AppLog.d(TAG, "Seeded ${categoryIdMap.size} categories")
        merchantSetup.run()
            duplicateCleanup.runOnce()
            linker.runHistoryOnce()
            recurringService.upgradeOnce()
            recurringService.detectIfDue()
            unrecognizedInbox.cleanup()
            balanceBackfill.runOnce()
            com.expensetracker.data.recurring.RecurringWorker.schedule(context)

        scheduleBackfill()
    }

    /**
     * Looks for [DriveAutoBackupWorker.BACKUP_FILENAME] in the configured SAF folder.
     * If found, parses the JSON and inserts all data into the empty DB.
     * Returns true if any data was successfully restored.
     */
    private suspend fun tryAutoRestoreFromDrive(): Boolean {
        val folderUriStr = DriveAutoBackupPrefs.getFolderUri(context) ?: return false
        return try {
            val folder = DocumentFile.fromTreeUri(context, Uri.parse(folderUriStr)) ?: return false
            val file   = folder.findFile(DriveAutoBackupWorker.BACKUP_FILENAME) ?: run {
                AppLog.d(TAG, "No Drive backup file found — proceeding with default seed")
                return false
            }
            val json = context.contentResolver.openInputStream(file.uri)
                ?.use { it.bufferedReader().readText() }
                ?: return false

            val count = backupManager.restoreFromJson(json)
            AppLog.d(TAG, "Auto-restore complete: $count transactions imported")
            true   // even 0 transactions is OK — categories + settings may have been restored
        } catch (e: Exception) {
            AppLog.e(TAG, "Auto-restore failed — using default seed: ${e.message}")
            false
        }
    }

    /**
     * Inserts any categories in [CategorySeed.extraCategories] that are not
     * already present by name. Safe to call on every launch — no-ops if already seeded.
     */
    private suspend fun seedMissingCategories() {
        val existing = categoryRepository.getAllSync().map { it.name }.toSet()
        val missing  = CategorySeed.extraCategories.filter { it.name !in existing }
        if (missing.isEmpty()) return
        categoryRepository.seed(missing)
        AppLog.d(TAG, "Seeded ${missing.size} missing categories: ${missing.map { it.name }}")
        expenseCategorizer.invalidateCategoryCache()
    }

    /**
     * Enqueues the one-time SMS backfill worker, unless a scan has already
     * completed (tracked by [SmsBackfillWorker.isDone]). [ExistingWorkPolicy.KEEP]
     * prevents a second copy while one is still pending or running.
     */
    fun scheduleBackfill() {
        if (SmsBackfillWorker.isDone(context)) return
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                SmsBackfillWorker.WORK_NAME,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SmsBackfillWorker>().build()
            )
        AppLog.d(TAG, "Backfill worker enqueued (KEEP policy)")
    }

    /**
     * Forces the SMS backfill to re-run even if it already ran once.
     * Used after the user grants READ_SMS permission post-onboarding.
     * [ExistingWorkPolicy.REPLACE] cancels any pending/running instance first.
     */
    fun forceScheduleBackfill() {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                SmsBackfillWorker.WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<SmsBackfillWorker>().build()
            )
        AppLog.d(TAG, "Backfill worker enqueued (REPLACE policy)")
    }

    private companion object {
        const val TAG = "AppContainer"
    }
}
