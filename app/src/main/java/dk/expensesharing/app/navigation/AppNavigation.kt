package dk.expensesharing.app.navigation

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dk.expensesharing.app.data.AppContainer
import dk.expensesharing.app.feature.auth.ForgotPasswordScreen
import dk.expensesharing.app.feature.auth.ForgotPasswordViewModel
import dk.expensesharing.app.feature.auth.LoginScreen
import dk.expensesharing.app.feature.auth.LoginViewModel
import dk.expensesharing.app.feature.auth.SignUpScreen
import dk.expensesharing.app.feature.auth.SignUpViewModel
import dk.expensesharing.app.feature.balances.BalancesScreen
import dk.expensesharing.app.feature.balances.BalancesViewModel
import dk.expensesharing.app.feature.expenses.AddExpenseScreen
import dk.expensesharing.app.feature.expenses.AddExpenseViewModel
import dk.expensesharing.app.feature.expenses.ExpenseDetailsScreen
import dk.expensesharing.app.feature.expenses.ExpenseDetailsViewModel
import dk.expensesharing.app.feature.expenses.SharedExpensesScreen
import dk.expensesharing.app.feature.expenses.SharedExpensesViewModel
import dk.expensesharing.app.feature.groups.CreateGroupScreen
import dk.expensesharing.app.feature.groups.CreateGroupViewModel
import dk.expensesharing.app.feature.groups.GroupDetailsScreen
import dk.expensesharing.app.feature.groups.GroupDetailsViewModel
import dk.expensesharing.app.feature.groups.GroupsScreen
import dk.expensesharing.app.feature.groups.GroupsViewModel
import dk.expensesharing.app.feature.groups.ManageMembersScreen
import dk.expensesharing.app.feature.groups.ManageMembersViewModel
import dk.expensesharing.app.feature.notifications.NotificationTarget
import dk.expensesharing.app.feature.notifications.NotificationsScreen
import dk.expensesharing.app.feature.notifications.NotificationsViewModel
import dk.expensesharing.app.feature.payment.PayRoute
import dk.expensesharing.app.feature.payment.PayViewModel
import dk.expensesharing.app.feature.profile.ProfileScreen
import dk.expensesharing.app.feature.profile.ProfileViewModel
import dk.expensesharing.app.feature.splash.SplashScreen
import dk.expensesharing.app.notifications.SystemNotifier
import dk.expensesharing.app.notifications.rememberNotificationPermission
import dk.expensesharing.app.ui.components.OfflineBanner
import dk.expensesharing.app.ui.components.StatusMessage
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// isImeVisible: hide the bottom bar while the keyboard is open.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isOnline by container.networkMonitor.isOnline.collectAsStateWithLifecycle(initialValue = true)

    // The Alerts badge; updates by itself when rows are marked read or pulled.
    val unreadAlerts by container.notificationRepository
        .observeUnreadCount()
        .collectAsStateWithLifecycle(initialValue = 0)

    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route

    // The signed-in user's name, for the initials in the profile pictures.
    // Read again on every screen change, so it follows sign-in and sign-out.
    val userId = container.authRepository.currentUserIdOrNull()
    val myName by remember(userId) {
        container.profileRepository.observeProfile().map { it?.name.orEmpty() }
    }.collectAsStateWithLifecycle(initialValue = "")

    // App start and reconnect: pull the news in the background so the badge
    // and system notifications appear without opening each screen.
    LaunchedEffect(isOnline, userId) {
        if (isOnline && userId != null) {
            SystemNotifier.postNew(context, container.syncCoordinator.pullNews())
        }
    }

    // Coming back to the foreground does the same, so another phone's changes
    // show up just by picking the phone up again.
    LifecycleResumeEffect(Unit) {
        if (isOnline && container.authRepository.currentUserIdOrNull() != null) {
            scope.launch { SystemNotifier.postNew(context, container.syncCoordinator.pullNews()) }
        }
        onPauseOrDispose { }
    }

    val showBottomBar = currentRoute != null && currentRoute !in SignedOutRoutes && !WindowInsets.isImeVisible
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    // App start: once the splash screen is done, ask "Allow notifications?" (first start only).
    val notificationPermission = rememberNotificationPermission()
    val splashDone = currentRoute != null && currentRoute != Routes.Splash
    LaunchedEffect(splashDone) {
        if (splashDone) notificationPermission.requestOnce()
    }

    Scaffold(
        containerColor = Color.White,
        bottomBar = {
            if (showBottomBar) {
                AppBottomBar(
                    selected = BottomTab.forRoute(currentRoute),
                    onTabClick = { tab -> navController.openTab(tab.route) },
                    unreadAlerts = unreadAlerts
                )
            }
        }
    ) { innerPadding ->
        EdgeSwipeBack(
            // Only where there is a screen to go back to, so a swipe never closes the app.
            enabled = navController.previousBackStackEntry != null && currentRoute != Routes.Splash,
            // Same as the phone's back button.
            onBack = { backDispatcher?.onBackPressed() },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                OfflineBanner(visible = !isOnline)

                Box(
                    modifier = Modifier.fillMaxSize().weight(1f)
                ) {
                    AppNavHost(navController, container, isOnline, myName)
                }
            }
        }
    }
}

