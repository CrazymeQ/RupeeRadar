package com.expensetracker.ui.capture

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.capture.CaptureHealth
import com.expensetracker.capture.CaptureHealthStore
import com.expensetracker.data.db.AccountEntity
import com.expensetracker.data.db.AccountKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Home: capture health, Unrecognized count, account balances. */
class HomeStatusViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as ExpenseApp).container

    private val _issues = MutableStateFlow<List<CaptureHealth.Issue>>(emptyList())
    val issues: StateFlow<List<CaptureHealth.Issue>> = _issues

    val unrecognized: StateFlow<Int> = c.unrecognizedInbox.observeOpenCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Bank accounts with a balance quoted in an SMS. */
    val balances: StateFlow<List<AccountEntity>> = c.accountRepository.observeAll()
        .map { all -> all.filter { !it.isHidden && it.kind != AccountKind.CREDIT_CARD && it.lastKnownBalancePaise != null }
            .sortedByDescending { it.balanceAsOf } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Permissions can change while the app is in the background: call on every resume. */
    fun refresh() { _issues.value = CaptureHealthStore.issues(getApplication()) }
}
