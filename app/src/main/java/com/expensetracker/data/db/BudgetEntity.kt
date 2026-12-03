package com.expensetracker.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A monthly spending limit.
 *
 * [categoryId] = null → total-spend budget (all categories combined).
 * The budget bar turns amber at 80 % of [monthlyLimitPaise] and red at 100 %.
 */
@Entity(
    tableName = "budgets",
    indices = [Index(value = ["category_id"], unique = true)],
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BudgetEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** FK → categories.id. null = total budget. */
    @ColumnInfo(name = "category_id")
    val categoryId: Long?,

    /** Monthly limit in paise. */
    @ColumnInfo(name = "monthly_limit_paise")
    val monthlyLimitPaise: Long
)