/** savedStateHandle key for a message shown on the Login screen. */
private const val LOGIN_NOTICE = "login_notice"

/** Screens shown before sign-in: no bottom bar. */
private val SignedOutRoutes = setOf(Routes.Splash, Routes.Login, Routes.SignUp, Routes.ForgotPassword)

/**
 * Opens a bottom bar tab. Groups is always the first screen after sign-in, so the
 * back stack becomes Groups -> tab, and the phone's back button returns to Groups.
 */
private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(Routes.Groups)
        launchSingleTop = true
    }
}

/** Every screen gets its data and actions from its ViewModel; this only wires up navigation. */
@Composable
private fun AppNavHost(navController: NavHostController, container: AppContainer, isOnline: Boolean, myName: String) {
    val openProfile: (NavBackStackEntry) -> Unit = { entry -> navController.navigateFrom(entry, Routes.Profile) }

    NavHost(
        navController = navController,
        startDestination = Routes.Splash
    ) {
        composable(Routes.Splash) {
            SplashScreen(
                checkSignedIn = container::checkSignedIn,
                onFinished = { isSignedIn ->
                    // Not a tap, and must also happen if the app was in the background meanwhile.
                    navController.navigate(if (isSignedIn) Routes.Groups else Routes.Login) {
                        popUpTo(Routes.Splash) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.Login) { entry ->
            val vm: LoginViewModel = viewModel { LoginViewModel(container.authRepository) }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            // A message from Forgot password ("We sent you an email ...").
            val notice by entry.savedStateHandle.getStateFlow<String?>(LOGIN_NOTICE, null)
                .collectAsStateWithLifecycle()
            LaunchedEffect(notice) {
                notice?.let {
                    vm.showMessage(it)
                    entry.savedStateHandle[LOGIN_NOTICE] = null
                }
            }

            LoginScreen(
                uiState = uiState,
                onEmailChanged = vm::updateEmail,
                onPasswordChanged = vm::updatePassword,
                onLogin = vm::login,
                onSignIn = { navController.navigateToGroups(entry) },
                onForgotPassword = { navController.navigateFrom(entry, Routes.ForgotPassword) },
                onSignUp = { navController.navigateFrom(entry, Routes.SignUp) }
            )
        }
        composable(Routes.SignUp) { entry ->
            val vm: SignUpViewModel = viewModel { SignUpViewModel(container.authRepository) }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            SignUpScreen(
                uiState = uiState,
                onNameChanged = vm::updateName,
                onEmailChanged = vm::updateEmail,
                onPasswordChanged = vm::updatePassword,
                onConfirmPasswordChanged = vm::updateConfirmPassword,
                onTermsChanged = vm::updateAcceptTerms,
                onSignUpSubmit = vm::signUp,
                onSignUp = { navController.navigateToGroups(entry) },
                onSignIn = { navController.popFrom(entry) }
            )
        }
        composable(Routes.ForgotPassword) { entry ->
            val vm: ForgotPasswordViewModel = viewModel { ForgotPasswordViewModel(container.authRepository) }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            ForgotPasswordScreen(
                uiState = uiState,
                onEmailChanged = vm::updateEmail,
                onBack = { navController.popFrom(entry) },
                onSendEmail = vm::sendPasswordReset,
                onEmailSent = {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(LOGIN_NOTICE, "We sent you an email with a link to reset your password.")
                    navController.popFrom(entry)
                }
            )
        }
        composable(Routes.Groups) { entry ->
            val vm: GroupsViewModel = viewModel {
                GroupsViewModel(container.groupRepository, container.syncCoordinator)
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            LifecycleResumeEffect(Unit) {
                vm.loadGroups()
                onPauseOrDispose { }
            }

            GroupsScreen(
                groups = uiState.groups,
                isLoading = uiState.isLoading,
                onGroupClick = { navController.navigateFrom(entry, Routes.groupDetails(it.id)) },
                onCreateGroup = { navController.navigateFrom(entry, Routes.CreateGroup) },
                myName = myName,
                onProfileClick = { openProfile(entry) },
                message = uiState.errorMessage
            )
        }
        composable(Routes.CreateGroup) { entry ->
            val vm: CreateGroupViewModel = viewModel { CreateGroupViewModel(container.groupRepository) }
            val request by vm.request.collectAsStateWithLifecycle()
            val created by vm.created.collectAsStateWithLifecycle()

            // Back to Groups, which shows the group from the phone right away.
            LaunchedEffect(created) { if (created) navController.popFrom(entry) }

            CreateGroupScreen(
                onBack = { navController.popFrom(entry) },
                onProfileClick = { openProfile(entry) },
                myName = myName,
                onCreateGroup = vm::createGroup,
                isLoading = request.isLoading,
                message = request.message
            )
        }
        composable(Routes.GroupDetails) { entry ->
            val vm: GroupDetailsViewModel = viewModel {
                GroupDetailsViewModel(createSavedStateHandle(), container.groupRepository, container.syncCoordinator)
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            LoadedScreen(uiState.group, uiState.error) { group ->
                GroupDetailsScreen(
                    group = group,
                    onBack = { navController.popFrom(entry) },
                    onExpenseClick = { navController.navigateFrom(entry, Routes.expenseDetails(it.id)) },
                    onAddExpense = { navController.navigateFrom(entry, Routes.addExpense(group.id)) },
                    onManageMembers = { navController.navigateFrom(entry, Routes.manageMembers(group.id)) }
                )
            }
        }
        composable(Routes.ManageMembers) { entry ->
            val vm: ManageMembersViewModel = viewModel {
                ManageMembersViewModel(createSavedStateHandle(), container.groupRepository, container.syncCoordinator)
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            ManageMembersScreen(
                members = uiState.members,
                onBack = { navController.popFrom(entry) },
                onProfileClick = { openProfile(entry) },
                onAddMember = vm::addMember,
                onRemoveMember = vm::removeMember,
                onCancelInvite = vm::cancelInvite,
                myName = myName,
                isLoading = uiState.isLoading,
                message = uiState.message
            )
        }
        // Add Expense and Edit Expense share the screen and the ViewModel.
        listOf(Routes.AddExpense, Routes.EditExpense).forEach { route ->
            composable(route) { entry ->
                val vm: AddExpenseViewModel = viewModel {
                    AddExpenseViewModel(
                        createSavedStateHandle(),
                        container.groupRepository,
                        container.expenseRepository,
                        container.syncCoordinator,
                        container.authRepository::currentUserIdOrNull
                    )
                }
                val uiState by vm.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(uiState.saved) { if (uiState.saved) navController.popFrom(entry) }

                LoadedScreen(uiState.members, uiState.loadError) { members ->
                    AddExpenseScreen(
                        members = members,
                        initial = uiState.initial,
                        // The signed-in user is listed first.
                        defaultPayerId = members.firstOrNull()?.id,
                        screenTitle = if (uiState.isEdit) "Edit Expense" else "Add Expense",
                        buttonText = if (uiState.isEdit) "Save Changes" else "Add Expense",
                        onBack = { navController.popFrom(entry) },
                        onAddExpense = vm::save,
                        isLoading = uiState.isSaving,
                        message = uiState.message,
                        receiptUri = uiState.receiptUri,
                        onReceiptSelected = vm::selectReceipt,
                        onRemoveReceipt = vm::removeReceipt
                    )
                }
            }
        }
        composable(Routes.ExpenseDetails) { entry ->
            val vm: ExpenseDetailsViewModel = viewModel {
                ExpenseDetailsViewModel(createSavedStateHandle(), container.expenseRepository)
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            // Also after returning from Edit Expense.
            LifecycleResumeEffect(Unit) {
                vm.load()
                onPauseOrDispose { }
            }
            LaunchedEffect(uiState.deleted) { if (uiState.deleted) navController.popFrom(entry) }

            LoadedScreen(uiState.expense, uiState.loadError) { expense ->
                ExpenseDetailsScreen(
                    expense = expense,
                    onBack = { navController.popFrom(entry) },
                    onEditExpense = { navController.navigateFrom(entry, Routes.editExpense(expense.id)) },
                    onDeleteExpense = vm::delete,
                    isLoading = uiState.isDeleting,
                    message = uiState.message
                )
            }
        }
        composable(Routes.SharedExpenses) { entry ->
            val vm: SharedExpensesViewModel = viewModel {
                SharedExpensesViewModel(
                    createSavedStateHandle(),
                    container.expenseRepository,
                    container.syncCoordinator
                )
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            LoadedScreen(uiState.shared, uiState.error) { shared ->
                SharedExpensesScreen(
                    shared = shared,
                    onBack = { navController.popFrom(entry) },
                    onExpenseClick = { navController.navigateFrom(entry, Routes.expenseDetails(it.id)) }
                )
            }
        }
        composable(Routes.Notifications) { entry ->
            val vm: NotificationsViewModel = viewModel {
                NotificationsViewModel(container.notificationRepository, container.syncCoordinator)
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val target by vm.target.collectAsStateWithLifecycle()

            LaunchedEffect(target) {
                when (val t = target) {
                    is NotificationTarget.Expense -> navController.navigateFrom(
                        entry,
                        Routes.expenseDetails(t.expenseId)
                    )
                    is NotificationTarget.Group -> navController.navigateFrom(entry, Routes.groupDetails(t.groupId))
                    null -> return@LaunchedEffect
                }
                vm.onTargetOpened()
            }

            LoadedScreen(uiState.notifications, null) { notifications ->
                NotificationsScreen(
                    notifications = notifications,
                    onNotificationClick = vm::open,
                    onProfileClick = { openProfile(entry) },
                    myName = myName,
                    message = uiState.message
                )
            }
        }
        composable(Routes.Balances) { entry ->
            val vm: BalancesViewModel = viewModel {
                BalancesViewModel(container.balanceRepository, container.syncCoordinator)
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            LoadedScreen(uiState.summary, null) { summary ->
                BalancesScreen(
                    totalBalanceText = summary.totalText,
                    groups = summary.groups,
                    onRemind = { vm.remind(it, isOnline) },
                    onPay = { navController.navigateFrom(entry, Routes.pay(it.groupId, it.userId)) },
                    onRecordReceived = vm::recordPayment,
                    onEntryClick = {
                        navController.navigateFrom(entry, Routes.sharedExpenses(it.groupId, it.userId))
                    },
                    onProfileClick = { openProfile(entry) },
                    myName = myName,
                    isLoading = uiState.isLoading,
                    message = uiState.message
                )
            }
        }
        composable(Routes.Pay) { entry ->
            val vm: PayViewModel = viewModel {
                PayViewModel(
                    createSavedStateHandle(),
                    container.balanceRepository,
                    container.paymentRepository,
                    refresh = { groupId ->
                        // Best effort: the server already has the payment.
                        container.syncCoordinator.syncBalances()
                        container.syncCoordinator.syncGroupByRemoteId(groupId)
                    }
                )
            }
            PayRoute(vm = vm, isOnline = isOnline, onBack = { navController.popFrom(entry) })
        }
        composable(Routes.Profile) { entry ->
            val vm: ProfileViewModel = viewModel {
                ProfileViewModel(
                    container.profileRepository,
                    container.syncCoordinator,
                    hasUnsyncedChanges = container::hasUnsyncedChanges,
                    signOut = container::signOut
                )
            }
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val notificationPermission = rememberNotificationPermission()

            LaunchedEffect(uiState.signedOut) {
                if (uiState.signedOut) {
                    navController.navigate(Routes.Login) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                }
            }

            LoadedScreen(uiState.profile, uiState.loadError) { profile ->
                ProfileScreen(
                    profile = profile,
                    onSaveChanges = { vm.save(it, isOnline) },
                    onSignOut = vm::requestSignOut,
                    systemNotificationsAllowed = notificationPermission.isAllowed,
                    onAllowSystemNotifications = notificationPermission::request,
                    isLoading = uiState.isLoading,
                    message = uiState.message,
                    confirmSignOut = uiState.confirmSignOut,
                    onConfirmSignOut = vm::confirmSignOut,
                    onDismissSignOut = vm::dismissSignOut
                )
            }
        }
    }
}

/*
 * Navigation only happens while the screen that asked for it is the active one.
 * This ignores a second tap on the same button (which would open a screen twice
 * or close two screens), and a save that finishes after the user already left.
 */
private fun NavBackStackEntry.isActive() = lifecycle.currentState == Lifecycle.State.RESUMED

private fun NavHostController.navigateFrom(
    entry: NavBackStackEntry,
    route: String,
    builder: NavOptionsBuilder.() -> Unit = {}
) {
    if (entry.isActive()) navigate(route, builder)
}

private fun NavHostController.popFrom(entry: NavBackStackEntry) {
    if (entry.isActive()) popBackStack()
}

private fun NavHostController.navigateToGroups(entry: NavBackStackEntry) {
    navigateFrom(entry, Routes.Groups) {
        popUpTo(graph.id) { inclusive = true }
    }
}

/** Shows a spinner until [data] is there, [error] if it can't be loaded, and then [content]. */
@Composable
private fun <T> LoadedScreen(data: T?, error: String?, content: @Composable (T) -> Unit) {
    if (data == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            error?.let { StatusMessage(it) } ?: CircularProgressIndicator()
        }
    } else {
        content(data)
    }
}
