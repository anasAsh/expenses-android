package com.anasexpenses.budget

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import com.anasexpenses.budget.ui.components.BudgetBottomNav
import com.anasexpenses.budget.ui.components.BudgetNavItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.NavType
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.anasexpenses.budget.domain.FeatureFlags
import com.anasexpenses.budget.ui.accounts.AccountEditScreen
import com.anasexpenses.budget.ui.accounts.AccountsScreen
import com.anasexpenses.budget.ui.categories.CategoriesScreen
import com.anasexpenses.budget.ui.home.HomeScreen
import com.anasexpenses.budget.ui.navigation.Route
import com.anasexpenses.budget.ui.permissions.PostNotificationsPermissionEffect
import com.anasexpenses.budget.ui.category.CategoryEditScreen
import com.anasexpenses.budget.ui.settings.SettingsScreen
import com.anasexpenses.budget.ui.transactions.TransactionEditScreen
import com.anasexpenses.budget.ui.transactions.TransactionsScreen
import com.anasexpenses.budget.ui.onboarding.OnboardingScreen
import com.anasexpenses.budget.ui.root.RootUiState
import com.anasexpenses.budget.ui.root.RootViewModel
import com.anasexpenses.budget.ui.theme.BudgetTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /**
     * A deep link delivered to the running activity (notification tap), held until the nav
     * graph exists — the activity may still be on its loading state when the intent arrives.
     */
    private var pendingDeepLink by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BudgetTheme {
                BudgetAppEntry(
                    pendingDeepLink = pendingDeepLink,
                    onDeepLinkConsumed = { pendingDeepLink = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) pendingDeepLink = intent
    }
}

@Composable
private fun BudgetAppEntry(pendingDeepLink: Intent?, onDeepLinkConsumed: () -> Unit) {
    val rootVm: RootViewModel = hiltViewModel()
    val state by rootVm.uiState.collectAsStateWithLifecycle()
    when (state) {
        RootUiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        RootUiState.NeedsOnboarding -> OnboardingScreen()
        RootUiState.Ready -> {
            PostNotificationsPermissionEffect()
            BudgetRootScaffold(pendingDeepLink, onDeepLinkConsumed)
        }
    }
}

