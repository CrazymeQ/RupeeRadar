package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A spending category (Food, Transport, etc.).
 *
 * System categories ([isSystem] = true) are seeded on first launch and
 * cannot be deleted, only renamed/recolored. User-created categories have
 * [isSystem] = false and are fully editable.
 */
@Entity(tableName = "categories", indices = [Index("parent_id")])
data class CategoryEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** Display name, e.g. "Food", "Transport". */
    val name: String,

    /**
     * Category colour as a hex string, e.g. "#F4A261".
     * Palette defined in §8.6 for system categories.
     */
    @ColumnInfo(name = "color_hex")
    val colorHex: String,

    /**
     * Key into the UI icon map (see CategoryIcon.kt in Step 6).
     * E.g. "food", "transport", "health".
     */
    @ColumnInfo(name = "icon_key")
    val iconKey: String,

    /** true = shipped with the app; false = user-created. */
    @ColumnInfo(name = "is_system")
    val isSystem: Boolean,

    /** Parent category (v6). Null = top-level. One level only: a child never has children. */
    @ColumnInfo(name = "parent_id")
    val parentId: Long? = null
)
