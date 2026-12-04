package com.expensetracker.data.insights

/** Monthly report card notification text (spec Phase 6), sent when a new cycle starts. Pure. */
object ReportCard {
    data class Input(
        val label: String,            // e.g. "November"
        val spentPaise: Long,
        val previousSpentPaise: Long?,
        val incomePaise: Long,
        val topCategory: String?,
        val topCategoryPaise: Long
    )

    fun title(i: Input, inr: (Long) -> String): String {
        val change = i.previousSpentPaise?.takeIf { it > 0 }?.let { prev ->
            val pct = ((i.spentPaise - prev) * 100 / prev).toInt()
            if (pct >= 0) " (+$pct%)" else " ($pct%)"
        } ?: ""
        return "${i.label}: spent ${inr(i.spentPaise)}$change"
    }

    fun text(i: Input, inr: (Long) -> String): String = listOfNotNull(
        Insights.savingsRate(i.incomePaise, i.spentPaise)?.let { "Saved $it% of income" },
        i.topCategory?.let { "Top: $it ${inr(i.topCategoryPaise)}" }
    ).joinToString(" · ").ifEmpty { "Tap to see your month." }
}
