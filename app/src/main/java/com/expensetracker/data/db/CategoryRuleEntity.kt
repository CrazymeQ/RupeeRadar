package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A rule that maps transaction text → category.
 *
 * Rules are evaluated in descending [priority] order; first match wins.
 *
 * Match types (§6 step 8):
 *  - MERCHANT_EXACT    — merchant field equals [pattern] (case-insensitive)
 *  - MERCHANT_CONTAINS — merchant field contains [pattern] (case-insensitive)
 *  - BODY_REGEX        — rawBody matches [pattern] as a Java regex
 *  - SENDER            — rawSender equals/starts-with [pattern]
 *
 * Sources:
 *  - SEED        — shipped with the app (priority 10)
 *  - USER_TAUGHT — learned from the review screen (priority 100)
 */
@Entity(
    tableName = "category_rules",
    indices = [Index(value = ["category_id"]), Index(value = ["priority"])],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class CategoryRuleEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** One of: MERCHANT_EXACT | MERCHANT_CONTAINS | BODY_REGEX | SENDER */
    @ColumnInfo(name = "match_type")
    val matchType: String,

    /** The string literal or regex pattern to test against. */
    val pattern: String,

    @ColumnInfo(name = "category_id")
    val categoryId: Long,

    /** Higher priority wins when multiple rules match the same transaction. */
    val priority: Int,

    /** "SEED" or "USER_TAUGHT" */
    val source: String
) {
    companion object {
        const val TYPE_MERCHANT_EXACT    = "MERCHANT_EXACT"
        const val TYPE_MERCHANT_CONTAINS = "MERCHANT_CONTAINS"
        const val TYPE_BODY_REGEX        = "BODY_REGEX"
        const val TYPE_SENDER            = "SENDER"

        const val SOURCE_SEED        = "SEED"
        const val SOURCE_USER_TAUGHT = "USER_TAUGHT"

        const val PRIORITY_SEED        = 10
        const val PRIORITY_USER_TAUGHT = 100
    }
}
