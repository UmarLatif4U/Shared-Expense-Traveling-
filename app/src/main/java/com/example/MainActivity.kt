package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.ConnectivityObserver
import com.example.data.PreferencesManager
import com.example.data.ThemeMode
import com.example.data.WalletRepository
import com.example.domain.WalletTransaction
import com.example.ui.screens.AddContributionScreen
import com.example.ui.screens.AddExpenseScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LedgerScreen
import com.example.ui.screens.MembersScreen
import com.example.ui.screens.NoGroupEmptyScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TransactionDetailDialog
import com.example.ui.theme.FriendsWalletTheme
import com.example.ui.viewmodel.GroupsUiState
import com.example.ui.viewmodel.WalletViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

private enum class MainTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    MEMBERS("members", "Members", Icons.Filled.Groups, Icons.Outlined.Groups),
    TRANSACTIONS("transactions", "Transactions", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    REPORTS("reports", "Reports", Icons.Filled.BarChart, Icons.Outlined.BarChart),
    SETTINGS("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

private const val ROUTE_ADD_MONEY = "add_money"
private const val ROUTE_ADD_EXPENSE = "add_expense"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }
}

@Composable
fun AppRoot() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val user = currentUser
    if (user == null) {
        FriendsWalletTheme(themeMode = ThemeMode.SYSTEM) {
            AuthScreen(onAuthSuccess = {})
        }
    } else {
        key(user.uid) {
            AuthenticatedWalletHost(user = user)
        }
    }
}

@Composable
private fun AuthenticatedWalletHost(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: WalletViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                WalletViewModel(
                    repository = WalletRepository(app.applicationContext),
                    preferencesManager = PreferencesManager(app.applicationContext),
                    connectivityObserver = ConnectivityObserver(app.applicationContext),
                    currentUserId = user.uid
                )
            }
        }
    )

    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val groupsState by viewModel.groupsState.collectAsStateWithLifecycle()
    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedbackMessage) {
        val msg = feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    val userDisplayName = user.displayName?.takeIf { it.isNotBlank() }
        ?: user.email?.substringBefore("@")
        ?: "Friend"

    val handleSignOut: () -> Unit = {
        signOut(credentialManager = credentialManager, scope = scope)
    }

    FriendsWalletTheme(themeMode = themeMode) {
        when (val gState = groupsState) {
            is GroupsUiState.Loading -> {
                Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Syncing Friends Wallet...", style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }

            is GroupsUiState.Error -> {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 420.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Unable to Load Groups", style = MaterialTheme.typography.titleLarge)
                            Text(gState.message, style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = handleSignOut) { Text("Sign Out") }
                        }
                    }
                }
            }

            is GroupsUiState.Success -> {
                if (gState.groups.isEmpty() || dashboardState.group == null) {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets.safeDrawing
                    ) { padding ->
                        NoGroupEmptyScreen(
                            userDisplayName = userDisplayName,
                            isSubmitting = isSubmitting,
                            viewModel = viewModel,
                            onSignOutClick = handleSignOut,
                            modifier = Modifier.padding(padding)
                        )
                    }
                } else {
                    MainWalletShell(
                        allGroups = gState.groups,
                        dashboardState = dashboardState,
                        filterState = filterState,
                        themeMode = themeMode,
                        userDisplayName = userDisplayName,
                        userEmail = user.email ?: "",
                        isSubmitting = isSubmitting,
                        snackbarHostState = snackbarHostState,
                        viewModel = viewModel,
                        onSignOutClick = handleSignOut
                    )
                }
            }
        }
    }
}

