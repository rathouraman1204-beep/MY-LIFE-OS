package life.os.mobile.feature
import kotlinx.coroutines.launch

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*

import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.collectLatest
import life.os.mobile.MainActivity

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppShell(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val c = LocalChromium.current
    val nav = rememberNavController()
    val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: RootTab.Today.route
    val tab = rootTabFor(route)
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var quick by rememberSaveable { mutableStateOf<QuickAdd?>(null) }
    var plannerDate by rememberSaveable { mutableStateOf<String?>(null) }
    var txAccount by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val reduced = LocalChromiumMotion.current.reducedMotion
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun go(target: String) {
        val dest = resolveRoute(target) ?: return
        when {
            dest == Routes.QuickExpense -> quick = QuickAdd.Expense
            dest == Routes.AddTask -> quick = QuickAdd.Task
            dest == RootTab.Today.route -> nav.popBackStack(RootTab.Today.route, inclusive = false)
            rootTabFor(dest) != null -> nav.navigate(dest) {
                popUpTo(RootTab.Today.route) { inclusive = false }
                launchSingleTop = true
            }
            else -> nav.navigate(dest) { launchSingleTop = true }
        }
    }

    val pending = MainActivity.pendingRoute
    LaunchedEffect(pending) {
        if (pending != null) {
            MainActivity.pendingRoute = null
            menuOpen = false
            quick = null
            scope.launch { drawer.snapTo(DrawerValue.Closed) }
            go(pending)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.notices.collectLatest { n ->
            val result = snackbar.showSnackbar(n.message, if (n.undo != null) "Undo" else null, duration = if (n.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) n.undo?.invoke()
        }
    }
    val actions = remember(nav) {
        AppActions(
            go = { plannerDate = null; txAccount = null; go(it) },
            add = { quick = it },
            openPlanner = { plannerDate = it; go(Routes.Planner) },
            openTransactions = { txAccount = it; go(Routes.Transactions) },
            notify = { viewModel.notify(it) },
        )
    }
    val imeOpen = WindowInsets.isImeVisible || WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val floating = tab != null && !imeOpen
    val backdrop = rememberBackdrop()
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(state.prefs?.theme) { state.prefs?.theme?.let { life.os.mobile.protection.AppLimits.rememberTheme(appContext, it) } }
    // Remembered so a tab keeps its end padding while it fades out.
    var barHeight by remember { mutableStateOf(0.dp) }
    val timer = state.timer
    LaunchedEffect(timer) {
        if (timer != null && timer.status == "running" && timer.mode == "pomodoro" && timer.targetDurationMs > 0) {
            kotlinx.coroutines.delay((timer.targetDurationMs - DailyLogic.timerElapsed(timer, System.currentTimeMillis())).coerceAtLeast(0) + 200)
            viewModel.stopFocus()
        }
    }

    CompositionLocalProvider(LocalActions provides actions) {
      ModalNavigationDrawer(
        drawerContent = {
            // Hidden drawer items stay out of the accessibility tree.
            if (drawer.isOpen || drawer.targetValue == DrawerValue.Open || drawer.isAnimationRunning) AppDrawer(state, drawer) { r ->
                scope.launch { drawer.close() }
                actions.go(r)
            }
        },
        drawerState = drawer,
        gesturesEnabled = tab != null || drawer.isOpen,
        scrimColor = Color.Black.copy(alpha = 0.45f),
      ) {
        Scaffold(
            Modifier.fillMaxSize().appBackdrop(),
            containerColor = Color.Transparent,
            contentColor = c.textPrimary,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Row(
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).heightIn(min = 56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tab == null) IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", { if (backDispatcher != null) backDispatcher.onBackPressed() else nav.popBackStack() }, c.textPrimary)
                    else IconAction(Icons.Rounded.Menu, "Open menu", { scope.launch { drawer.open() } }, c.textPrimary)
                    Text(
                        if (tab == RootTab.Today) "AMAX" else tab?.label ?: titleForRoute(route),
                        Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
                        style = if (tab == RootTab.Today) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        color = if (tab == RootTab.Today) c.accent else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        letterSpacing = if (tab == RootTab.Today) 1.5.sp else 0.sp,
                    )
                    if (tab != null) {
                        IconAction(Icons.Rounded.Search, "Search", { actions.go(Routes.Search) })
                        IconAction(Icons.Rounded.Settings, "Settings", { actions.go(Routes.Settings) })
                    }
                }
            },
            bottomBar = {
                if (tab != null && floating) CompositionLocalProvider(LocalBackdrop provides backdrop) {
                    BottomNav(tab, { t -> if (t != tab) actions.go(t.route) }, { menuOpen = true })
                }
            },
        ) { padding ->
            val fade = if (reduced) 0 else life.os.mobile.core.designsystem.AmaxMotion.FADE_MS
            val bottom = padding.calculateBottomPadding()
            if (floating && bottom != barHeight) SideEffect { barHeight = bottom }
            val direction = LocalLayoutDirection.current
            // On tabs the page runs under the floating bar.
            val frame = PaddingValues(padding.calculateStartPadding(direction), padding.calculateTopPadding(), padding.calculateEndPadding(direction), if (floating) 0.dp else bottom)
            fun androidx.navigation.NavGraphBuilder.floatingTab(route: String, content: @Composable () -> Unit) = composable(route) {
                CompositionLocalProvider(LocalBottomInset provides if (imeOpen) 0.dp else if (floating) bottom else barHeight, content = content)
            }
            NavHost(
                nav, RootTab.Today.route,
                Modifier.fillMaxSize().backdropSource(if (floating) backdrop else null).padding(frame).consumeWindowInsets(padding).imePadding(),
                enterTransition = { if (reduced) EnterTransition.None else fadeIn(tween(fade)) + slideInVertically(tween(fade)) { it / 28 } },
                exitTransition = { if (reduced) ExitTransition.None else fadeOut(tween(fade)) },
                popEnterTransition = { if (reduced) EnterTransition.None else fadeIn(tween(fade)) },
                popExitTransition = { if (reduced) ExitTransition.None else fadeOut(tween(fade)) + slideOutVertically(tween(fade)) { it / 28 } },
            ) {
                floatingTab(RootTab.Today.route) { TodayScreen(state, viewModel) }
                floatingTab(RootTab.Money.route) { MoneyHubScreen(state, viewModel) }
                composable(Routes.Plan) { PlanHubScreen(state, viewModel) }
                composable(Routes.Growth) { GrowthHubScreen(state, viewModel) }
                composable(Routes.Work) { WorkScreen(state, viewModel) }
                floatingTab(Routes.Jarvis) { JarvisScreen(state, viewModel) }
                composable(Routes.Planner) { PlannerScreen(state, viewModel, plannerDate) }
                composable(Routes.Calendar) { CalendarScreen(state, viewModel) }
                composable(Routes.Habits) { HabitsScreen(state, viewModel) }
                composable(Routes.Journal) { JournalScreen(state, viewModel) }
                composable(Routes.Search) { SearchScreen(state, viewModel) }
                composable(Routes.Settings) { SettingsScreen(state, viewModel) }
                composable(Routes.SnapCheck) { SnapCheckScreen() }
                composable(Routes.Limits) { ProtectionScreen("limits") }
                composable(Routes.WebFilter) { ProtectionScreen("web") }
                composable(Routes.Protection) { ProtectionScreen() }
                composable(Routes.Focus) { FocusScreen(state, viewModel) }
                composable(Routes.Learning) { LearningScreen(state, viewModel) }
                composable(Routes.Goals) { GoalsScreen(state, viewModel) }
                composable(Routes.Projects) { ProjectsScreen(state, viewModel) }
                composable(Routes.Coding) { CodingScreen(state, viewModel) }
                composable(Routes.Transactions) { TransactionsScreen(state, viewModel, txAccount) }
                composable(Routes.Accounts) { AccountsScreen(state, viewModel) }
                composable(Routes.Budgets) { BudgetsScreen(state, viewModel) }
                composable(Routes.Emi) { EmiScreen(state, viewModel) }
                composable(Routes.Savings) { SavingsScreen(state, viewModel) }
                composable(Routes.Analytics) { AnalyticsScreen(state) }
                composable(Routes.Simulator) { SimulatorScreen(state) }
                composable(Routes.WeeklyReview) { ReviewScreen(state, weekly = true) }
                composable(Routes.MonthlyReview) { ReviewScreen(state, weekly = false) }
                composable(Routes.Insights) { InsightsScreen(state) }
                composable(Routes.Phone) { PhoneServicesScreen() }
                composable(Routes.Unavailable) { UnavailableScreen() }
                composable(Routes.Places) { PlaceScreen() }
                composable(Routes.Cloud) { CloudScreen(viewModel) }
                composable(Routes.Assistant) { AssistantSettingsScreen(state, viewModel) }
                composable(Routes.Notifications) { NotificationsScreen(state, viewModel) }
                composable(Routes.Backups) { BackupsScreen(state, viewModel) }
            }
        }
      }
      // Registered after NavHost so Back closes an open drawer first.
      if (drawer.isOpen) androidx.activity.compose.BackHandler { scope.launch { drawer.close() } }

        if (menuOpen) AppSheet("Quick add", { menuOpen = false }) {
            fun pick(q: QuickAdd) { menuOpen = false; quick = q }
            ListCard {
                ListRow("Expense", "Log something you paid for", Icons.Rounded.Payments, onClick = { pick(QuickAdd.Expense) })
                Hairline()
                ListRow("Income", "Record money you received", Icons.Rounded.SouthWest, c.success, { pick(QuickAdd.Income) })
                Hairline()
                ListRow("Transfer", "Move money between accounts", Icons.Rounded.SwapHoriz, c.info, { pick(QuickAdd.Transfer) })
                Hairline()
                ListRow("Task", "Add to today's plan", Icons.Rounded.CheckCircle, onClick = { pick(QuickAdd.Task) })
                Hairline()
                ListRow("Journal entry", "Write a quick note", Icons.Rounded.EditNote, c.success, { pick(QuickAdd.Journal) })
                Hairline()
                ListRow("Attendance", "Mark today's work status", Icons.Rounded.Work, c.warning, { menuOpen = false; actions.go(Routes.Work) })
            }
        }
        val close = { quick = null }
        when (quick) {
            null -> Unit
            QuickAdd.Expense -> QuickExpenseSheet(state, viewModel, close)
            QuickAdd.Income -> TransactionSheet(state, viewModel, null, "income", onClose = close)
            QuickAdd.Transfer -> TransactionSheet(state, viewModel, null, "transfer", onClose = close)
            QuickAdd.Task -> TaskSheet(state, viewModel, null, onClose = close)
            QuickAdd.Habit -> HabitSheet(state, viewModel, null, close)
            QuickAdd.Journal -> JournalSheet(state, viewModel, null, close)
        }
    }
}
