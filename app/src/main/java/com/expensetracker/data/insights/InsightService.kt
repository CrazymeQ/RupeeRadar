package com.expensetracker.data.insights

import com.expensetracker.data.cycle.MonthCycle
import com.expensetracker.data.cycle.PayCycle
import com.expensetracker.data.cycle.SalaryDetector
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.RecurringKind
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TxnType
import com.expensetracker.data.recurring.RecurringService
import com.expensetracker.data.repo.BudgetRepository
import com.expensetracker.data.repo.CategoryRepository
import com.expensetracker.data.repo.RecurringRepository
import com.expensetracker.data.repo.SpendRepository
import com.expensetracker.data.repo.TransactionRepository
import kotlinx.coroutines.flow.first

/**
 * Feeds the pure [SpendPlan] / [Insights] / [ReportCard] from the database.
 * Every amount comes from spend_view rows (SpendRepository).
 */
class InsightService(
    private val spend: SpendRepository,
    private val budgets: BudgetRepository,
    private val categories: CategoryRepository,
    private val txRepo: TransactionRepository,
    private val recurringRepo: RecurringRepository,
    private val recurringService: RecurringService
) {
    data class Snapshot(val cycle: PayCycle, val plan: SpendPlan.Plan, val cards: List<Insights.Card>)

    private fun spendOf(rows: List<SpendView>) = rows.filter { it.kind == SpendView.KIND_SPEND }.sumOf { it.amountPaise }
    private fun incomeOf(rows: List<SpendView>) = rows.filter { it.kind == SpendView.KIND_INCOME }.sumOf { it.amountPaise }
    private fun byCategory(rows: List<SpendView>) = rows.filter { it.kind == SpendView.KIND_SPEND && it.categoryId != null }
        .groupBy { it.categoryId!! }.mapValues { (_, r) -> r.sumOf { it.amountPaise } }

    /** Explicit monthly budget: the total budget, else the sum of category budgets. */
    suspend fun explicitBudget(): Long? = budgets.getTotalBudget()?.monthlyLimitPaise
        ?: budgets.observeAll().first().filter { it.categoryId != null }.sumOf { it.monthlyLimitPaise }.takeIf { it > 0 }

    /** Bills and EMIs still due in the rest of the cycle (SIPs aren't spend; card dues would double-count card spends). */
    suspend fun remainingBills(cycle: PayCycle, now: Long): Long {
        val today = PayCycle.startOfDay(now)
        return recurringService.commitments(now)
            .filter { !it.paid && !it.isInvestment && it.recurringId != null && it.dueDate in today..cycle.end }
            .sumOf { it.amountPaise }
    }

    suspend fun plan(now: Long = System.currentTimeMillis()): Pair<PayCycle, SpendPlan.Plan> {
        val day = MonthCycle.startDay.value
        val cycle = PayCycle.of(now, day)
        val spent = spendOf(spend.rows(cycle.start, cycle.end))
        val past = (1..3).map { PayCycle.previous(now, day, it) }.map { spendOf(spend.rows(it.start, it.end)) }
        val plan = SpendPlan.plan(explicitBudget(), past, spent, remainingBills(cycle, now),
            cycle.dayIndex(now), cycle.daysLeft(now), cycle.lengthDays)
        return cycle to plan
    }

    suspend fun snapshot(inr: (Long) -> String, now: Long = System.currentTimeMillis()): Snapshot {
        val day = MonthCycle.startDay.value
        val (cycle, plan) = plan(now)
        val rows = spend.rows(cycle.start, cycle.end)
        val pastRows = (1..3).map { PayCycle.previous(now, day, it) }.map { spend.rows(it.start, it.end) }
        val names = categories.getAllSync().associate { it.id to it.name }
        val cards = mutableListOf<Insights.Card>()

        cards += Insights.categoryDeviations(byCategory(rows), pastRows.map { byCategory(it) }, names,
            cycle.dayIndex(now), cycle.lengthDays, inr)

        val spendIds = rows.filter { it.kind == SpendView.KIND_SPEND }.associate { it.id to it.amountPaise }
        val merchantRows = txRepo.inWindow(cycle.start, cycle.end)
            .filter { it.id in spendIds && !it.merchant.isNullOrBlank() }
            .map { it.merchant!!.trim() to spendIds.getValue(it.id) }
        Insights.topMerchant(merchantRows, inr)?.let { cards += it }

        val subs = recurringRepo.getAll().filter { it.status == RecurringStatus.CONFIRMED && it.kind == RecurringKind.SUBSCRIPTION }
        Insights.subscriptions(subs.sumOf { it.expectedPaise }, subs.size, inr)?.let { cards += it }

        val income = incomeOf(rows)
        val savings = if (income > 0) Insights.savingsCard("This month", income, spendOf(rows), inr)
            else pastRows.first().let { Insights.savingsCard("Last month", incomeOf(it), spendOf(it), inr) }
        savings?.let { cards += it }
        return Snapshot(cycle, plan, cards)
    }

    /** Salary pattern for the "Start my month on payday" suggestion. */
    suspend fun salary(now: Long = System.currentTimeMillis()): SalaryDetector.Salary? {
        val salaryCats = categories.getAllSync().filter { it.name.startsWith("Salary", ignoreCase = true) }.map { it.id }.toSet()
        val credits = txRepo.inWindow(now - 200L * 86_400_000, now)
            .filter { it.parentId == null && it.direction == Direction.CREDIT && it.type == TxnType.INCOME }
            .map { SalaryDetector.Credit(it.amountPaise, it.occurredAt,
                it.categoryId in salaryCats || it.rawBody.contains("salary", ignoreCase = true)) }
        return SalaryDetector.detect(credits, now)
    }

    /** Report card for the cycle that just ended (the one before [now]'s cycle). */
    suspend fun lastCycleReport(now: Long, label: String): ReportCard.Input {
        val day = MonthCycle.startDay.value
        val prev = PayCycle.previous(now, day, 1)
        val prevPrev = PayCycle.previous(now, day, 2)
        val rows = spend.rows(prev.start, prev.end)
        val top = byCategory(rows).maxByOrNull { it.value }
        val names = categories.getAllSync().associate { it.id to it.name }
        return ReportCard.Input(label, spendOf(rows), spendOf(spend.rows(prevPrev.start, prevPrev.end)).takeIf { it > 0 },
            incomeOf(rows), top?.key?.let { names[it] }, top?.value ?: 0)
    }
}