@Composable
private fun MainWalletShell(
    allGroups: List<com.example.domain.TripGroup>,
    dashboardState: com.example.ui.viewmodel.ActiveGroupDashboardState,
    filterState: com.example.ui.viewmodel.LedgerFilterState,
    themeMode: ThemeMode,
    userDisplayName: String,
    userEmail: String,
    isSubmitting: Boolean,
    snackbarHostState: SnackbarHostState,
    viewModel: WalletViewModel,
    onSignOutClick: () -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isTopLevelTab = MainTab.entries.any { it.route == currentRoute }

    var inspectedTx by remember { mutableStateOf<WalletTransaction?>(null) }

    val navigateToTab: (MainTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useNavRail && isTopLevelTab) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && isTopLevelTab) {
                    NavigationRail {
                        MainTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = MainTab.HOME.route,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(MainTab.HOME.route) {
                        DashboardScreen(
                            state = dashboardState,
                            allGroups = allGroups,
                            userDisplayName = userDisplayName,
                            isSubmitting = isSubmitting,
                            viewModel = viewModel,
                            onAddMoneyClick = { navController.navigate(ROUTE_ADD_MONEY) },
                            onAddExpenseClick = { navController.navigate(ROUTE_ADD_EXPENSE) },
                            onViewAllTransactionsClick = { navigateToTab(MainTab.TRANSACTIONS) },
                            onTransactionClick = { tx -> inspectedTx = tx }
                        )
                    }

                    composable(MainTab.MEMBERS.route) {
                        MembersScreen(
                            state = dashboardState,
                            isSubmitting = isSubmitting,
                            viewModel = viewModel
                        )
                    }

                    composable(MainTab.TRANSACTIONS.route) {
                        LedgerScreen(
                            state = dashboardState,
                            filters = filterState,
                            isSubmitting = isSubmitting,
                            viewModel = viewModel,
                            onInspectTransaction = { tx -> inspectedTx = tx }
                        )
                    }

                    composable(MainTab.REPORTS.route) {
                        ReportsScreen(
                            state = dashboardState,
                            viewModel = viewModel
                        )
                    }

                    composable(MainTab.SETTINGS.route) {
                        SettingsScreen(
                            state = dashboardState,
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            themeMode = themeMode,
                            isSubmitting = isSubmitting,
                            viewModel = viewModel,
                            onSignOutClick = onSignOutClick
                        )
                    }

                    composable(ROUTE_ADD_MONEY) {
                        val group = dashboardState.group
                        if (group != null) {
                            AddContributionScreen(
                                group = group,
                                members = dashboardState.members,
                                isSubmitting = isSubmitting,
                                onBack = { navController.popBackStack() },
                                onSave = { member, amountCents, origCur, origCents, rate, method, ref, notes, timeMillis, reqId ->
                                    viewModel.recordContribution(
                                        member = member,
                                        amountCents = amountCents,
                                        originalCurrency = origCur,
                                        originalAmountCents = origCents,
                                        exchangeRate = rate,
                                        paymentMethod = method,
                                        referenceNumber = ref,
                                        notes = notes,
                                        transactionTimeMillis = timeMillis,
                                        clientRequestId = reqId,
                                        onSuccess = { navController.popBackStack() }
                                    )
                                }
                            )
                        }
                    }

                    composable(ROUTE_ADD_EXPENSE) {
                        val group = dashboardState.group
                        if (group != null) {
                            AddExpenseScreen(
                                group = group,
                                members = dashboardState.members,
                                isAdmin = dashboardState.isAdmin,
                                isSubmitting = isSubmitting,
                                onBack = { navController.popBackStack() },
                                onSave = { title, cat, amountCents, origCur, origCents, rate, desc, receipt, mode, allocs, timeMillis, reqId ->
                                    viewModel.recordOrSubmitExpense(
                                        title = title,
                                        category = cat,
                                        amountCents = amountCents,
                                        originalCurrency = origCur,
                                        originalAmountCents = origCents,
                                        exchangeRate = rate,
                                        description = desc,
                                        receiptUri = receipt,
                                        allocationMode = mode,
                                        allocations = allocs,
                                        transactionTimeMillis = timeMillis,
                                        clientRequestId = reqId,
                                        onSuccess = { navController.popBackStack() }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val activeGroup = dashboardState.group
    inspectedTx?.let { tx ->
        if (activeGroup != null) {
            TransactionDetailDialog(
                tx = tx,
                group = activeGroup,
                members = dashboardState.members,
                isAdmin = dashboardState.isAdmin,
                isSubmitting = isSubmitting,
                onDismiss = { inspectedTx = null },
                onApprove = {
                    viewModel.approvePendingExpense(tx)
                    inspectedTx = null
                },
                onEdit = { newTitle, newAmount, newNotes, newCat, newAllocs, newMode ->
                    viewModel.editTransaction(
                        existingTx = tx,
                        newTitle = newTitle,
                        newAmountCents = newAmount,
                        newNotes = newNotes,
                        newCategory = newCat,
                        newAllocations = newAllocs,
                        newAllocationMode = newMode,
                        onSuccess = { inspectedTx = null }
                    )
                },
                onCancelTransaction = { reason ->
                    viewModel.cancelTransaction(tx, reason) {
                        inspectedTx = null
                    }
                }
            )
        }
    }
}
