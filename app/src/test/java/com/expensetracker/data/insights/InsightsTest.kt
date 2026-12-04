package com.expensetracker.data.insights

import com.expensetracker.data.insights.SpendPlan.BudgetSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {
    private val inr: (Long) -> String = { "₹${it / 100}" }

    @Test fun planWithBudget() {
        val p = SpendPlan.plan(30_000_00, emptyList(), spent = 10_000_00, remainingBills = 5_000_00, dayIndex = 10, daysLeft = 21, cycleLengthDays = 30)
        assertEquals(BudgetSource.BUDGET, p.source)
        assertEquals((30_000_00L - 5_000_00 - 10_000_00) / 21, p.safeTodayPaise)
        assertEquals(10_000_00L + 1_000_00 * 20 + 5_000_00, p.forecastPaise)       // run rate ₹1,000/day
    }

    @Test fun planFromTrendAndWarmup() {
        val p = SpendPlan.plan(null, listOf(30_000_00, 33_000_00, 27_000_00, 99_000_00), spent = 20_000_00, remainingBills = 0,
            dayIndex = 2, daysLeft = 29, cycleLengthDays = 30)
        assertEquals(BudgetSource.TREND, p.source); assertEquals(30_000_00L, p.budgetPaise)   // 4th cycle ignored
        // Day 2: (20,000 + 1,000 × 5) / 7 per day, not 10,000/day.
        assertEquals(20_000_00L + (25_000_00L / 7) * 28, p.forecastPaise)
        assertEquals(0L + (30_000_00 - 20_000_00) / 29, p.safeTodayPaise)
    }

    @Test fun planWithoutAnything() {
        val p = SpendPlan.plan(null, emptyList(), 5_00, 0, 1, 30, 30)
        assertEquals(BudgetSource.NONE, p.source); assertNull(p.safeTodayPaise)
    }

    @Test fun overBudgetSafeIsZero() =
        assertEquals(0L, SpendPlan.plan(10_000_00, emptyList(), 12_000_00, 0, 20, 10, 30).safeTodayPaise)

    @Test fun categoryDeviationsAtPace() {
        val names = mapOf(1L to "Dining", 2L to "Fuel", 3L to "Tiny")
        val past = listOf(mapOf(1L to 6_000_00L, 2L to 4_000_00L, 3L to 50_00L), mapOf(1L to 6_000_00L, 2L to 4_000_00L))
        // Halfway: Dining expected 3,000, actual 4,500 → +50%. Fuel 1,000 vs 2,000 → −50% but too early.
        val half = Insights.categoryDeviations(mapOf(1L to 4_500_00L, 2L to 1_000_00L), past, names, 15, 30, inr)
        assertEquals(listOf("Dining is up 50%"), half.map { it.title })
        val late = Insights.categoryDeviations(mapOf(1L to 6_000_00L, 2L to 1_000_00L), past, names, 25, 30, inr)
        assertTrue(late.any { it.title == "Fuel is down 69%" })   // 1,000 vs 3,333.33
    }

    @Test fun topMerchantAndSavings() {
        val rows = listOf("Swiggy" to 300_00L, "Swiggy" to 400_00L, "Swiggy" to 200_00L, "Croma" to 20_000_00L)
        val c = Insights.topMerchant(rows, inr)!!
        assertEquals("Top merchant: Croma", c.title); assertTrue(c.text.startsWith("Most often: Swiggy (3×"))
        assertEquals(25, Insights.savingsRate(100_000_00, 75_000_00)); assertNull(Insights.savingsRate(0, 5))
        assertEquals("Subscriptions: ₹800/month", Insights.subscriptions(800_00, 3, inr)!!.title)
    }

    @Test fun reportCard() {
        val i = ReportCard.Input("November", 90_000_00, 100_000_00, 120_000_00, "Dining", 12_000_00)
        assertEquals("November: spent ₹90000 (-10%)", ReportCard.title(i, inr))
        assertEquals("Saved 25% of income · Top: Dining ₹12000", ReportCard.text(i, inr))
    }
}
