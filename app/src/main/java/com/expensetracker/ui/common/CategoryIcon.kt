package com.expensetracker.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

data class CategoryUi(val icon: ImageVector, val color: Color)

/**
 * Maps [iconKey] strings (stored in CategoryEntity.iconKey) to a Material icon + colour.
 * Falls back to [Icons.Filled.Category] / grey for unknown keys.
 *
 * Icon keys available for use in user-created categories:
 *
 *  EXISTING (14 seeded categories):
 *   food_delivery, dining, groceries, shopping, transport, fuel,
 *   utilities, subscriptions, entertainment, healthcare, investment,
 *   transfer_personal, transfer_self, bank_charges
 *
 *  SPARE (ready to assign to new categories):
 *   rent, salary, education, travel, fitness, personal_care,
 *   insurance, tax, charity, office, pet, baby, alcohol, coffee,
 *   hotel, gift, electronics, clothing, home_decor, books,
 *   sports, gaming, music, art, photography, car, bike,
 *   other
 */
fun categoryUi(iconKey: String, colorHex: String): CategoryUi {
    val color = runCatching { Color(android.graphics.Color.parseColor(colorHex)) }
        .getOrDefault(Color.Gray)
    val icon = when (iconKey.lowercase()) {

        // ── 14 seeded categories ──────────────────────────────────────────
        "food_delivery"     -> Icons.Filled.DeliveryDining
        "dining"            -> Icons.Filled.Restaurant
        "groceries"         -> Icons.Filled.ShoppingCart
        "shopping"          -> Icons.Filled.ShoppingBag
        "transport"         -> Icons.Filled.DirectionsBus
        "fuel"              -> Icons.Filled.LocalGasStation
        "utilities"         -> Icons.Filled.FlashOn
        "subscriptions"     -> Icons.Filled.Subscriptions
        "entertainment"     -> Icons.Filled.LocalMovies
        "healthcare"        -> Icons.Filled.LocalHospital
        "investment"        -> Icons.Filled.AccountBalance
        "transfer_personal" -> Icons.Filled.People
        "transfer_self"     -> Icons.Filled.SwapHoriz
        "bank_charges"      -> Icons.Filled.CreditCard

        // ── Spare icons for future categories ────────────────────────────
        "rent"              -> Icons.Filled.Home
        "salary"            -> Icons.Filled.WorkspacePremium
        "education"         -> Icons.Filled.School
        "travel"            -> Icons.Filled.Flight
        "fitness"           -> Icons.Filled.FitnessCenter
        "personal_care"     -> Icons.Filled.SelfImprovement
        "insurance"         -> Icons.Filled.Security
        "tax"               -> Icons.Filled.Receipt
        "charity"           -> Icons.Filled.VolunteerActivism
        "office"            -> Icons.Filled.Work
        "pet"               -> Icons.Filled.Pets
        "baby"              -> Icons.Filled.ChildCare
        "alcohol"           -> Icons.Filled.LocalBar
        "coffee"            -> Icons.Filled.LocalCafe
        "hotel"             -> Icons.Filled.Hotel
        "gift"              -> Icons.Filled.CardGiftcard
        "electronics"       -> Icons.Filled.Devices
        "clothing"          -> Icons.Filled.Checkroom
        "home_decor"        -> Icons.Filled.Chair
        "books"             -> Icons.Filled.MenuBook
        "sports"            -> Icons.Filled.SportsSoccer
        "gaming"            -> Icons.Filled.SportsEsports
        "music"             -> Icons.Filled.MusicNote
        "art"               -> Icons.Filled.Palette
        "photography"       -> Icons.Filled.CameraAlt
        "car"               -> Icons.Filled.DirectionsCar
        "bike"              -> Icons.Filled.TwoWheeler
        "atm"               -> Icons.Filled.Atm
        "wallet"            -> Icons.Filled.AccountBalanceWallet
        "emi"               -> Icons.Filled.DateRange
        "loan"              -> Icons.Filled.MonetizationOn
        "other"             -> Icons.Filled.MoreHoriz

        // ── Legacy keys ───────────────────────────────────────────────────
        "food"              -> Icons.Filled.Fastfood
        "health"            -> Icons.Filled.LocalHospital
        "family"            -> Icons.Filled.FamilyRestroom

        else                -> Icons.Filled.Category
    }
    return CategoryUi(icon, color)
}

/**
 * All available icon keys grouped by section.
 * Used in the "Add Category" screen so the user can pick an icon.
 */
val AVAILABLE_ICON_KEYS: List<Pair<String, String>> = listOf(
    // label to iconKey
    "Food Delivery"    to "food_delivery",
    "Dining"           to "dining",
    "Groceries"        to "groceries",
    "Shopping"         to "shopping",
    "Transport"        to "transport",
    "Fuel"             to "fuel",
    "Utilities"        to "utilities",
    "Subscriptions"    to "subscriptions",
    "Entertainment"    to "entertainment",
    "Healthcare"       to "healthcare",
    "Investment"       to "investment",
    "Transfer"         to "transfer_personal",
    "Self Transfer"    to "transfer_self",
    "Bank Charges"     to "bank_charges",
    "Rent"             to "rent",
    "Salary"           to "salary",
    "Education"        to "education",
    "Travel"           to "travel",
    "Fitness"          to "fitness",
    "Personal Care"    to "personal_care",
    "Insurance"        to "insurance",
    "Tax"              to "tax",
    "Charity"          to "charity",
    "Office"           to "office",
    "Pet"              to "pet",
    "Baby"             to "baby",
    "Alcohol"          to "alcohol",
    "Coffee"           to "coffee",
    "Hotel"            to "hotel",
    "Gift"             to "gift",
    "Electronics"      to "electronics",
    "Clothing"         to "clothing",
    "Home Decor"       to "home_decor",
    "Books"            to "books",
    "Sports"           to "sports",
    "Gaming"           to "gaming",
    "Music"            to "music",
    "Art"              to "art",
    "Photography"      to "photography",
    "Car"              to "car",
    "Bike"             to "bike",
    "ATM"              to "atm",
    "Wallet"           to "wallet",
    "EMI"              to "emi",
    "Loan"             to "loan",
    "Other"            to "other"
)
