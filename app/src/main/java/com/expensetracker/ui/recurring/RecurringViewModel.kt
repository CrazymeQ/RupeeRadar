package com.expensetracker.ui.recurring

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.RecurringEntity
import com.expensetracker.data.db.RecurringStatus
import com.expensetracker.data.recurring.RecurringSchedule
import com.expensetracker.data.recurring.ReminderNotifier
import com.expensetracker.ui.cards.cardName
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RecurringUiState(
    val commitments: List<RecurringSchedule.Commitment> = emptyList(),
    val suggestions: List<RecurringEntity> = emptyList(),
    val confirmed: List<RecurringEntity> = emptyList(),
    /** EMI months left now, by item id. */
    val monthsLeft: Map<Long, Int> = emptyMap(),
    val billsPerMonthPaise: Long = 0,
    val investPerMonthPaise: Long = 0,
    val remindersEnabled: Boolean = false,
    val loading: Boolean = true
)

/** Home "Monthly commitments" and the Recurring payments screen. */
class RecurringViewModel(app: Application) : AndroidViewModel(app) {

    private val c = (app as ExpenseApp).container
    private val service = c.recurringService
    private val now = System.currentTimeMillis()
    private val reminders = MutableStateFlow(service.remindersEnabled)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    val state: StateFlow<RecurringUiState> = combine(
        c.recurringRepository.observeActive(),
        c.cardRepository.observeCards(),
        c.cardRepository.observeAllStatements(),
        c.transactionRepository.observeByDateRange(now - 70 * DAY, now + DAY),
        reminders
    ) { items, cards, statements, rows, rem ->
        val confirmed = items.filter { it.status == RecurringStatus.CONFIRMED }
        val monthsLeft = confirmed.mapNotNull { i -> RecurringSchedule.monthsRemaining(i, rows)?.let { i.id to it } }.toMap()
        val (bills, invest) = RecurringSchedule.monthlyTotals(confirmed.filter { (monthsLeft[it.id] ?: 1) > 0 })
        RecurringUiState(
            commitments = RecurringSchedule.commitments(items, cards, statements, rows, now) { cardName(it) },
            suggestions = items.filter { it.status == RecurringStatus.DETECTED }.sortedByDescending { it.expectedPaise },
            confirmed = confirmed,
            monthsLeft = monthsLeft,
            billsPerMonthPaise = bills,
            investPerMonthPaise = invest,
            remindersEnabled = rem,
            loading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecurringUiState())

    fun confirm(item: RecurringEntity) = viewModelScope.launch { service.confirm(item.id); _messages.emit("Added ${item.label}") }
    fun dismiss(item: RecurringEntity) = viewModelScope.launch { service.dismiss(item.id); _messages.emit("Won't suggest ${item.label} again") }
    fun stopTracking(item: RecurringEntity) = viewModelScope.launch { service.dismiss(item.id); _messages.emit("Stopped tracking ${item.label}") }
    fun save(item: RecurringEntity) = viewModelScope.launch { service.save(item); _messages.emit("Saved ${item.label}") }

    fun findNew() = viewModelScope.launch {
        val n = service.detect()
        _messages.emit(if (n == 0) "No new recurring payments found" else "$n new suggestion${if (n == 1) "" else "s"}")
    }

    /** Call after the notification permission result (or directly below Android 13). */
    fun setReminders(on: Boolean) {
        val allowed = on && ReminderNotifier.canNotify(getApplication())
        service.remindersEnabled = allowed
        reminders.value = allowed
        if (on && !allowed) _messages.tryEmit("Allow notifications to get reminders")
    }

    private companion object { const val DAY = 24 * 60 * 60 * 1000L }
}
