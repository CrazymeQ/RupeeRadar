package com.expensetracker.data.insights

import com.expensetracker.data.cycle.PayCycle
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.filter.SpendDrill
import com.expensetracker.data.organize.CategoryTree

enum class ReportUnit(val label: String) { MONTH("Month"), YEAR("Year") }

/**
 * The periods Analytics looks at. A month is the user's pay cycle; a year is twelve of them.
 * [offset] counts back from now (0 = current). Pure.
 */
data class ReportWindow(
    val current: List<PayCycle>,
    val previous: List<PayCycle>,
    /** Bars of the trend chart, oldest first. */
    val trend: List<PayCycle>,
    val isCurrent: Boolean,
) {
    val from: Long get() = current.first().start
    val to: Long get() = current.last().end
    /** Oldest instant any chart needs. */
    val loadFrom: Long get() = minOf(previous.first().start, trend.first().start)

    companion object {
        fun of(unit: ReportUnit, offset: Int, now: Long, startDay: Int): ReportWindow {
            val size = if (unit == ReportUnit.YEAR) 12 else 1
            val shown = if (unit == ReportUnit.YEAR) 12 else 6
            fun cycle(back: Int) = PayCycle.previous(now, startDay, back)
            val last = -offset * size
            fun span(newest: Int, n: Int) = (newest + n - 1 downTo newest).map(::cycle)
            return ReportWindow(span(last, size), span(last + size, size), span(last, shown), offset == 0)
        }
    }
}

data class CategoryLine(val id: Long, val paise: Long, val previousPaise: Long)

data class MerchantLine(val name: String, val paise: Long, val rowIds: Set<Long>)

data class TrendBar(val cycle: PayCycle, val spend: Long, val income: Long)

data class AnalyticsReport(
    val spend: Long,
    val income: Long,
    /** Previous period's spend up to the same point (all of it for a finished period). */
    val previousSpend: Long,
    /** Running totals per day (month) or per month (year); [running] stops at today. */
    val running: List<Long>,
    val previousRunning: List<Long>,
    /** Where this period ends if the rest of it goes like the previous one did; current period only. */
    val forecast: Long?,
    /** Spend on payments marked or detected as recurring. */
    val bills: Long,
    val categories: List<CategoryLine>,
    val merchants: List<MerchantLine>,
    val trend: List<TrendBar>,
) {
    companion object {
        /** [rows] come from spend_view, so every number matches the rest of the app. */
        fun build(
            window: ReportWindow,
            rows: List<SpendView>,
            now: Long,
            parentOf: Map<Long, Long?>,
            merchantOf: Map<Long, String>,
            billIds: Set<Long>,
        ): AnalyticsReport {
            val spendRows = rows.filter { it.kind == SpendView.KIND_SPEND }
            val incomeRows = rows.filter { it.kind == SpendView.KIND_INCOME }
            fun List<SpendView>.between(a: Long, b: Long) = filter { it.occurredAt in a..b }
            fun List<SpendView>.total() = sumOf { it.amountPaise }

            val prevFrom = window.previous.first().start
            val prevTo = window.previous.last().end
            val prevCut = if (window.isCurrent) minOf(prevFrom + (now - window.from), prevTo) else prevTo

            val cur = spendRows.between(window.from, window.to)
            val prevAll = spendRows.between(prevFrom, prevTo)
            val prevSame = prevAll.filter { it.occurredAt <= prevCut }

            val buckets = buckets(window.current)
            val shownBuckets = if (window.isCurrent) buckets.filter { it.first <= now } else buckets

            fun byCategory(list: List<SpendView>) = list
                .groupBy { r -> r.categoryId?.let { CategoryTree.topOf(it, parentOf) } ?: SpendDrill.UNCATEGORISED }
                .mapValues { it.value.total() }
            val curCat = byCategory(cur)
            val prevCat = byCategory(prevSame)

            val merchants = cur.filter { !merchantOf[it.id].isNullOrBlank() }
                .groupBy { merchantOf.getValue(it.id).trim().lowercase() }
                .map { (_, list) -> MerchantLine(merchantOf.getValue(list.first().id).trim(), list.total(), list.map { it.id }.toSet()) }
                .filter { it.paise > 0 }
                .sortedByDescending { it.paise }
                .take(5)

            val spend = cur.total()
            return AnalyticsReport(
                spend = spend,
                income = incomeRows.between(window.from, window.to).total(),
                previousSpend = prevSame.total(),
                running = shownBuckets.runningTotals(cur),
                previousRunning = buckets(window.previous).runningTotals(prevAll),
                forecast = if (window.isCurrent && prevAll.total() > 0) spend + (prevAll.total() - prevSame.total()) else null,
                bills = cur.filter { it.id in billIds }.total(),
                categories = curCat.filter { it.value > 0 }
                    .map { (id, v) -> CategoryLine(id, v, prevCat[id] ?: 0L) }
                    .sortedByDescending { it.paise },
                merchants = merchants,
                trend = window.trend.map { c ->
                    TrendBar(c, spendRows.between(c.start, c.end).total(), incomeRows.between(c.start, c.end).total())
                },
            )
        }

        /** Days of a single month, or the months of a year. */
        private fun buckets(cycles: List<PayCycle>): List<Pair<Long, Long>> {
            if (cycles.size > 1) return cycles.map { it.start to it.end }
            val only = cycles.single()
            val days = ArrayList<Pair<Long, Long>>()
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = only.start }
            while (cal.timeInMillis <= only.end) {
                val start = cal.timeInMillis
                cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                days.add(start to cal.timeInMillis - 1)
            }
            return days
        }

        private fun List<Pair<Long, Long>>.runningTotals(rows: List<SpendView>): List<Long> {
            var sum = 0L
            return map { (a, b) -> sum += rows.filter { it.occurredAt in a..b }.sumOf { it.amountPaise }; sum }
        }
    }
}
