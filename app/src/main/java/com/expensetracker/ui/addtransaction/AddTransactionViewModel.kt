package com.expensetracker.ui.addtransaction

import com.expensetracker.money.Money
import com.expensetracker.data.db.defaultTypeFor
import com.expensetracker.data.db.TxnSource
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.CategorizedBy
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
    private val merchants = (app as ExpenseApp).container.merchantRepository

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

    private val amountPaise: Long? get() = Money.parseToPaise(amountText)

    val amountError: Boolean get() = amountText.isNotEmpty() && amountPaise == null
    val isValid: Boolean get() = (amountPaise ?: 0L) > 0L && merchant.isNotBlank()

    // ── Save ──────────────────────────────────────────────────────────────────

    fun save(onDone: () -> Unit) {
        val paise  = amountPaise?.takeIf { it > 0L } ?: return
        val dir    = if (isExpense) Direction.DEBIT else Direction.CREDIT
        val tail   = accountTail.trim().takeIf { it.isNotEmpty() }
        val merch  = merchant.trim()
        val ts     = occurredAt
        val body   = buildString {
            append(if (isExpense) "Expense" else "Income")
            append(" of ${Money.format(paise)} paid to $merch")
            if (tail != null) append(" (a/c $tail)")
            if (notes.isNotBlank()) append(". ${notes.trim()}")
        }
        val hash = HashComputer.compute(paise, ts, tail, merch)
        val entity = TransactionEntity(
            rawSource   = TxnSource.MANUAL,
            rawSender   = null,
            rawBody     = body,
            amountPaise = paise,
            currency    = "INR",
            occurredAt  = ts,
            merchant    = merch,
            accountTail = tail,
            categoryId  = categoryId,
            confidence  = 1.0f,
            needsReview = (categoryId == null),
            direction   = dir,
            type        = defaultTypeFor(dir),
            method      = PaymentMethod.UNKNOWN,
            categorizedBy = if (categoryId != null) CategorizedBy.USER_MANUAL else CategorizedBy.NONE,
            note        = notes.trim().ifBlank { null },
            isUserEdited = true,     // entered by hand — never overwrite
            hash        = hash
        )
        viewModelScope.launch {
            repo.insert(entity.copy(merchantKey = merchants.normalize(entity.merchant, null).key))
            onDone()
        }
    }
}
