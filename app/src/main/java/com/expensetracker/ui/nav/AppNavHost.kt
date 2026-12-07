package com.expensetracker.ui.nav

import com.expensetracker.ui.theme.Motion
import androidx.navigation.NavBackStackEntry
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.expensetracker.ui.addtransaction.AddTransactionScreen
import com.expensetracker.ui.analytics.AnalyticsScreen
import com.expensetracker.ui.dashboard.DashboardScreen
import com.expensetracker.ui.onboarding.OnboardingScreen
import com.expensetracker.ui.onboarding.OnboardingViewModel
import com.expensetracker.ui.review.ReviewScreen
import com.expensetracker.ui.settings.BackupRestoreScreen
import com.expensetracker.ui.settings.BudgetListScreen
import com.expensetracker.ui.settings.CategoryListScreen
import com.expensetracker.ui.settings.NotificationSourcesScreen
import com.expensetracker.ui.settings.RuleListScreen
import com.expensetracker.ui.settings.SettingsScreen
import com.expensetracker.ui.transactions.TransactionsScreen

/**
 * Root navigation graph.
 *
 * Start destination is determined by whether onboarding has been completed.
 * Once complete, the main bottom-nav graph is shown.
 */
@Composable
fun AppNavHost(pendingOpen: String? = null, onOpened: () -> Unit = {}) {
    val onboardingVm: OnboardingViewModel = viewModel()
    val startDest = if (onboardingVm.isOnboardingDone)
        AppDestination.Dashboard.route
    else
        AppDestination.Onboarding.route

    val navController = rememberNavController()
    /** Picked on Home's graph, waiting for the Transactions tab to apply it. */
    var spendDrill by remember { mutableStateOf<com.expensetracker.data.filter.SpendDrill?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    // "+ Cash" from the widget / Quick Settings tile (only after onboarding).
    androidx.compose.runtime.LaunchedEffect(pendingOpen) {
        val entry = com.expensetracker.widget.CashEntry
        if (pendingOpen != null && onboardingVm.isOnboardingDone) when {
            pendingOpen == entry.OPEN_TRANSACTIONS ->
                navController.navigate(AppDestination.Transactions.route) { launchSingleTop = true }
            pendingOpen.startsWith(entry.OPEN_ADD_CASH) -> {
                val cat = entry.categoryOf(pendingOpen)
                navController.navigate(AppDestination.AddTransaction.route + (cat?.let { "?cat=$it" } ?: "")) { launchSingleTop = true }
            }
        }
        if (pendingOpen != null) onOpened()
    }
    val navBackStack  by navController.currentBackStackEntryAsState()
    val currentRoute  = navBackStack?.destination?.route

    val rootRoutes = bottomNavItems.map { it.destination.route }

    // Show bottom nav and FAB only on the four root tabs
    val showBottomNav = currentRoute in rootRoutes
    // FAB hidden on Settings tab (no natural "add" action there)
    val showFab = currentRoute in listOf(
        AppDestination.Dashboard.route,
        AppDestination.Transactions.route,
        AppDestination.Analytics.route
    )

    Scaffold(
        bottomBar = {
            if (showBottomNav) {
                NavigationBar {
                    val currentDest = navBackStack?.destination
                    bottomNavItems.forEach { item ->
                        NavigationBarItem(
                            selected = currentDest?.hierarchy?.any {
                                it.route == item.destination.route
                            } == true,
                            onClick  = onClick@{
                                // Home is the bottom of the stack: go back down to it. Navigating with
                                // restoreState would bring back whatever was just popped off it, so the
                                // button would bounce straight back to Transactions.
                                if (item.destination == AppDestination.Dashboard) {
                                    if (currentRoute == item.destination.route ||
                                        navController.popBackStack(item.destination.route, inclusive = false)) return@onClick
                                }
                                // Same for Analytics when a chart pushed Transactions on top of it.
                                if (item.destination == AppDestination.Analytics &&
                                    navController.popBackStack(item.destination.route, inclusive = false)) return@onClick
                                navController.navigate(item.destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState    = item.destination != AppDestination.Dashboard
                                }
                            },
                            icon  = { Icon(item.icon, item.label) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (showFab) {
                FloatingActionButton(
                    onClick = { navController.navigate(AppDestination.AddTransaction.route) },
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(Icons.Filled.Add, "Add transaction")
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController    = navController,
            startDestination = startDest,
            modifier         = Modifier.padding(innerPadding),
            // Tabs are switched all day: no animation. Other screens get a short fade.
            enterTransition    = { if (betweenTabs()) EnterTransition.None else screenIn },
            exitTransition     = { if (betweenTabs()) ExitTransition.None else screenOut },
            popEnterTransition = { if (betweenTabs()) EnterTransition.None else screenIn },
            popExitTransition  = { if (betweenTabs()) ExitTransition.None else screenOut },
        ) {
            // ── Onboarding ────────────────────────────────────────────────────
            composable(AppDestination.Onboarding.route) {
                OnboardingScreen(
                    onFinished = {
                        // With SMS access the history scan is running: show its progress first.
                        val next = if (context.checkSelfPermission(android.Manifest.permission.READ_SMS) ==
                            android.content.pm.PackageManager.PERMISSION_GRANTED) AppDestination.HistoryScan else AppDestination.Dashboard
                        navController.navigate(next.route) {
                            popUpTo(AppDestination.Onboarding.route) { inclusive = true }
                        }
                    }
                )
            }

            // ── Main tabs ─────────────────────────────────────────────────────
            composable(AppDestination.Dashboard.route) {
                DashboardScreen(
                    onReviewClick      = { navController.navigate(AppDestination.Review.route) },
                    onTransactionClick = { navController.navigate(AppDestination.Transactions.route) },
                    onRecurringClick   = { navController.navigate(AppDestination.Recurring.route) },
                    onFixCapture       = { navController.navigate(AppDestination.CaptureHelp.route) },
                    onUnrecognizedClick = { navController.navigate(AppDestination.Unrecognized.route) },
                    onShowTransactions = { drill ->
                        spendDrill = drill
                        // Pushed on top of Home, which stays as it is for Back to return to.
                        navController.navigate(AppDestination.Transactions.route) { launchSingleTop = true }
                    }
                )
            }

            composable(AppDestination.Transactions.route) {
                TransactionsScreen(
                    onTransactionClick = { /* detail sheet is inline */ },
                    drill = spendDrill,
                    onDrillApplied = { spendDrill = null },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(AppDestination.Analytics.route) {
                AnalyticsScreen(
                    onOpenTags = { navController.navigate(AppDestination.Tags.route) },
                    onShowTransactions = { drill ->
                        spendDrill = drill
                        navController.navigate(AppDestination.Transactions.route) { launchSingleTop = true }
                    }
                )
            }

            composable(AppDestination.Settings.route) {
                SettingsScreen(
                    onNavigate = { dest -> navController.navigate(dest.route) }
                )
            }

            // ── Add Transaction ───────────────────────────────────────────────
            composable(
                AppDestination.AddTransaction.route + "?cat={cat}",
                arguments = listOf(androidx.navigation.navArgument("cat") {
                    type = androidx.navigation.NavType.LongType; defaultValue = -1L })
            ) {
                AddTransactionScreen(onBack = { navController.popBackStack() })
            }

            // ── Review screen (from Dashboard needs-review banner) ────────────
            composable(AppDestination.Review.route) {
                ReviewScreen(onBack = { navController.popBackStack() })
            }

            // ── Settings sub-screens ──────────────────────────────────────────
            composable(AppDestination.CategoryList.route) {
                CategoryListScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.RuleList.route) {
                RuleListScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.BudgetList.route) {
                BudgetListScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.NotifSources.route) {
                NotificationSourcesScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.BackupRestore.route) {
                BackupRestoreScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.Cards.route) {
                com.expensetracker.ui.cards.CardsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCard = { id -> navController.navigate(AppDestination.CardStatement.route(id)) }
                )
            }

            composable(AppDestination.HistoryScan.route) {
                com.expensetracker.ui.capture.HistoryScanScreen(
                    onDone = {
                        navController.navigate(AppDestination.Dashboard.route) {
                            popUpTo(AppDestination.HistoryScan.route) { inclusive = true }
                        }
                    },
                    onOpenUnrecognized = { navController.navigate(AppDestination.Unrecognized.route) }
                )
            }

            composable(AppDestination.Unrecognized.route) {
                com.expensetracker.ui.capture.UnrecognizedScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.CaptureHelp.route) {
                com.expensetracker.ui.capture.CaptureHelpScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.Tags.route) {
                com.expensetracker.ui.organize.TagsScreen(onBack = { navController.popBackStack() })
            }
            composable(AppDestination.Ledger.route) {
                com.expensetracker.ui.organize.LedgerScreen(onBack = { navController.popBackStack() })
            }
            composable(AppDestination.Goals.route) {
                com.expensetracker.ui.organize.GoalsScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.CsvImport.route) {
                com.expensetracker.ui.importer.CsvImportScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.Recurring.route) {
                com.expensetracker.ui.recurring.RecurringScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.CardStatement.route) { entry ->
                val id = entry.arguments?.getString("accountId")?.toLongOrNull() ?: return@composable
                com.expensetracker.ui.cards.CardStatementScreen(id, onBack = { navController.popBackStack() })
            }
        }
    }
}

private val tabRoutes = bottomNavItems.map { it.destination.route }.toSet()

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() =
    initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes

private val screenIn = fadeIn(tween(Motion.SCREEN_IN_MS, easing = Motion.EaseOut))
private val screenOut = fadeOut(tween(Motion.SCREEN_OUT_MS, easing = Motion.EaseOut))
