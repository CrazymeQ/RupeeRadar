package com.expensetracker.capture

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.CardRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.Linker
import com.expensetracker.data.usecase.TransactionEditor
import com.expensetracker.sms.ExpenseCategorizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Phase 3 end to end on a real (in-memory) database: dedup, deleted messages, statements, linking. */
@RunWith(AndroidJUnit4::class)
class IngestionPipelineTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var pipeline: TransactionIngestionPipeline
    private lateinit var editor: TransactionEditor
    private val t0 = 1_780_000_000_000L
    private val min = 60_000L

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = ExpenseDatabase.buildInMemory(ctx)
        repo = TransactionRepository(db.transactionDao())
        val accounts = AccountRepository(db.accountDao())
        val categorizer = ExpenseCategorizer(ctx, CategoryRepository(db.categoryDao()))
        val merchants = MerchantRepository(db.merchantRuleDao(), db.merchantAliasDao()) { categorizer.dictionary }
        val cards = CardRepository(db.accountDao(), db.cardStatementDao())
        val linker = Linker(ctx, repo, accounts, merchants, cards)
        pipeline = TransactionIngestionPipeline(repo, accounts, merchants, categorizer, linker, cards, db.ignoredMessageDao(),
            UnrecognizedStore(db.unrecognizedDao(), db.smsTemplateDao()))
        editor = TransactionEditor(repo, RecurringRepository(db.recurringDao()), db.ignoredMessageDao())
    }

    @After fun tearDown() = db.close()

    private suspend fun rows() = repo.observeAll().first()
    private suspend fun spend() = db.spendDao().total(SpendView.KIND_SPEND, 0, Long.MAX_VALUE)

    @Test fun smsAndNotificationForOnePaymentStoreOnce() = runTest {
        pipeline.ingest("Rs.500.00 debited from A/c XX4321 to VPA swiggy@icici on 01-07-26.", "JD-HDFCBK", t0, "SMS")
        pipeline.ingest("Paid ₹500.00 to Swiggy from A/c XX4321", "com.google.android.apps.nbu.paisa.user", t0 + min, "NOTIFICATION")
        assertEquals(1, rows().size)
    }

    @Test fun twoSmsAreNeverMerged() = runTest {
        pipeline.ingest("Rs.50.00 debited from A/c XX4321 to VPA tea@ybl on 01-07-26.", "JD-HDFCBK", t0, "SMS")
        pipeline.ingest("Rs.50.00 debited from A/c XX4321 to VPA snacks@ybl on 01-07-26.", "JD-HDFCBK", t0 + min, "SMS")
        assertEquals(2, rows().size)
    }

    @Test fun sameRefNoStoresOnce() = runTest {
        pipeline.ingest("ICICI Bank Acct XX701 debited for Rs 68.00 on 28-Jun-26; RAVI KUMAR credited. UPI:401234567890.", "AX-ICICIT-S", t0, "SMS")
        pipeline.ingest("You paid Rs 68.00 to RAVI KUMAR. UPI Ref No 401234567890", "com.example.upi", t0 + 30 * min, "NOTIFICATION")
        assertEquals(1, rows().size)
    }

    @Test fun deletedMessageIsNotReimported() = runTest {
        val body = "Rs.500.00 debited from A/c XX4321 to VPA swiggy@icici on 01-07-26."
        pipeline.ingest(body, "JD-HDFCBK", t0, "SMS")
        editor.delete(rows().map { it.id })
        pipeline.ingest(body, "JD-HDFCBK", t0, "SMS")
        assertTrue(rows().isEmpty())
    }

    @Test fun statementSmsIsStoredAsStatementNotSpend() = runTest {
        pipeline.ingest("ICICI Bank Credit Card XX8800 Statement is sent to ab***cd@example.com. Total of Rs 7,315.40 or minimum of Rs 420.00 is due by 21-JUN-26.",
            "AX-ICICIT-S", t0, "SMS")
        assertTrue(rows().isEmpty())
        val card = db.accountDao().getAllSync().single()
        assertEquals("8800", card.last4)
        assertEquals(731_540L, db.cardStatementDao().observeForAccount(card.id).first().single().totalDuePaise)
        assertEquals(21, card.dueDay)
    }

    @Test fun cardBillPaymentPairIsLinkedAndNotSpend() = runTest {
        pipeline.ingest("ICICI Bank Acct XX701 debited for Rs 6420.50 on 13-Jun-26; CRED Club credited. UPI:401234567891.", "AX-ICICIT-S", t0, "SMS")
        pipeline.ingest("Payment of Rs 6,420.50 has been received on your ICICI Bank Credit Card XX8800 through Bharat Bill Payment System on 14-JUN-26.",
            "AX-ICICIT-S", t0 + 1440 * min, "SMS")
        val r = rows()
        assertEquals(2, r.size)
        assertTrue(r.all { it.type == TxnType.CC_BILL_PAYMENT })
        assertEquals(r[0].id, r[1].linkedTxnId); assertEquals(r[1].id, r[0].linkedTxnId)
        assertEquals(0L, spend())
    }

    @Test fun refundNoticeIsIgnoredButBankRefundNetsSpend() = runTest {
        pipeline.ingest("Rs.298.00 debited from A/c XX4321 to VPA zepto@ybl on 01-07-26.", "JD-HDFCBK", t0, "SMS")
        pipeline.ingest("Dear user, refund of Rs 298.00 for your Zepto order X1 has been initiated. It should reflect within 5-7 days",
            "VM-ZEPTON", t0 + 60 * min, "SMS")
        pipeline.ingest("Rs.298.00 credited to A/c XX4321 on 05-07-26 as refund from ZEPTO. Ref No 401234567898.", "JD-HDFCBK", t0 + 4 * 1440 * min, "SMS")
        val r = rows()
        assertEquals(2, r.size)
        assertEquals(TxnType.REFUND, r.single { it.amountPaise == 29_800L && it.direction.name == "CREDIT" }.type)
        assertEquals(0L, spend())
    }
}
