package com.expensetracker.ui.review

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.ui.common.CategoryChangeFlow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ReviewUiState(
    val pending: List<TransactionEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val isLoading: Boolean               = true
)

class ReviewViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as ExpenseApp).container

    val uiState: StateFlow<ReviewUiState> = combine(
        container.transactionRepository.observeNeedingReview(),
        container.categoryRepository.observeAll()
    ) { pending, cats ->
        ReviewUiState(pending = pending, categories = cats, isLoading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState())

    /** Category change → "Always categorize?" sheet → snackbar with Undo. */
    val categoryChange = CategoryChangeFlow(container.learnCategoryUseCase, viewModelScope)

    fun assignCategory(transactionId: Long, categoryId: Long) =
        categoryChange.begin(listOf(transactionId), categoryId)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    /**
     * "& Acct XX123 credited" — is XX123 the user's own account? Yes adds it
     * as an owned account and re-links, so this and every other transfer to
     * it become TRANSFER (not spending).
     */
    fun markOwnAccount(tx: TransactionEntity, tail: String) = viewModelScope.launch {
        container.accountRepository.addOwned(tx.rawSender, tail)
        val changed = container.linker.runAll()
        _messages.emit("Account ••$tail added as yours · $changed transaction${if (changed == 1) "" else "s"} updated")
    }

    fun skipTransaction(id: Long) = viewModelScope.launch {
        // Clears needsReview without touching categoryId — transaction stays
        // uncategorised but won't re-appear in the review queue.
        container.transactionRepository.skipReview(id)
    }
}
