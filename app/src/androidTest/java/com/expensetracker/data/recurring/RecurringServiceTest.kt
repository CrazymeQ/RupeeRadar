package com.expensetracker.data.recurring

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.CardRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.TransactionRepository
import com.expensetracker.data.usecase.Linker
import com.expensetracker.sms.ExpenseCategorizer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar

/** Phase 4 on a real (in-memory) database. Uses its own prefs file, never the app's. */
@RunWith(AndroidJUnit4::class)
class RecurringServiceTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var recurring: RecurringRepository
    private lateinit var service: RecurringService
    private lateinit var ctx: Context

    private fun date(m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(2026, m - 1, d, 12, 0) }.timeInMillis
    private val now get() = date(7, 20)

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.deleteSharedPreferences(TEST_PREFS)
        db = ExpenseDatabase.buildInMemory(ctx)
        repo = TransactionRepository(db.transactionDao())
        val accounts = AccountRepository(db.accountDao())
        val categorizer = ExpenseCategorizer(ctx, CategoryRepository(db.categoryDao()))
        val merchants = MerchantRepository(db.merchantRuleDao(), db.merchantAliasDao()) { categorizer.dictionary }
        val cards = CardRepository(db.accountDao(), db.cardStatementDao())
        recurring = RecurringRepository(db.recurringDao())
        service = RecurringService(ctx, repo, recurring, merchants, cards, Linker(ctx, repo, accounts, merchants, cards), TEST_PREFS)
    }

    @After fun tearDown() { db.close(); ctx.deleteSharedPreferences(TEST_PREFS) }

    private suspend fun add(key: String, paise: Long, at: Long, body: String, edited: Boolean = false, type: TxnType = TxnType.EXPENSE) =
        repo.insert(TransactionEntity(rawSource = "SMS", rawSender = "AX-ICICIT-S", rawBody = body, amountPaise = paise,
            occurredAt = at, merchant = key, merchantKey = key, accountTail = "701", categoryId = null, confidence = 1f,
            needsReview = false, direction = Direction.DEBIT, type = type, hash = "h$key$at$paise", isUserEdited = edited))

    private fun sip(rupees: Int, d: String) =
        "Rs $rupees.00 debited from ICICI Bank Savings Account XX701 on $d towards Groww for Mandate Created  AutoPay Retrieval Ref No.4012345"

    @Test fun upgradeMakesSipsInvestmentsIncludingEditedOnesAndSuggestsThem() = runTest {
        val a = add("groww", 100_000, date(5, 1), sip(1000, "01-May-26"), edited = true)
        val b = add("groww", 100_000, date(6, 1), sip(1000, "01-Jun-26"))
        val c = add("groww", 100_000, date(7, 1), sip(1000, "01-Jul-26"), edited = true)
        val other = add("groww", 100_000, date(7, 2), "UPI payment to Groww 1000", edited = true)
        service.upgradeOnce()
        listOf(a, b, c).forEach { assertEquals(TxnType.INVESTMENT, repo.getById(it)!!.type) }
        assertTrue(repo.getById(a)!!.isUserEdited)
        assertEquals(TxnType.EXPENSE, repo.getById(other)!!.type)
        // Upgrade runs once: a later manual change back is kept.
        repo.update(repo.getById(a)!!.copy(type = TxnType.EXPENSE)); service.upgradeOnce()
        assertEquals(TxnType.EXPENSE, repo.getById(a)!!.type)
    }

    @Test fun detectionDoesNotRepeatAndDismissedStaysDismissed() = runTest {
        listOf(5, 6, 7).forEach { add("netflix", 64_900, date(it, 5), "Rs 649.00 debited towards NETFLIX for Mandate AutoPay") }
        assertEquals(1, service.detect(now))
        val item = recurring.getAll().single()
        assertEquals(RecurringKind.SUBSCRIPTION, item.kind); assertEquals(RecurringStatus.DETECTED, item.status)
        assertEquals(0, service.detect(now))                       // already suggested
        recurring.dismiss(item.id)
        assertEquals(0, service.detect(now))
        assertEquals(RecurringStatus.DISMISSED, recurring.getAll().single().status)
    }

    @Test fun suggestionThatNoLongerQualifiesIsRemoved() = runTest {
        listOf(5, 6, 7).forEach { add("gym", 150_000, date(it, 5), "Rs 1500 debited to GYM") }
        assertEquals(1, service.detect(now))
        assertTrue(recurring.getAll().isNotEmpty())
        service.detect(date(10, 20))                                // stopped paying: gone from suggestions
        assertTrue(recurring.getAll().isEmpty())
    }

    @Test fun reminderIsSentOncePerDueDate() = runTest {
        service.save(RecurringDraft.blank(now).copy(label = "Rent", merchantKey = "landlord", expectedPaise = 2_000_000, dayOfMonth = 22))
        val first = service.takeDueReminders(now)
        assertEquals(1, first.size); assertTrue(first.single().title.startsWith("Rent due in 2 days"))
        assertTrue(service.takeDueReminders(now).isEmpty())
        add("landlord", 2_000_000, date(7, 21), "IMPS to landlord")
        assertTrue(service.takeDueReminders(date(7, 21)).isEmpty())
    }

    @Test fun trendReminderForLastMonthsPaymentNotYetMade() = runTest {
        add("school", 1_500_000, date(6, 23), "Rs 15000 debited to SCHOOL FEES")
        val r = service.takeDueReminders(now)
        assertEquals(1, r.size); assertTrue(r.single().title.contains("last month"))
        assertTrue(service.takeDueReminders(now).isEmpty())
    }

    private companion object { const val TEST_PREFS = "recurring_test" }
}