@Composable
private fun BudgetRootScaffold(pendingDeepLink: Intent?, onDeepLinkConsumed: () -> Unit) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val homeLabel = stringResource(R.string.nav_home)
    val categoriesLabel = stringResource(R.string.nav_categories)
    val accountsLabel = stringResource(R.string.nav_accounts)
    val settingsLabel = stringResource(R.string.nav_settings)

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            BudgetBottomNav(
                items = listOfNotNull(
                    BudgetNavItem(
                        icon = Icons.Default.Home,
                        iconContentDescription = homeLabel,
                        label = homeLabel,
                        selected = currentDestination?.route?.let { r ->
                            r == Route.Home.route ||
                                r == Route.Transactions.route ||
                                r == Route.TransactionsNeedsReview.route ||
                                r.startsWith("transactionEdit/")
                        } == true,
                        onClick = { navigateTopLevel(Route.Home.route) },
                    ),
                    BudgetNavItem(
                        icon = Icons.Default.Category,
                        iconContentDescription = categoriesLabel,
                        label = categoriesLabel,
                        selected = currentDestination?.route?.let { r ->
                            r == Route.Categories.route ||
                                r.startsWith("transactions/category/") ||
                                r.startsWith("categoryEdit/")
                        } == true,
                        onClick = { navigateTopLevel(Route.Categories.route) },
                    ),
                    BudgetNavItem(
                        icon = Icons.Default.AccountBalanceWallet,
                        iconContentDescription = accountsLabel,
                        label = accountsLabel,
                        selected = currentDestination?.route?.let { r ->
                            r == Route.Accounts.route ||
                                r.startsWith("transactions/account/") ||
                                r.startsWith("accountEdit/")
                        } == true,
                        onClick = { navigateTopLevel(Route.Accounts.route) },
                    ).takeIf { FeatureFlags.ACCOUNTS_ENABLED },
                    BudgetNavItem(
                        icon = Icons.Default.Settings,
                        iconContentDescription = settingsLabel,
                        label = settingsLabel,
                        selected = currentDestination?.hierarchy?.any { it.route == Route.Settings.route } == true,
                        onClick = { navigateTopLevel(Route.Settings.route) },
                    ),
                ),
            )
        },
    ) { innerPadding ->
        // Consume the insets so each screen's own Scaffold doesn't pad for the system bars again.
        Box(modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = Route.Home.route,
            ) {
            composable(
                route = Route.Home.route,
                deepLinks = listOf(
                    navDeepLink { uriPattern = "anasexpenses://app/home" },
                ),
            ) {
                HomeScreen(
                    onTransactionClick = { id ->
                        navController.navigate(Route.TransactionEdit.routeWithArgs(id))
                    },
                    onNeedsReviewClick = {
                        navController.navigate(Route.TransactionsNeedsReview.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable(Route.Categories.route) {
                CategoriesScreen(
                    onCycleClick = { navigateTopLevel(Route.Home.route) },
                    onCategoryClick = { categoryId ->
                        navController.navigate(Route.TransactionsForCategory.routeWithArgs(categoryId))
                    },
                    onEditCategory = { categoryId ->
                        navController.navigate(Route.CategoryEdit.routeWithArgs(categoryId))
                    },
                )
            }
            composable(Route.Accounts.route) {
                AccountsScreen(
                    onAddAccount = {
                        navController.navigate(Route.AccountEdit.routeWithArgs(-1L))
                    },
                    onEditAccount = { accountId ->
                        navController.navigate(Route.AccountEdit.routeWithArgs(accountId))
                    },
                )
            }
            composable(
                route = Route.AccountEdit.route,
                arguments = listOf(
                    navArgument("accountId") { type = NavType.LongType },
                ),
            ) {
                AccountEditScreen(
                    onNavigateUp = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() },
                )
            }
            composable(
                route = Route.TransactionsForAccount.route,
                arguments = listOf(
                    navArgument("accountId") { type = NavType.LongType },
                ),
            ) {
                TransactionsScreen(
                    onEditTransaction = { id ->
                        navController.navigate(Route.TransactionEdit.routeWithArgs(id))
                    },
                    onNavigateUp = { navController.navigateUp() },
                )
            }
            composable(
                route = Route.Transactions.route,
                deepLinks = listOf(
                    navDeepLink { uriPattern = "anasexpenses://app/transactions" },
                ),
            ) {
                TransactionsScreen(
                    onEditTransaction = { id ->
                        navController.navigate(Route.TransactionEdit.routeWithArgs(id))
                    },
                    onNavigateUp = { navController.navigateUp() },
                )
            }
            composable(route = Route.TransactionsNeedsReview.route) {
                TransactionsScreen(
                    onEditTransaction = { id ->
                        navController.navigate(Route.TransactionEdit.routeWithArgs(id))
                    },
                    onNavigateUp = { navController.navigateUp() },
                    initialFilter = "needs",
                )
            }
            composable(
                route = Route.TransactionsForCategory.route,
                arguments = listOf(
                    navArgument("categoryId") { type = NavType.LongType },
                ),
            ) {
                TransactionsScreen(
                    onEditTransaction = { id ->
                        navController.navigate(Route.TransactionEdit.routeWithArgs(id))
                    },
                    onNavigateUp = { navController.navigateUp() },
                )
            }
            composable(
                route = Route.TransactionEdit.route,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                ),
            ) {
                TransactionEditScreen(onClose = { navController.popBackStack() })
            }
            composable(Route.Settings.route) {
                SettingsScreen()
            }
            composable(
                route = Route.CategoryEdit.route,
                arguments = listOf(
                    navArgument("categoryId") { type = NavType.LongType },
                ),
            ) {
                CategoryEditScreen(onClose = { navController.popBackStack() })
            }
            }
        }
    }

    // NavHost resolves the launch intent's deep link itself when it sets its graph. Intents that
    // arrive later are forwarded here; the effect runs after NavHost has composed, so the graph
    // is always in place.
    LaunchedEffect(pendingDeepLink) {
        if (pendingDeepLink != null) {
            navController.handleDeepLink(pendingDeepLink)
            onDeepLinkConsumed()
        }
    }
}
