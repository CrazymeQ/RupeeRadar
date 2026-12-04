package com.expensetracker.data.organize

import com.expensetracker.data.db.CategoryEntity

/** Parent/child categories (spec Phase 6), one level deep. Pure; paise only. */
object CategoryTree {

    /** Top-level id for a category (itself if top-level or unknown). */
    fun topOf(id: Long, parentOf: Map<Long, Long?>): Long = parentOf[id] ?: id

    fun parentMap(cats: List<CategoryEntity>): Map<Long, Long?> = cats.associate { it.id to it.parentId }

    /** Totals rolled up to top-level categories (children added to their parent). Null key = uncategorised. */
    fun rollUp(totals: Map<Long?, Long>, parentOf: Map<Long, Long?>): Map<Long?, Long> =
        totals.entries.groupBy { (id, _) -> id?.let { topOf(it, parentOf) } }
            .mapValues { (_, e) -> e.sumOf { it.value } }

    /** A parent's own spend plus each child's, for drill-down. Biggest first; own row keyed by the parent id. */
    fun drillDown(parentId: Long, totals: Map<Long?, Long>, parentOf: Map<Long, Long?>): List<Pair<Long, Long>> =
        totals.entries.mapNotNull { (id, v) -> id?.takeIf { it == parentId || parentOf[it] == parentId }?.let { it to v } }
            .filter { it.second != 0L }.sortedByDescending { it.second }

    fun hasChildren(id: Long, cats: List<CategoryEntity>) = cats.any { it.parentId == id }

    /** Null if [childId] may go under [parentId] (null = make top-level), else the reason. */
    fun moveError(childId: Long, parentId: Long?, cats: List<CategoryEntity>): String? {
        if (parentId == null) return null
        val parent = cats.firstOrNull { it.id == parentId } ?: return "Unknown category"
        return when {
            parentId == childId -> "A category can't be inside itself"
            parent.parentId != null -> "${parent.name} is already a sub-category"
            hasChildren(childId, cats) -> "This category has its own sub-categories"
            else -> null
        }
    }

    /** "Food › Swiggy" for children, plain name for top-level. */
    fun displayName(cat: CategoryEntity, cats: List<CategoryEntity>): String =
        cat.parentId?.let { p -> cats.firstOrNull { it.id == p }?.name?.let { "$it › ${cat.name}" } } ?: cat.name

    /** Parents followed by their children (for lists and pickers). */
    fun ordered(cats: List<CategoryEntity>): List<CategoryEntity> {
        val tops = cats.filter { it.parentId == null || cats.none { c -> c.id == it.parentId } }.sortedBy { it.name.lowercase() }
        return tops.flatMap { t -> listOf(t) + cats.filter { it.parentId == t.id }.sortedBy { it.name.lowercase() } }
    }
}
