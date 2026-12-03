package com.expensetracker.capture

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.importer.CsvImporter
import com.expensetracker.data.importer.CsvMapping
import com.expensetracker.data.importer.CsvTable
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.CardRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.LearnCategoryUseCase
import com.expensetracker.data.usecase.Linker
import com.expensetracker.sms.ExpenseCategorizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Phase 5 on a real (in-memory) database: Unrecognized inbox + templates, balances, CSV import. */
@RunWith(AndroidJUnit4::class)
class CaptureInboxTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var pipeline: TransactionIngestionPipeline
    private lateinit var inbox: UnrecognizedInbox
    private lateinit var importer: CsvImporter
    private val t0 = 1_780_000_000_000L
    private val day = 86_400_000L

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = ExpenseDatabase.buildInMemory(ctx)
        repo = TransactionRepository(db.transactionDao())
        val accounts = AccountRepository(db.accountDao())
        val cats = CategoryRepository(db.categoryDao())
        val categorizer = ExpenseCategorizer(ctx, cats)
        val merchants = MerchantRepository(db.merchantRuleDao(), db.merchantAliasDao()) { categorizer.dictionary }
        val cards = CardRepository(db.accountDao(), db.cardStatementDao())
        val linker = Linker(ctx, repo, accounts, merchants, cards)
        pipeline = TransactionIngestionPipeline(repo, accounts, merchants, categorizer, linker, cards, db.ignoredMessageDao(),
            UnrecognizedStore(db.unrecognizedDao(), db.smsTemplateDao()))
        inbox = UnrecognizedInbox(db.unrecognizedDao(), db.smsTemplateDao(), pipeline, db.ignoredMessageDao())
        importer = CsvImporter(ctx, repo, merchants, categorizer, LearnCategoryUseCase(repo, merchants, cats), linker)
    }

    @After fun tearDown() = db.close()

    private suspend fun rows() = repo.observeAll().first()
    private val unknown = "Rs 2,500.00 towards ACME SOLUTIONS from A/c XX4321 on 05-07-26. Ref 4012"
    private fun span(body: String, s: String) = body.indexOf(s).let { it until it + s.length }

    @Test fun unknownBankFormatIsParkedThenTaughtAndReadAutomatically() = runTest {
        val r = pipeline.ingest(unknown, "AX-HDFCBK-S", t0, "SMS")
        assertEquals(TransactionIngestionPipeline.REASON_UNRECOGNIZED, (r as IngestResult.Rejected).reason)
        pipeline.ingest("Rs 80.00 towards Chai Point from A/c XX4321 on 06-07-26. Ref 4013", "AX-HDFCBK-S", t0 + day, "SMS")
        val msg = db.unrecognizedDao().getOpen().first { it.body == unknown }

        val taught = inbox.teach(msg, span(unknown, "2,500.00"), span(unknown, "ACME SOLUTIONS"), Direction.DEBIT)!!
        assertEquals(2, taught.read); assertEquals(0, taught.stillWaiting)
        assertTrue(db.unrecognizedDao().getOpen().isEmpty())
        assertEquals(setOf(250_000L, 8_000L), rows().map { it.amountPaise }.toSet())

        // Same format later: read straight away.
        assertTrue(pipeline.ingest("Rs 99.00 towards Blue Tokai from A/c XX4321 on 07-07-26. Ref 4014", "VM-HDFCBK-S", t0 + 2 * day, "SMS") is IngestResult.Inserted)
        assertEquals("Blue Tokai", rows().first { it.amountPaise == 9_900L }.merchant)
    }

    @Test fun otpAndNonBankMessagesAreNotParked() = runTest {
        pipeline.ingest("Your OTP for Rs 2,500 txn is 123456. Do not share.", "AX-HDFCBK-S", t0, "SMS")
        pipeline.ingest(unknown, "JD-SWIGGY", t0, "SMS")
        assertTrue(db.unrecognizedDao().getAll().isEmpty())
    }

    @Test fun ignoredMessageIsNotParkedAgain() = runTest {
        pipeline.ingest(unknown, "AX-HDFCBK-S", t0, "SMS")
        inbox.ignore(db.unrecognizedDao().getOpen().single())
        pipeline.ingest(unknown, "AX-HDFCBK-S", t0, "SMS")
        assertTrue(db.unrecognizedDao().getAll().isEmpty())
    }

    @Test fun textIsClearedAfter30DaysButEntryKept() = runTest {
        pipeline.ingest(unknown, "AX-HDFCBK-S", t0, "SMS")
        inbox.cleanup(now = t0 + 31 * day)
        val all = db.unrecognizedDao().getAll()
        assertEquals(1, all.size); assertNull(all.single().body)
    }

    @Test fun balanceFromSmsUpdatesAccountOnlyWhenNewer() = runTest {
        pipeline.ingest("ICICI Bank Acc XX701 debited Rs. 1,400.00 on 15-Jul-26 InfoINF*IWISH CON.Avl Bal Rs. 22,010.15.", "JD-ICICIT-S", t0, "SMS")
        pipeline.ingest("ICICI Bank Acc XX701 debited Rs. 100.00 on 14-Jul-26 InfoINF*X.Avl Bal Rs. 99.00.", "JD-ICICIT-S", t0 - day, "SMS")
        val acc = db.accountDao().getAllSync().single { it.last4 == "701" }
        assertEquals(2_201_015L, acc.lastKnownBalancePaise); assertEquals(t0, acc.balanceAsOf)
    }

    @Test fun csvImportSkipsExistingNeverEditsThemAndIsIdempotent() = runTest {
        pipeline.ingest("Rs.450.00 debited from A/c XX4321 to VPA swiggy@icici on 01-07-26.", "JD-HDFCBK", t0, "SMS")
        val before = rows().single()
        repo.update(before.copy(note = "mine", isUserEdited = true))
        val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ENGLISH).format(java.util.Date(t0))
        val csv = "Date,Narration,Withdrawal Amt.,Deposit Amt.\n$date,UPI-SWIGGY,450.00,\n$date,NEFT CR-ACME SALARY,,\"1,25,000.00\""
        val table = CsvTable.parse(csv)
        val out = importer.import(table, CsvMapping.guess(table.header), null)
        assertEquals(1, out.added); assertEquals(1, out.alreadyThere)
        assertEquals("mine", repo.getById(before.id)!!.note)
        assertEquals("IMPORT", rows().single { it.amountPaise == 12_500_000L }.rawSource)
        assertEquals(0, importer.import(table, CsvMapping.guess(table.header), null).added)
    }
}
