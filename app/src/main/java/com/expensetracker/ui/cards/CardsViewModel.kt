package com.expensetracker.ui.cards

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.card.BillingCycle
import com.expensetracker.data.card.CardSummary
import com.expensetracker.data.db.AccountEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Credit-card list + settings, and one card's statement (cycle picker). */
@OptIn(ExperimentalCoroutinesApi::class)
class CardsViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as ExpenseApp).container
    private val cards = container.cardRepository

    val cardList: StateFlow<List<AccountEntity>> =
        cards.observeCards().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Billing day, due day, limit, nickname — all optional. */
    fun saveCard(card: AccountEntity) = viewModelScope.launch { cards.updateCard(card) }

    // ── Statement ────────────────────────────────────────────────────────────

    data class StatementState(val card: AccountEntity? = null, val summary: CardSummary? = null, val isCurrent: Boolean = true)

    private val selection = MutableStateFlow<Pair<Long, Long>?>(null)   // accountId to "a time inside the cycle"

    fun open(accountId: Long) {
        if (selection.value?.first != accountId) selection.value = accountId to System.currentTimeMillis()
    }

    fun previousCycle() { val s = statement.value.summary ?: return; selection.update { it?.copy(second = s.cycle.start - 1) } }
    fun nextCycle()     { val s = statement.value.summary ?: return; selection.update { it?.copy(second = s.cycle.endInclusive + 1) } }

    val statement: StateFlow<StatementState> = selection.filterNotNull().flatMapLatest { (accountId, anchor) ->
        cardList.flatMapLatest { list ->
            val card = list.firstOrNull { it.id == accountId } ?: return@flatMapLatest flowOf(StatementState())
            val cycle = card.billingDay?.let { BillingCycle.containing(it, anchor) } ?: BillingCycle.calendarMonth(anchor)
            val nextEnd = card.billingDay?.let { cycle.next(it).endInclusive }
                ?: BillingCycle.calendarMonth(cycle.endInclusive + 1).endInclusive
            combine(
                container.transactionRepository.observeAccountLedger(accountId, cycle.start, nextEnd),
                cards.observeStatements(accountId)
            ) { ledger, statements ->
                StatementState(
                    card, CardSummary.compute(cycle, ledger, nextEnd, statements, card.creditLimitPaise),
                    isCurrent = System.currentTimeMillis() in cycle
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatementState())
}
