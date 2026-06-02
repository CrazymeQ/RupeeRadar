package com.expensetracker.parser.seed

import com.expensetracker.data.db.CategoryEntity

/**
 * 14 default categories seeded on first launch.
 * Derived from real transaction patterns in the user's SMS history.
 * [isSystem] = true so these cannot be deleted (only renamed/recolored).
 */
object CategorySeed {

    val categories: List<CategoryEntity> = listOf(
        CategoryEntity(name = "Food Delivery",        colorHex = "#F4A261", iconKey = "food_delivery",     isSystem = true),
        CategoryEntity(name = "Dining",               colorHex = "#E9856A", iconKey = "dining",            isSystem = true),
        CategoryEntity(name = "Groceries",            colorHex = "#2A9D8F", iconKey = "groceries",         isSystem = true),
        CategoryEntity(name = "Shopping",             colorHex = "#E9C46A", iconKey = "shopping",          isSystem = true),
        CategoryEntity(name = "Transport",            colorHex = "#E76F51", iconKey = "transport",         isSystem = true),
        CategoryEntity(name = "Fuel",                 colorHex = "#5C4033", iconKey = "fuel",              isSystem = true),
        CategoryEntity(name = "Utilities",            colorHex = "#8AB17D", iconKey = "utilities",         isSystem = true),
        CategoryEntity(name = "Subscriptions",        colorHex = "#7B68EE", iconKey = "subscriptions",     isSystem = true),
        CategoryEntity(name = "Entertainment",        colorHex = "#9C6644", iconKey = "entertainment",     isSystem = true),
        CategoryEntity(name = "Healthcare",           colorHex = "#E63946", iconKey = "healthcare",        isSystem = true),
        CategoryEntity(name = "Investments",          colorHex = "#457B9D", iconKey = "investment",        isSystem = true),
        CategoryEntity(name = "Transfers - Personal", colorHex = "#B5838D", iconKey = "transfer_personal", isSystem = true),
        CategoryEntity(name = "Transfers - Self",     colorHex = "#6C8EBF", iconKey = "transfer_self",     isSystem = true),
        CategoryEntity(name = "Bank Charges",         colorHex = "#6C757D", iconKey = "bank_charges",      isSystem = true),
        CategoryEntity(name = "Rent",                 colorHex = "#264653", iconKey = "rent",               isSystem = true),
        CategoryEntity(name = "Salary",               colorHex = "#06A77D", iconKey = "salary",             isSystem = true)
    )

    /** Categories added after the initial seed — used to patch existing installs. */
    val extraCategories: List<CategoryEntity> = listOf(
        CategoryEntity(name = "Rent",   colorHex = "#264653", iconKey = "rent",   isSystem = true),
        CategoryEntity(name = "Salary", colorHex = "#06A77D", iconKey = "salary", isSystem = true)
    )
}
