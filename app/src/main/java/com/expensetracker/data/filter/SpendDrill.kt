package com.expensetracker.data.filter

import com.expensetracker.data.db.SpendView
import com.expensetracker.data.organize.CategoryTree

/**
 * "Show me what is behind this number": a period and, optionally, categories picked on
 * Home's graph. Selects from spend_view rows, so it matches the graph's total exactly. Pure.
 */
data class SpendDrill(
    val from: Long,
    val to: Long,
    /** E.g. "Food · December 2026". */
    val title: String,
    /** Top-level category ids ([UNCATEGORISED] for none); null = every category. */
    val categories: Set<Long>? = null,
    /** Only these rows (e.g. one merchant's); null = no restriction. */
    val ids: Set<Long>? = null,
) {
    /** The spend rows behind the number: split parts and netted refunds included. */
    fun rows(all: List<SpendView>, parentOf: Map<Long, Long?>): List<SpendView> = all.filter { row ->
        row.kind == SpendView.KIND_SPEND && row.occurredAt in from..to && (ids == null || row.id in ids) &&
            (categories == null || (row.categoryId?.let { CategoryTree.topOf(it, parentOf) } ?: UNCATEGORISED) in categories)
    }

    companion object {
        const val UNCATEGORISED = -1L
    }
}
