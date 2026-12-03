package com.expensetracker.ui.capture

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.SmsTemplateEntity
import com.expensetracker.data.db.UnrecognizedMessageEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class UnrecognizedViewModel(app: Application) : AndroidViewModel(app) {
    private val inbox = (app as ExpenseApp).container.unrecognizedInbox

    val messages: StateFlow<List<UnrecognizedMessageEntity>?> =
        inbox.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val templates: StateFlow<List<SmsTemplateEntity>> =
        inbox.observeTemplates().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast: SharedFlow<String> = _toast

    fun teach(msg: UnrecognizedMessageEntity, amount: IntRange, merchant: IntRange?, direction: Direction) = viewModelScope.launch {
        val r = inbox.teach(msg, amount, merchant, direction)
        _toast.emit(when {
            r == null -> "Couldn't make a pattern from that message"
            r.read == 1 -> "Saved. This message is now a transaction" + waiting(r.stillWaiting)
            else -> "Saved. ${r.read} messages from this sender are now transactions" + waiting(r.stillWaiting)
        })
    }

    private fun waiting(n: Int) = if (n > 0) " · $n still need a look" else ""

    fun ignore(msg: UnrecognizedMessageEntity) = viewModelScope.launch { inbox.ignore(msg); _toast.emit("Ignored") }
    fun deleteTemplate(t: SmsTemplateEntity) = viewModelScope.launch { inbox.deleteTemplate(t.id); _toast.emit("Pattern removed") }
}
