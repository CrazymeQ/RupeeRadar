package com.expensetracker.data.repo

import com.expensetracker.data.db.CategorySum
import com.expensetracker.data.db.CategoryWeekSpend
import com.expensetracker.data.db.DailySpend
import com.expensetracker.data.db.SpendDao
import com.expensetracker.data.db.SpendView
import kotlinx.coroutines.flow.Flow

/**
 * Spend / income totals — all backed by the shared `spend_view` (see [SpendView]).
 * Screens must use this instead of summing transactions themselves.
 */
class SpendRepository(private val dao: SpendDao) {

    fun observeRows(from: Long, to: Long): Flow<List<SpendView>> = dao.observeRows(from, to)

    suspend fun rows(from: Long, to: Long): List<SpendView> = dao.rows(from, to)

    suspend fun totalSpend(from: Long, to: Long): Long = dao.total(SpendView.KIND_SPEND, from, to)

    suspend fun totalIncome(from: Long, to: Long): Long = dao.total(SpendView.KIND_INCOME, from, to)

    suspend fun spendByCategory(from: Long, to: Long): List<CategorySum> = dao.spendByCategory(from, to)

    suspend fun dailySpend(from: Long, to: Long): List<DailySpend> = dao.dailySpend(from, to)

    suspend fun categoryWeeklySpend(from: Long, to: Long): List<CategoryWeekSpend> =
        dao.categoryWeeklySpend(from, to)
}
