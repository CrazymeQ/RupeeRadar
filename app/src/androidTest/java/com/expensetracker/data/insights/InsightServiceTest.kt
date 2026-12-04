package com.expensetracker.data.insights

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.ExpenseDatabase
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.recurring.RecurringService
import com.expensetracker.data.repo.AccountRepository
import com.expensetracker.data.repo.BudgetRepository
import com.expensetracker.data.repo.CardRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.MerchantRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.SpendRepository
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

/** Phase 6 on a real (in-memory) database: the plan uses spend_view, the salary-day cycle and bills still due. */
@RunWith(AndroidJUnit4::class)
class InsightServiceTest {
    private lateinit var db: ExpenseDatabase
    private lateinit var repo: TransactionRepository
    private lateinit var recurring: RecurringRepository
    private lateinit var service: InsightService
    private lateinit var ctx: Context
    private val day = 86_400_000L
    private var startDayBefore = 1

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.deleteSharedPreferences(TEST_PREFS)
        startDayBefore = MonthCycle.startDay.value
        db = ExpenseDatabase.buildInMemory(ctx)
        repo = TransactionRepository(db.transactionDao())
        val accounts = AccountRepository(db.accountDao())
        val cats = CategoryRepository(db.categoryDao())
        val categorizer = ExpenseCategorizer(ctx, cats)
        val merchants = MerchantRepository(db.merchantRuleDao(), db.merchantAliasDao()) { categorizer.dictionary }
        val cards = CardRepository(db.accountDao(), db.cardStatementDao())
        recurring = RecurringRepository(db.recurringDao())
        val rs = RecurringService(ctx, repo, recurring, merchants, cards, Linker(ctx, repo, accounts, merchants, cards), TEST_PREFS)
        service = InsightService(SpendRepository(db.spendDao()), BudgetRepository(db.budgetDao()), cats, repo, recurring, rs)
    }

    @After fun tearDown() { db.close(); ctx.deleteSharedPreferences(TEST_PREFS); MonthCycle.overrideForTest(startDayBefore) }

    private suspend fun spend(paise: Long, at: Long, key: String = "shop", type: TxnType = TxnType.EXPENSE, dir: Direction = Direction.DEBIT) =
        repo.insert(TransactionEntity(rawSource = "SMS", rawSender = "AX-HDFCBK", rawBody = "x", amountPaise = paise, occurredAt = at,
            merchant = key, merchantKey = key, accountTail = null, categoryId = null, confidence = 1f, needsReview = false,
            direction = dir, type = type, hash = "h$key$at$paise"))

    @Test fun planUsesSalaryDayCycleTrendAndBillsDue() = runTest {
        MonthCycle.overrideForTest(28)
        val now = System.currentTimeMillis()
        val cycle = MonthCycle.current(now)
        // 3 past cycles of ₹30,000 each, ₹5,000 so far in this one; a salary credit and an investment don't count as spend.
        (1..3).forEach { n -> spend(30_000_00, com.expensetracker.data.cycle.PayCycle.previous(now, 28, n).start + day, "m$n") }
        spend(5_000_00, cycle.start + 3_600_000)
        spend(12_500_000, cycle.start + 7_200_000, "salary", TxnType.INCOME, Direction.CREDIT)
        spend(1_000_00, cycle.start + 3 * 3_600_000, "groww", TxnType.INVESTMENT)
        val (c, plan) = service.plan(now)
        assertEquals(cycle, c)
        assertEquals(SpendPlan.BudgetSource.TREND, plan.source)
        assertEquals(30_000_00L, plan.budgetPaise)
        assertEquals(5_000_00L, plan.spentPaise)
        assertEquals(c.daysLeft(now), plan.daysLeft)
        assertTrue(plan.safeTodayPaise!! <= (25_000_00L / plan.daysLeft))
    }

    @Test fun subscriptionsAndSavingsCards() = runTest {
        MonthCycle.overrideForTest(1)
        val c = MonthCycle.current()
        spend(40_000_00, c.start + 3_600_000)
        spend(1_00_000_00, c.start + 7_200_000, "salary", TxnType.INCOME, Direction.CREDIT)
        recurring.insert(RecurringEntity(label = "Netflix", merchantKey = "netflix", expectedPaise = 649_00, dayOfMonth = 5,
            kind = RecurringKind.SUBSCRIPTION, status = RecurringStatus.CONFIRMED))
        val cards = service.snapshot({ "₹${it / 100}" }).cards
        assertTrue(cards.any { it.title == "Subscriptions: ₹649/month" })
        assertTrue(cards.any { it.title == "This month: saved 60%" })
    }

    private companion object { const val TEST_PREFS = "recurring_test" }
}
