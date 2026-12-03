package com.expensetracker.data.db

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Inclusion / exclusion rules of spend_view — the single source of every total. */
@RunWith(AndroidJUnit4::class)
class SpendViewTest {

    private lateinit var db: ExpenseDatabase
    private lateinit var tx: TransactionDao
    private lateinit var spend: SpendDao
    private val base = 1_700_000_000_000L
    private val to   = base + 100_000
    private var n = 0

    @Before fun setUp() {
        db    = ExpenseDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        tx    = db.transactionDao()
        spend = db.spendDao()
    }

    @After fun tearDown() = db.close()

    private suspend fun add(
        paise: Long,
        type: TxnType = TxnType.EXPENSE,
        categoryId: Long? = 1L,
        at: Long = base,
        status: TxnStatus = TxnStatus.POSTED,
        exclude: Boolean = false,
        parentId: Long? = null,
        linkedTxnId: Long? = null
    ): Long = tx.insert(
        TransactionEntity(
            rawSource = "SMS", rawSender = "JD-HDFCBK", rawBody = "test ${n}",
            amountPaise = paise, occurredAt = at, merchant = "M", accountTail = "1234",
            categoryId = categoryId, confidence = 1f, needsReview = false,
            direction = if (type == TxnType.INCOME || type == TxnType.REFUND) Direction.CREDIT else Direction.DEBIT,
            type = type, status = status, excludeFromStats = exclude,
            parentId = parentId, linkedTxnId = linkedTxnId, hash = "h${n++}"
        )
    )

    private suspend fun totalSpend()  = spend.total(SpendView.KIND_SPEND, base, to)
    private suspend fun totalIncome() = spend.total(SpendView.KIND_INCOME, base, to)

    @Test fun expensesInWindowCount_outsideWindowDoNot() = runTest {
        add(50_000); add(30_000, at = base + 1000)
        add(10_000, at = base - 1)
        assertEquals(80_000L, totalSpend())
    }

    @Test fun incomeCountsSeparately() = runTest {
        add(50_000); add(1_000_000, type = TxnType.INCOME)
        assertEquals(50_000L, totalSpend())
        assertEquals(1_000_000L, totalIncome())
    }

    @Test fun transfersCcBillsInvestmentsAreExcluded() = runTest {
        add(50_000)
        add(200_000, type = TxnType.TRANSFER)
        add(300_000, type = TxnType.CC_BILL_PAYMENT)
        add(400_000, type = TxnType.INVESTMENT)
        assertEquals(50_000L, totalSpend())
        assertEquals(0L, totalIncome())
    }

    @Test fun failedReversedAndExcludedRowsAreExcluded() = runTest {
        add(50_000)
        add(11_000, status = TxnStatus.FAILED)
        add(12_000, status = TxnStatus.REVERSED)
        add(13_000, exclude = true)
        add(14_000, type = TxnType.INCOME, exclude = true)
        assertEquals(50_000L, totalSpend())
        assertEquals(0L, totalIncome())
    }

    @Test fun splitParentIsReplacedByItsChildren() = runTest {
        val parent = add(100_000, categoryId = 1L)
        add(60_000, categoryId = 1L, parentId = parent)
        add(40_000, categoryId = 2L, parentId = parent)
        assertEquals(100_000L, totalSpend())
        val byCat = spend.spendByCategory(base, to).associate { it.categoryId to it.total }
        assertEquals(mapOf(1L to 60_000L, 2L to 40_000L), byCat)
    }

    @Test fun linkedRefundNetsAgainstOriginalCategory() = runTest {
        val orig = add(100_000, categoryId = 3L)
        add(25_000, type = TxnType.REFUND, categoryId = null, linkedTxnId = orig)
        assertEquals(75_000L, totalSpend())
        assertEquals(75_000L, spend.spendByCategory(base, to).single { it.categoryId == 3L }.total)
    }

    @Test fun unlinkedRefundAndRefundOfExcludedExpenseDoNotCount() = runTest {
        add(50_000)
        add(5_000, type = TxnType.REFUND)                                  // no link
        val excluded = add(20_000, exclude = true)
        add(20_000, type = TxnType.REFUND, linkedTxnId = excluded)         // original not counted
        assertEquals(50_000L, totalSpend())
    }

    @Test fun observeRowsMatchesTotals() = runTest {
        add(50_000); add(7_000, type = TxnType.INCOME); add(9_000, type = TxnType.TRANSFER)
        val rows = spend.observeRows(base, to).first()
        assertEquals(2, rows.size)
        assertEquals(totalSpend(), rows.filter { it.kind == SpendView.KIND_SPEND }.sumOf { it.amountPaise })
    }

    @Test fun dailySpendSumsPaise() = runTest {
        add(12_345); add(55, at = base + 1000)
        assertEquals(12_400L, spend.dailySpend(base, to).sumOf { it.total })
    }
}
