package com.expensetracker.ui.common

import com.expensetracker.data.usecase.LearnCategoryUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Shared "change category" flow for Review, the edit sheet and bulk actions:
 * [begin] → (LearnRuleSheet if a rule is possible) → [confirm] → snackbar with
 * Undo via [undo]. Owned by a ViewModel, which passes its scope.
 */
class CategoryChangeFlow(
    private val useCase: LearnCategoryUseCase,
    private val scope: CoroutineScope
) {
    data class Pending(val txIds: List<Long>, val categoryId: Long, val preview: LearnCategoryUseCase.Preview)

    data class Done(val message: String, val undo: LearnCategoryUseCase.Undo)

    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending

    private val _done = MutableSharedFlow<Done>(extraBufferCapacity = 4)
    val done: SharedFlow<Done> = _done

    fun begin(txIds: List<Long>, categoryId: Long) = scope.launch {
        val preview = useCase.preview(txIds, categoryId)
        if (preview == null || !preview.canLearn) apply(txIds, categoryId, learn = false, preview)
        else _pending.value = Pending(txIds, categoryId, preview)
    }

    /** "Save" on the sheet. */
    fun confirm(learn: Boolean) {
        val p = _pending.value ?: return
        _pending.value = null
        scope.launch { apply(p.txIds, p.categoryId, learn, p.preview) }
    }

    /** Sheet dismissed: nothing changes. */
    fun cancel() { _pending.value = null }

    fun undo(undo: LearnCategoryUseCase.Undo) = scope.launch { useCase.undo(undo) }

    private suspend fun apply(txIds: List<Long>, categoryId: Long, learn: Boolean, preview: LearnCategoryUseCase.Preview?) {
        val outcome = useCase.setCategory(txIds, categoryId, learn)
        val cat = preview?.categoryName ?: "category"
        val msg = when {
            !learn                      -> if (txIds.size > 1) "${txIds.size} moved to $cat" else "Moved to $cat"
            outcome.changedOthers == 0  -> "Rule saved for ${preview?.merchantName}"
            outcome.changedOthers == 1  -> "Rule saved · 1 past transaction updated"
            else                        -> "Rule saved · ${outcome.changedOthers} past transactions updated"
        }
        _done.emit(Done(msg, outcome.undo))
    }
}
