package com.expensetracker.data.insights

/**
 * Plain-language insight cards (spec Phase 6), computed on-device. Pure; paise only.
 * Inputs are spend_view-derived numbers so totals match every other screen.
 */
object Insights {

    enum class Kind { CATEGORY_UP, CATEGORY_DOWN, TOP_MERCHANT, SUBSCRIPTIONS, SAVINGS_RATE }

    data class Card(val kind: Kind, val title: String, val text: String, val categoryId: Long? = null)

    /** Minimum usual spend for a category to be worth a card. */
    const val MIN_CATEGORY_AVG_PAISE = 1_000_00L

    /**
     * Category vs its 3-cycle average, at the current pace: this cycle so far is
     * compared with the average × elapsed share. Only deviations above 25%;
     * "below usual" only once 2/3 of the cycle is over.
     */
    fun categoryDeviations(
        current: Map<Long, Long>, pastCycles: List<Map<Long, Long>>, names: Map<Long, String>,
        dayIndex: Int, cycleDays: Int, inr: (Long) -> String, limit: Int = 3
    ): List<Card> {
        val past = pastCycles.take(3)
        if (past.isEmpty()) return emptyList()
        val ids = (current.keys + past.flatMap { it.keys }).toSet()
        return ids.mapNotNull { id ->
            val avg = past.sumOf { it[id] ?: 0L } / past.size
            if (avg < MIN_CATEGORY_AVG_PAISE) return@mapNotNull null
            val now = current[id] ?: 0L
            val expected = avg * dayIndex / cycleDays.coerceAtLeast(1)
            if (expected <= 0) return@mapNotNull null
            val pct = ((now - expected) * 100 / expected).toInt()
            val name = names[id] ?: return@mapNotNull null
            when {
                pct > 25 && now >= MIN_CATEGORY_AVG_PAISE / 2 -> Card(Kind.CATEGORY_UP, "$name is up $pct%",
                    "${inr(now)} so far vs about ${inr(expected)} by this point usually (avg ${inr(avg)} a month).", id) to pct
                pct < -25 && dayIndex * 3 >= cycleDays * 2 -> Card(Kind.CATEGORY_DOWN, "$name is down ${-pct}%",
                    "${inr(now)} so far vs about ${inr(expected)} usually by now.", id) to -pct
                else -> null
            }
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    data class MerchantSpend(val name: String, val count: Int, val totalPaise: Long)

    fun topMerchant(rows: List<Pair<String, Long>>, inr: (Long) -> String): Card? {
        if (rows.isEmpty()) return null
        val by = rows.groupBy { it.first }.map { (n, r) -> MerchantSpend(n, r.size, r.sumOf { it.second }) }
        val byCount = by.maxWith(compareBy<MerchantSpend>({ it.count }, { it.totalPaise }))
        val bySpend = by.maxWith(compareBy<MerchantSpend>({ it.totalPaise }, { it.count }))
        if (byCount.count < 2 && bySpend.totalPaise <= 0) return null
        val text = if (byCount.name == bySpend.name) "${byCount.count} payments, ${inr(byCount.totalPaise)} this month."
            else "Most often: ${byCount.name} (${byCount.count}×, ${inr(byCount.totalPaise)}). Most spent: ${bySpend.name} (${inr(bySpend.totalPaise)})."
        return Card(Kind.TOP_MERCHANT, "Top merchant: ${bySpend.name}", text)
    }

    fun subscriptions(monthlyPaise: Long, count: Int, inr: (Long) -> String): Card? =
        if (monthlyPaise <= 0) null
        else Card(Kind.SUBSCRIPTIONS, "Subscriptions: ${inr(monthlyPaise)}/month",
            "$count subscription${if (count == 1) "" else "s"} · ${inr(monthlyPaise * 12)} a year.")

    /** Whole percent saved: (income − spend) ÷ income. Null without income. */
    fun savingsRate(income: Long, spend: Long): Int? = if (income <= 0) null else ((income - spend) * 100 / income).toInt()

    fun savingsCard(label: String, income: Long, spend: Long, inr: (Long) -> String): Card? {
        val rate = savingsRate(income, spend) ?: return null
        val text = if (rate >= 0) "Saved ${inr(income - spend)} of ${inr(income)} income." else "Spent ${inr(spend - income)} more than the ${inr(income)} income."
        return Card(Kind.SAVINGS_RATE, "$label: saved $rate%", text)
    }
}
