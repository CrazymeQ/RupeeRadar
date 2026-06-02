package com.expensetracker.ui.review

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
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

    /**
     * @param createRule When true, a USER_TAUGHT rule is persisted and the
     *                   learning loop re-categorises all matching uncategorised rows.
     */
    fun assignCategory(
        transactionId: Long,
        categoryId: Long,
        merchant: String?,
        createRule: Boolean = true
    ) = viewModelScope.launch {
        container.learnCategoryUseCase.learnCategory(
            transactionId = transactionId,
            categoryId    = categoryId,
            merchant      = merchant,
            createRule    = createRule
        )
    }

    fun skipTransaction(id: Long) = viewModelScope.launch {
        // Clears needsReview without touching categoryId — transaction stays
        // uncategorised but won't re-appear in the review queue.
        container.transactionRepository.skipReview(id)
    }
}
