package com.expensetracker.ui.addtransaction

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.parser.HashComputer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class AddTransactionViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as ExpenseApp).container.transactionRepository
    private val catRepo = (app as ExpenseApp).container.categoryRepository

    val categories: StateFlow<List<CategoryEntity>> = catRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ── Form fields ───────────────────────────────────────────────────────────

    var amountText   by mutableStateOf("")
    var isExpense    by mutableStateOf(true)
    var merchant     by mutableStateOf("")
    var categoryId   by mutableStateOf<Long?>(null)
    var accountTail  by mutableStateOf("")
    var notes        by mutableStateOf("")
    var occurredAt   by mutableStateOf(System.currentTimeMillis())

    // ── Validation ────────────────────────────────────────────────────────────

    val amountError: Boolean get() = amountText.isNotEmpty() && amountText.toDoubleOrNull() == null
    val isValid: Boolean get() =
        amountText.isNotEmpty() &&
        amountText.toDoubleOrNull() != null &&
        amountText.toDouble() > 0 &&
        merchant.isNotBlank()

    // ── Save ──────────────────────────────────────────────────────────────────

    fun save(onDone: () -> Unit) {
        val amount = amountText.toDoubleOrNull() ?: return
        val tail   = accountTail.trim().takeIf { it.isNotEmpty() }
        val merch  = merchant.trim()
        val ts     = occurredAt
        val body   = buildString {
            append(if (isExpense) "Expense" else "Income")
            append(" of ₹$amount paid to $merch")
            if (tail != null) append(" (a/c $tail)")
            if (notes.isNotBlank()) append(". ${notes.trim()}")
        }
        val hash = HashComputer.compute(amount, ts, tail, merch)
        val entity = TransactionEntity(
            rawSource   = "MANUAL",
            rawSender   = null,
            rawBody     = body,
            amount      = amount,
            currency    = "INR",
            occurredAt  = ts,
            merchant    = merch,
            accountTail = tail,
            categoryId  = categoryId,
            confidence  = 1.0f,
            needsReview = (categoryId == null),
            isExpense   = isExpense,
            hash        = hash
        )
        viewModelScope.launch {
            repo.insert(entity)
            onDone()
        }
    }
}
