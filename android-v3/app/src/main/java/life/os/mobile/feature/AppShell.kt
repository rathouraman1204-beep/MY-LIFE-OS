package life.os.mobile.feature

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.launch
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.designsystem.chromiumGlass
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumDrawer
import life.os.mobile.core.designsystem.ChromiumFloatingActionButton
import life.os.mobile.core.designsystem.ChromiumNavigationBar
import life.os.mobile.core.designsystem.ChromiumSearchBar
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.ChromiumTopAppBar
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.navigation.DrawerItems
import life.os.mobile.core.navigation.RootTab
import life.os.mobile.core.navigation.Routes
import life.os.mobile.core.navigation.titleForRoute

private enum class QuickAction {
    Task, Habit, Journal, Expense, Income, Jarvis, Goal, Subject, Project, Savings, Contribute, Reminder, Capture, Assistant
}

@Composable
fun AppShell(state: LifeOsUiState, viewModel: LifeOsViewModel, haze: HazeState) {
    val colors = LocalChromium.current
    val nav = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: RootTab.Today.route
    var panelOpen by remember { mutableStateOf(false) }
    var panelAction by remember { mutableStateOf<QuickAction?>(null) }
    var drawerQuery by remember { mutableStateOf("") }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    val plusRotation by animateFloatAsState(if (panelOpen) 45f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "plus")
    val reduced = state.device.reducedMotion || state.prefs?.reducedMotion == true
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val pending = life.os.mobile.MainActivity.pendingRoute
        if (!pending.isNullOrBlank()) {
            life.os.mobile.MainActivity.pendingRoute = null
            nav.navigate(pending) { launchSingleTop = true }
        }
    }

    fun go(target: String) {
        viewModel.rememberRoute(target)
        val root = target == RootTab.Today.route || target == RootTab.Money.route || target == RootTab.Jarvis.route
        nav.navigate(target) {
            launchSingleTop = true
            if (root) {
                popUpTo(RootTab.Today.route) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    Box(Modifier.fillMaxSize().background(colors.canvasBrush).haze(haze)) {
        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                ChromiumDrawer {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("LIFE OS", color = colors.accent, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Text(state.prefs?.profileName ?: "Personal workspace", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(14.dp))
                        ChromiumSearchBar(drawerQuery, { drawerQuery = it }, "Filter menu")
                        Spacer(Modifier.height(12.dp))
                        val pinned = DrawerItems.filter { it.route in state.device.pinnedRoutes }
                        if (pinned.isNotEmpty() && drawerQuery.isBlank()) {
                            Text("PINNED", color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            pinned.forEach { DrawerRow(it.label, route == it.route, true) {
                                scope.launch { drawer.close() }
                                go(it.route)
                            } }
                        }
                        val recents = state.device.recentRoutes.mapNotNull { id -> DrawerItems.find { it.route == id } }
                        if (recents.isNotEmpty() && drawerQuery.isBlank()) {
                            Text("RECENT", color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            recents.take(4).forEach { item ->
                                DrawerRow(item.label, route == item.route, item.route in state.device.pinnedRoutes) {
                                    scope.launch { drawer.close() }
                                    go(item.route)
                                }
                            }
                        }
                        val filtered = DrawerItems.filter { drawerQuery.isBlank() || it.label.contains(drawerQuery, true) || it.group.contains(drawerQuery, true) }
                        filtered.groupBy { it.group }.forEach { (group, items) ->
                            val closed = group in collapsed && drawerQuery.isBlank()
                            Text(
                                group.uppercase(),
                                color = colors.textMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    collapsed = if (closed) collapsed - group else collapsed + group
                                }.padding(vertical = 6.dp),
                            )
                            if (!closed) {
                                items.forEach { item ->
                                    DrawerRow(item.label, route == item.route, item.route in state.device.pinnedRoutes, onPin = { viewModel.togglePin(item.route) }) {
                                        scope.launch { drawer.close() }
                                        go(item.route)
                                    }
                                }
                            }
                        }
                    }
                }
            },
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    ChromiumTopAppBar(
                        title = titleForRoute(route, LifeOsTime.readableDate(state.today)),
                        navigation = {
                        val root = route == RootTab.Today.route || route == RootTab.Money.route || route == RootTab.Jarvis.route
                        IconButton(onClick = {
                            if (root) scope.launch { drawer.open() } else nav.popBackStack()
                        }) {
                            Icon(if (root) Icons.Outlined.Menu else Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = if (root) "Open menu" else "Back", tint = colors.textPrimary)
                        }
                        },
                        actions = {
                            IconButton(onClick = { go(Routes.Search) }) {
                                Icon(Icons.Outlined.Search, contentDescription = "Search", tint = colors.textPrimary)
                            }
                        },
                    )
                },
                bottomBar = {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ChromiumNavigationBar(
                            labels = RootTab.entries.map { it.label },
                            selectedIndex = RootTab.entries.indexOfFirst { it.route == route },
                            onSelect = { go(RootTab.entries[it].route) },
                            modifier = Modifier.weight(1f),
                        )
                        ChromiumFloatingActionButton(onClick = {
                            panelOpen = !panelOpen
                            if (!panelOpen) panelAction = null
                        }) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription = if (panelOpen) "Close quick add" else "Quick add",
                                tint = colors.textPrimary,
                                modifier = Modifier.rotate(plusRotation).size(28.dp),
                            )
                        }
                    }
                },
            ) { padding ->
                NavHost(
                    navController = nav,
                    startDestination = RootTab.Today.route,
                    modifier = Modifier.padding(padding),
                    enterTransition = { if (reduced) fadeIn(tween(80)) else fadeIn(tween(220)) + slideInHorizontally(tween(280)) { it / 12 } },
                    exitTransition = { fadeOut(tween(if (reduced) 60 else 160)) },
                ) {
                    composable(RootTab.Today.route) { TodayScreen(state, viewModel, ::go) }
                    composable(RootTab.Money.route) { MoneyHubScreen(state, ::go) }
                    composable(RootTab.Jarvis.route) { life.os.mobile.feature.JarvisScreen(state, viewModel) }
                    composable(Routes.Planner) { PlannerScreen(state, viewModel) }
                    composable(Routes.Calendar) { CalendarScreen(state, viewModel, ::go) }
                    composable(Routes.Habits) { HabitsScreen(state, viewModel) }
                    composable(Routes.Journal) { JournalScreen(state, viewModel) }
                    composable(Routes.Search) { SearchScreen(state, viewModel, ::go) }
                    composable(Routes.Settings) { SettingsScreen(state, viewModel) }
                    composable(Routes.Work) { WorkScreen(state, viewModel) }
                    composable(Routes.Focus) { FocusScreen(state, viewModel) }
                    composable(Routes.Learning) { LearningScreen(state, viewModel) }
                    composable(Routes.Goals) { GoalsScreen(state, viewModel) }
                    composable(Routes.Projects) { ProjectsScreen(state, viewModel) }
                    composable(Routes.Coding) { CodingScreen(state, viewModel) }
                    composable(Routes.Sync) { SyncScreen(state, viewModel) }
                    composable(Routes.Overview) { FinancialOverviewScreen(state, ::go) }
                    composable(Routes.QuickExpense) { QuickExpenseScreen(state, viewModel, ::go) }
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
                    composable(Routes.Notifications) { NotificationsScreen(state, viewModel) }
                    composable(Routes.Backups) { BackupsScreen(state, viewModel) }
                }
            }
        }

        AnimatedVisibility(visible = panelOpen, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)).clickable {
                panelOpen = false
                panelAction = null
            })
        }
        AnimatedVisibility(
            visible = panelOpen,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeOut(),
        ) {
            QuickSidePanel(
                route = route,
                action = panelAction,
                savings = state.savings,
                onAction = { panelAction = it },
                onClose = { panelOpen = false; panelAction = null },
                onStartFocus = {
                    viewModel.startFocus()
                    panelOpen = false
                    panelAction = null
                    go(Routes.Focus)
                },
                onSave = { action, text, extra, third ->
                    when (action) {
                        QuickAction.Task -> viewModel.addTask(text)
                        QuickAction.Habit -> viewModel.addHabit(text)
                        QuickAction.Journal -> viewModel.addJournal(text)
                        QuickAction.Expense -> viewModel.addMoney("expense", extra, "General", text.ifBlank { "Expense" })
                        QuickAction.Income -> viewModel.addMoney("income", extra, "General", text.ifBlank { "Income" })
                        QuickAction.Jarvis, QuickAction.Assistant -> viewModel.sendJarvis(text)
                        QuickAction.Goal -> viewModel.addGoal(text)
                        QuickAction.Subject -> viewModel.addSubject(text)
                        QuickAction.Project -> viewModel.addProject(text)
                        QuickAction.Savings -> viewModel.addSavings(text, extra)
                        QuickAction.Contribute -> viewModel.contributeSavings(third.ifBlank { state.savings.firstOrNull()?.id.orEmpty() }, extra)
                        QuickAction.Reminder -> viewModel.addTask(text, start = extra.ifBlank { null }, end = third.ifBlank { null })
                        QuickAction.Capture -> viewModel.captureExpenseText(text)
                    }
                    panelOpen = false
                    panelAction = null
                },
            )
        }
    }
}

