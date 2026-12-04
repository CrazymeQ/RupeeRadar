package com.expensetracker.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every navigable destination in the app.
 *
 * Top-level [BottomNavItem] entries appear in the bottom navigation bar.
 * Nested routes (ReviewScreen, CategoryDetail, etc.) are plain objects.
 */
sealed class AppDestination(val route: String) {

    // ── Onboarding ───────────────────────────────────────────────────────────
    object Onboarding : AppDestination("onboarding")

    // ── Bottom-nav root screens ──────────────────────────────────────────────
    object Dashboard     : AppDestination("dashboard")
    object Transactions  : AppDestination("transactions")
    object Analytics     : AppDestination("analytics")
    object Settings      : AppDestination("settings")

    // ── Nested / modal screens ────────────────────────────────────────────────
    object AddTransaction : AppDestination("add_transaction")
    object Review         : AppDestination("review")
    object CategoryList  : AppDestination("settings/categories")
    object RuleList      : AppDestination("settings/rules")
    object BudgetList    : AppDestination("settings/budgets")
    object NotifSources  : AppDestination("settings/notifications")
    object BackupRestore : AppDestination("settings/backup")
    object Cards         : AppDestination("settings/cards")
    object Recurring     : AppDestination("settings/recurring")
    object HistoryScan   : AppDestination("scan")
    object Unrecognized  : AppDestination("unrecognized")
    object CaptureHelp   : AppDestination("settings/capture_help")
    object CsvImport     : AppDestination("settings/csv_import")
    object Tags          : AppDestination("settings/tags")
    object Ledger        : AppDestination("settings/ledger")
    object Goals         : AppDestination("settings/goals")
    object CardStatement : AppDestination("settings/cards/{accountId}") {
        fun route(accountId: Long) = "settings/cards/$accountId"
    }
}

/** Descriptor for each bottom-nav tab. */
data class BottomNavItem(
    val destination: AppDestination,
    val label: String,
    val icon: ImageVector
)

val bottomNavItems = listOf(
    BottomNavItem(AppDestination.Dashboard,    "Home",         Icons.Filled.Home),
    BottomNavItem(AppDestination.Transactions, "Transactions", Icons.Filled.List),
    BottomNavItem(AppDestination.Analytics,    "Analytics",    Icons.Filled.Analytics),
    BottomNavItem(AppDestination.Settings,     "Settings",     Icons.Filled.Settings),
)
