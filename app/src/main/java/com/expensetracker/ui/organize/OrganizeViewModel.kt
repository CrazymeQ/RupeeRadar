package com.expensetracker.ui.organize

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.GoalContributionEntity
import com.expensetracker.data.db.LedgerDirection
import com.expensetracker.data.db.LedgerEntryEntity
import com.expensetracker.data.db.SavingsGoalEntity
import com.expensetracker.data.db.SpendView
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.organize.TagTotals
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Tags view, lend/borrow ledger and savings goals (spec Phase 6). */
class OrganizeViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as ExpenseApp).container

    data class TagsState(val tags: List<TagTotals.Tag> = emptyList(), val rowsByTag: Map<String, List<TransactionEntity>> = emptyMap())

    /** All-time spend per tag; amounts are each row's counted spend from spend_view. */
    val tags: StateFlow<TagsState> = combine(
        c.transactionRepository.observeAll(), c.spendRepository.observeRows(Long.MIN_VALUE, Long.MAX_VALUE)
    ) { txs, rows ->
        val spendById = rows.filter { it.kind == SpendView.KIND_SPEND }.associate { it.id to it.amountPaise }
        val tagged = txs.filter { it.parentId == null && !it.tags.isNullOrBlank() }
        val list = TagTotals.compute(tagged.filter { it.id in spendById }.map { Triple(it.tags, spendById.getValue(it.id), it.occurredAt) })
        TagsState(list, list.associate { t -> t.name.lowercase() to tagged.filter { r ->
            TagTotals.split(r.tags).any { it.equals(t.name, true) } }.sortedByDescending { it.occurredAt } })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TagsState())

    // ── Ledger ───────────────────────────────────────────────────────────────
    val ledger: StateFlow<List<LedgerEntryEntity>> = c.ledgerService.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addLedger(person: String, direction: LedgerDirection, paise: Long, at: Long, note: String?) =
        viewModelScope.launch { c.ledgerService.add(person, direction, paise, at, note) }
    fun deleteLedger(e: LedgerEntryEntity) = viewModelScope.launch { c.ledgerService.delete(e) }
    fun reopen(e: LedgerEntryEntity) = viewModelScope.launch { c.ledgerService.reopen(e) }
    fun settle(e: LedgerEntryEntity, repayment: TransactionEntity?) = viewModelScope.launch { c.ledgerService.settle(e, repayment) }
    suspend fun repaymentCandidates(e: LedgerEntryEntity) = c.ledgerService.repaymentCandidates(e)

    // ── Goals ────────────────────────────────────────────────────────────────
    val goals: StateFlow<List<SavingsGoalEntity>> = c.goalDao.observeGoals()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val contributions: StateFlow<List<GoalContributionEntity>> = c.goalDao.observeContributions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addGoal(name: String, targetPaise: Long) = viewModelScope.launch {
        c.goalDao.insert(SavingsGoalEntity(name = name.trim(), targetPaise = targetPaise, createdAt = System.currentTimeMillis()))
    }
    fun deleteGoal(g: SavingsGoalEntity) = viewModelScope.launch { c.goalDao.delete(g) }
    fun setArchived(g: SavingsGoalEntity, archived: Boolean) = viewModelScope.launch { c.goalDao.update(g.copy(archived = archived)) }
    fun contribute(goalId: Long, paise: Long, note: String?) = viewModelScope.launch {
        c.goalDao.insertContribution(GoalContributionEntity(goalId = goalId, amountPaise = paise, at = System.currentTimeMillis(), note = note?.trim()?.ifEmpty { null }))
    }
    fun deleteContribution(id: Long) = viewModelScope.launch { c.goalDao.deleteContribution(id) }
}
