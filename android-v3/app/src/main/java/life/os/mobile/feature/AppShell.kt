package life.os.mobile.feature

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material.icons.outlined.*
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

private fun tabIcon(tab: RootTab) = when (tab) {
    RootTab.Today -> Icons.Outlined.WbSunny
    RootTab.Money -> Icons.Outlined.AccountBalanceWallet
    RootTab.Plan -> Icons.Outlined.EventNote
    RootTab.Growth -> Icons.Outlined.TrendingUp
    RootTab.Work -> Icons.Outlined.WorkOutline
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppShell(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val c = LocalChromium.current
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: RootTab.Today.route
    val tab = rootTabFor(route)
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var quick by rememberSaveable { mutableStateOf<QuickAdd?>(null) }
    var plannerDate by rememberSaveable { mutableStateOf<String?>(null) }
    var txAccount by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val reduced = LocalChromiumMotion.current.reducedMotion

    fun go(target: String) {
        val dest = resolveRoute(target) ?: return
        when {
            dest == Routes.QuickExpense -> quick = QuickAdd.Expense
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
    val imeOpen = WindowInsets.isImeVisible

    CompositionLocalProvider(LocalActions provides actions) {
        Scaffold(
            containerColor = c.canvas,
            contentColor = c.textPrimary,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                Row(
                    Modifier.fillMaxWidth().background(c.canvas).statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tab == null) IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { nav.popBackStack() }, c.textPrimary)
                    else Spacer(Modifier.width(16.dp))
                    Text(
                        if (tab == RootTab.Today) "LIFE OS" else titleForRoute(route),
                        Modifier.weight(1f).padding(start = if (tab == null) 4.dp else 0.dp).semantics { heading() },
                        style = if (tab == RootTab.Today) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        color = if (tab == RootTab.Today) c.accent else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        letterSpacing = if (tab == RootTab.Today) 1.5.sp else 0.sp,
                    )
                    if (tab != null) {
                        Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open JARVIS") { actions.go(Routes.Jarvis) }, contentAlignment = Alignment.Center) {
                            Row(
                                Modifier.clip(CircleShape).background(c.accentSoft).padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(18.dp), tint = c.onAccentSoft)
                                Text("JARVIS", color = c.onAccentSoft, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                        IconAction(Icons.Outlined.Search, "Search", { actions.go(Routes.Search) })
                        IconAction(Icons.Outlined.Settings, "Settings", { actions.go(Routes.Settings) })
                    }
                }
            },
            bottomBar = {
                if (tab != null && !imeOpen) {
                    Column {
                        Hairline()
                        NavigationBar(containerColor = c.surface, tonalElevation = 0.dp) {
                            RootTab.entries.forEach { t ->
                                NavigationBarItem(
                                    selected = t == tab,
                                    onClick = { if (t != tab) actions.go(t.route) },
                                    icon = { Icon(tabIcon(t), null) },
                                    label = { Text(t.label, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.testTag("tab-${t.route}"),
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = c.onAccentSoft, selectedTextColor = c.textPrimary, indicatorColor = c.accentSoft,
                                        unselectedIconColor = c.textMuted, unselectedTextColor = c.textMuted,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
            floatingActionButton = {
                if (tab != null && tab != RootTab.Work) {
                    FloatingActionButton({ menuOpen = true }, containerColor = c.accent, contentColor = c.accentForeground) {
                        Icon(Icons.Outlined.Add, "Quick add")
                    }
                }
            },
        ) { padding ->
            val fade = if (reduced) 0 else 180
            NavHost(
                nav, RootTab.Today.route,
                Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
                enterTransition = { if (reduced) EnterTransition.None else fadeIn(tween(fade)) },
                exitTransition = { if (reduced) ExitTransition.None else fadeOut(tween(fade)) },
                popEnterTransition = { if (reduced) EnterTransition.None else fadeIn(tween(fade)) },
                popExitTransition = { if (reduced) ExitTransition.None else fadeOut(tween(fade)) },
            ) {
                composable(RootTab.Today.route) { TodayScreen(state, viewModel) }
                composable(RootTab.Money.route) { MoneyHubScreen(state, actions.go) }
                composable(RootTab.Plan.route) { PlanHubScreen(state, viewModel) }
                composable(RootTab.Growth.route) { GrowthHubScreen(state, viewModel) }
                composable(Routes.Work) { WorkScreen(state, viewModel) }
                composable(Routes.Jarvis) { JarvisScreen(state, viewModel) }
                composable(Routes.Planner) { PlannerScreen(state, viewModel) }
                composable(Routes.Calendar) { CalendarScreen(state, viewModel, actions.go) }
                composable(Routes.Habits) { HabitsScreen(state, viewModel) }
                composable(Routes.Journal) { JournalScreen(state, viewModel) }
                composable(Routes.Search) { SearchScreen(state, viewModel) }
                composable(Routes.Settings) { SettingsScreen(state, viewModel) }
                composable(Routes.Focus) { FocusScreen(state, viewModel) }
                composable(Routes.Learning) { LearningScreen(state, viewModel) }
                composable(Routes.Goals) { GoalsScreen(state, viewModel) }
                composable(Routes.Projects) { ProjectsScreen(state, viewModel) }
                composable(Routes.Coding) { CodingScreen(state, viewModel) }
                composable(Routes.Sync) { SyncScreen(state, viewModel) }
                composable(Routes.Transactions) { TransactionsScreen(state, viewModel) }
                composable(Routes.Accounts) { AccountsScreen(state, viewModel) }
                composable(Routes.Budgets) { BudgetsScreen(state, viewModel) }
                composable(Routes.Emi) { EmiScreen(state, viewModel) }
                composable(Routes.Savings) { SavingsScreen(state, viewModel) }
                composable(Routes.Analytics) { AnalyticsScreen(state) }
                composable(Routes.Simulator) { SimulatorScreen(state) }
                composable(Routes.WeeklyReview) { ReviewScreen(state, weekly = true) }
                composable(Routes.MonthlyReview) { ReviewScreen(state, weekly = false) }
                composable(Routes.Insights) { InsightsScreen(state) }
                composable(Routes.Protection) { ProtectionScreen() }
                composable(Routes.Phone) { PhoneServicesScreen() }
                composable(Routes.Unavailable) { PhoneServicesScreen() }
                composable(Routes.Notifications) { NotificationsScreen(state, viewModel) }
                composable(Routes.Backups) { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { BackupsScreen(state, viewModel) } }
            }
        }

        if (menuOpen) AppSheet("Quick add", { menuOpen = false }) {
            fun pick(q: QuickAdd) { menuOpen = false; quick = q }
            ListCard {
                ListRow("Expense", "Log something you paid for", Icons.Outlined.Payments, onClick = { pick(QuickAdd.Expense) })
                Hairline()
                ListRow("Income", "Record money you received", Icons.Outlined.SouthWest, c.success, { pick(QuickAdd.Income) })
                Hairline()
                ListRow("Transfer", "Move money between accounts", Icons.Outlined.SwapHoriz, c.info, { pick(QuickAdd.Transfer) })
                Hairline()
                ListRow("Task", "Add to today's plan", Icons.Outlined.CheckCircle, onClick = { pick(QuickAdd.Task) })
                Hairline()
                ListRow("Journal entry", "Write a quick note", Icons.Outlined.EditNote, c.success, { pick(QuickAdd.Journal) })
                Hairline()
                ListRow("Attendance", "Mark today's work status", Icons.Outlined.WorkOutline, c.warning, { menuOpen = false; actions.go(Routes.Work) })
            }
        }
        val close = { quick = null }
        when (quick) {
            null -> Unit
            QuickAdd.Expense -> QuickExpenseSheet(state, viewModel, close)
            QuickAdd.Income -> SimpleMoneySheet(state, viewModel, "income", close)
            QuickAdd.Transfer -> SimpleMoneySheet(state, viewModel, "transfer", close)
            QuickAdd.Task -> SimpleAddSheet("Add task", "What needs doing?", close) { viewModel.addTask(it); viewModel.notify("Task added") }
            QuickAdd.Habit -> SimpleAddSheet("Add habit", "Habit name", close) { viewModel.addHabit(it); viewModel.notify("Habit added") }
            QuickAdd.Journal -> SimpleAddSheet("New journal entry", "What's on your mind?", close, lines = 4) { viewModel.addJournal(it); viewModel.notify("Entry saved") }
        }
    }
}

@Composable
private fun SimpleAddSheet(title: String, label: String, onClose: () -> Unit, lines: Int = 1, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AppSheet(title, onClose) {
        ChromiumTextField(text, { text = it }, label, singleLine = lines == 1, minLines = lines)
        PrimaryButton("Save", text.isNotBlank()) { onSave(text.trim()); onClose() }
    }
}

@Composable
private fun SimpleMoneySheet(state: LifeOsUiState, vm: LifeOsViewModel, type: String, onClose: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf(DailyLogic.defaultAccount(state.accounts, state.device.lastAccountId)) }
    var to by rememberSaveable { mutableStateOf(state.accounts.firstOrNull { it.id != from }?.id.orEmpty()) }
    AppSheet(if (type == "income") "Add income" else "Transfer", onClose) {
        AmountField(amount, { amount = it }, state.currency)
        ChromiumTextField(note, { note = it }, "Description (optional)")
        AccountPicker(if (type == "income") "To account" else "From", state.accounts, from) { from = it; if (to == it) to = "" }
        if (type == "transfer") AccountPicker("To", state.accounts.filter { it.id != from }, to) { to = it }
        PrimaryButton("Save", DailyLogic.validAmount(amount) && from.isNotBlank() && (type == "income" || to.isNotBlank())) {
            if (type == "income") vm.addMoneyFromAccount("income", amount, from, "Income", note.ifBlank { "Income" })
            else vm.transfer(from, to, amount, state.today, note)
            vm.notify(if (type == "income") "Income saved" else "Transfer saved")
            onClose()
        }
    }
}
