package com.expensetracker.ui.debug

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.TransactionEntity
import kotlinx.coroutines.flow.Flow

/**
 * Backs [DebugCaptureScreen]. Exposes the live transaction list and capture
 * status flags so the debug screen can verify that SMS / notification capture
 * is working end-to-end.
 *
 * This ViewModel is only used in DEBUG builds — the debug screen is replaced
 * by the real navigation graph in Step 6.
 */
class DebugCaptureViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as ExpenseApp).container

    /** Live stream of all captured transactions, newest first. */
    val transactions: Flow<List<TransactionEntity>> =
        container.transactionRepository.observeAll()

    /** Count of transactions flagged for manual review. */
    val reviewCount: Flow<Int> =
        container.transactionRepository.observeReviewCount()
}