@Composable
private fun DrawerRow(label: String, selected: Boolean, pinned: Boolean, onPin: (() -> Unit)? = null, onClick: () -> Unit) {
    val colors = LocalChromium.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (selected) colors.accentForeground else colors.textPrimary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected) colors.accent else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
        if (onPin != null) {
            Text(if (pinned) "Pinned" else "Pin", color = colors.textMuted, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onPin).padding(8.dp))
        }
    }
}

@Composable
private fun QuickSidePanel(
    route: String,
    action: QuickAction?,
    savings: List<life.os.mobile.core.database.SavingsGoalEntity>,
    onAction: (QuickAction?) -> Unit,
    onClose: () -> Unit,
    onStartFocus: () -> Unit,
    onSave: (QuickAction, String, String, String) -> Unit,
) {
    val colors = LocalChromium.current
    var text by remember(action) { mutableStateOf("") }
    var extra by remember(action) { mutableStateOf("") }
    var third by remember(action) { mutableStateOf(savings.firstOrNull()?.id.orEmpty()) }
    Column(
        Modifier.fillMaxHeight().width(312.dp).chromiumGlass(RoundedCornerShape(0.dp)).statusBarsPadding().navigationBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Quick add", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text("Choose what to add. This stays on this phone.", color = colors.textMuted, fontSize = 12.sp)
        if (action == null) {
            val actions = when (route) {
                RootTab.Money.route, Routes.Transactions, Routes.Savings -> listOf(
                    "Add expense" to QuickAction.Expense,
                    "Add income" to QuickAction.Income,
                    "Capture expense text" to QuickAction.Capture,
                    "Add savings goal" to QuickAction.Savings,
                    "Savings contribution" to QuickAction.Contribute,
                )
                RootTab.Jarvis.route -> listOf("Ask JARVIS" to QuickAction.Jarvis, "Assistant action" to QuickAction.Assistant)
                Routes.Goals -> listOf("Add goal" to QuickAction.Goal)
                Routes.Learning -> listOf("Add subject" to QuickAction.Subject)
                Routes.Projects -> listOf("Add project" to QuickAction.Project)
                else -> listOf(
                    "Add task" to QuickAction.Task,
                    "Add reminder" to QuickAction.Reminder,
                    "Add habit" to QuickAction.Habit,
                    "Add quick note" to QuickAction.Journal,
                    "Add goal" to QuickAction.Goal,
                    "Savings contribution" to QuickAction.Contribute,
                    "Assistant action" to QuickAction.Assistant,
                )
            }
            actions.forEach { (label, value) -> ChromiumButton(label, { onAction(value) }, Modifier.fillMaxWidth(), filled = false) }
            Text("File attachments are chosen on the JARVIS screen. They are not sent anywhere while AI is disconnected.", color = colors.textMuted, fontSize = 12.sp)
            if (route != RootTab.Money.route && route != RootTab.Jarvis.route) {
                ChromiumButton("Start focus", onStartFocus, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.weight(1f))
            ChromiumButton("Close", onClose, Modifier.fillMaxWidth(), filled = false)
        } else {
            val money = action in setOf(QuickAction.Expense, QuickAction.Income, QuickAction.Savings, QuickAction.Contribute)
            ChromiumTextField(
                text,
                { text = it },
                when (action) {
                    QuickAction.Savings -> "Goal name"
                    QuickAction.Capture -> "Example: 120 lunch"
                    QuickAction.Contribute -> "Note"
                    else -> if (money) "Description" else "Title"
                },
            )
            if (money || action == QuickAction.Reminder) {
                ChromiumTextField(
                    extra,
                    { extra = it },
                    when (action) {
                        QuickAction.Savings -> "Target amount"
                        QuickAction.Reminder -> "Start HH:mm"
                        else -> "Amount"
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = if (action == QuickAction.Reminder) KeyboardType.Text else KeyboardType.Decimal,
                    ),
                )
            }
            if (action == QuickAction.Reminder) ChromiumTextField(third, { third = it }, "End HH:mm")
            if (action == QuickAction.Contribute) {
                savings.forEach { goal ->
                    ChromiumButton(goal.name, { third = goal.id }, Modifier.fillMaxWidth(), filled = third == goal.id)
                }
            }
            ChromiumButton("Save", { onSave(action, text, extra, third) }, Modifier.fillMaxWidth())
            ChromiumButton("Back", { onAction(null) }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}
