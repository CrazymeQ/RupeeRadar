package com.expensetracker.data.filter

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Named Transactions filters, kept in app prefs (no table needed). */
class SavedFilterStore(context: Context) {
    private val prefs = context.getSharedPreferences("saved_filters", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow(load())
    val all: StateFlow<Map<String, TxFilter>> = _all

    private fun load(): Map<String, TxFilter> =
        prefs.all.mapNotNull { (k, v) -> (v as? String)?.let(TxFilter::decode)?.let { k to it } }.toMap().toSortedMap()

    fun save(name: String, f: TxFilter) { prefs.edit().putString(name.trim(), TxFilter.encode(f)).apply(); _all.value = load() }
    fun delete(name: String) { prefs.edit().remove(name).apply(); _all.value = load() }
}
