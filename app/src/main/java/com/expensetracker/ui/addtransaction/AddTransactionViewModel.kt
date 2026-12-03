package com.expensetracker.ui.addtransaction

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.expensetracker.ExpenseApp
import com.expensetracker.data.db.CategorizedBy
import com.expensetracker.data.db.CategoryEntity
import com.expensetracker.data.db.Direction
import com.expensetracker.data.db.PaymentMethod
import com.expensetracker.data.db.TransactionEntity
import com.expensetracker.data.db.TxnSource
import com.expensetracker.data.db.defaultTypeFor
import com.expensetracker.data.usecase.EntrySuggestions
import com.expensetracker.money.Calculator
import com.expensetracker.money.Money
import com.expensetracker.parser.HashComputer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Cash / manual entry: calculator keypad, recent categories, "same as last time" per merchant. */
class AddTransactionViewModel(app: Application, saved: androidx.lifecycle.SavedStateHandle) : AndroidViewModel(app) {

    private val c = (app as ExpenseApp).container
    private val repo = c.transactionRepository

    val categories: StateFlow<List<CategoryEntity>> = c.categoryRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var expr        by mutableStateOf("")
    var isExpense   by mutableStateOf(true)
    var merchant    by mutableStateOf("")
        private set
    var categoryId  by mutableStateOf<Long?>(null)
    var method      by mutableStateOf(PaymentMethod.CASH)
    var notes       by mutableStateOf("")
    var occurredAt  by mutableStateOf(System.currentTimeMillis())
    var recentCategoryIds by mutableStateOf<List<Long>>(emptyList())
        private set
    var merchantSuggestions by mutableStateOf<List<String>>(emptyList())
        private set
    /** "Same as last time" hint for the typed merchant. */
    var lastHint by mutableStateOf<EntrySuggestions.Last?>(null)
        private set

    private var history: List<TransactionEntity> = emptyList()
    private var categoryTouched = false

    init {
        // Widget category chip: "+ Food" opens with Food picked.
        saved.get<Long>("cat")?.takeIf { it > 0 }?.let { categoryId = it; categoryTouched = true }
    }

    init {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            history = repo.inWindow(now - 180L * 24 * 3_600_000, now + 24 * 3_600_000)
            recentCategoryIds = EntrySuggestions.recentCategories(history)
        }
    }

    val amountPaise: Long? get() = Calculator.evaluate(expr)
    val isValid: Boolean get() = (amountPaise ?: 0) > 0 && merchant.isNotBlank()

    fun press(key: String) { expr = Calculator.press(expr, key) }
    fun backspace() { expr = Calculator.backspace(expr) }
    fun clear() { expr = "" }
    fun equals() { amountPaise?.let { expr = Money.toPlainRupees(it) } }

    fun pickCategory(id: Long?) { categoryId = id; categoryTouched = true }

    fun onMerchant(name: String) {
        merchant = name
        merchantSuggestions = EntrySuggestions.merchantNames(name, history)
        lastHint = EntrySuggestions.lastFor(name, null, history)
        // Pre-fill the category from last time unless the user already chose one.
        if (!categoryTouched) lastHint?.categoryId?.let { categoryId = it }
    }

    fun useLastAmount() { lastHint?.let { expr = Money.toPlainRupees(it.amountPaise) } }

    fun save(onDone: () -> Unit) {
        val paise = amountPaise?.takeIf { it > 0 } ?: return
        val dir = if (isExpense) Direction.DEBIT else Direction.CREDIT
        val merch = merchant.trim()
        val ts = occurredAt
        val body = "${if (isExpense) "Expense" else "Income"} of ${Money.format(paise)} ${if (isExpense) "paid to" else "from"} $merch" +
            (if (notes.isNotBlank()) ". ${notes.trim()}" else "")
        viewModelScope.launch {
            val key = c.merchantRepository.normalize(merch, null).key
            repo.insert(TransactionEntity(
                rawSource = TxnSource.MANUAL, rawSender = null, rawBody = body, amountPaise = paise, occurredAt = ts,
                merchant = merch, merchantKey = key, accountTail = null, categoryId = categoryId, confidence = 1f,
                needsReview = categoryId == null, direction = dir, type = defaultTypeFor(dir), method = method,
                categorizedBy = if (categoryId != null) CategorizedBy.USER_MANUAL else CategorizedBy.NONE,
                note = notes.trim().ifBlank { null }, isUserEdited = true,
                hash = HashComputer.compute(paise, ts, null, merch)
            ))
            com.expensetracker.widget.SpendWidgetProvider.refresh(getApplication())
            onDone()
        }
    }
}
