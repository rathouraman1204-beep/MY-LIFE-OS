package life.os.mobile.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.Money
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumChatBubble
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumLoadingState
import life.os.mobile.core.designsystem.ChromiumRadius
import life.os.mobile.core.designsystem.ChromiumSearchBar
import life.os.mobile.core.designsystem.ChromiumTaskRow
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.ChromiumTheme
import life.os.mobile.core.designsystem.LifeOsThemes
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.navigation.DrawerItems
import life.os.mobile.core.navigation.RootTab
import life.os.mobile.core.navigation.Routes

private enum class QuickAction { Task, Habit, Journal, Expense, Income, Jarvis, Goal, Subject, Project, Savings }

@Composable
fun LifeOsRoot(viewModel: LifeOsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val prefs = state.prefs
    ChromiumTheme(theme = prefs?.theme ?: "dark", visualStyle = prefs?.visualStyle ?: "dusk") {
        when {
            state.error != null -> ChromiumEmptyState("Could not open LIFE OS", state.error ?: "")
            !state.ready || prefs == null -> ChromiumLoadingState()
            !prefs.onboardingCompleted -> OnboardingScreen(onDone = viewModel::completeOnboarding)
            else -> AppShell(state, viewModel)
        }
    }
}

@Composable
private fun OnboardingScreen(onDone: (String, String) -> Unit) {
    val colors = LocalChromium.current
    var name by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("chrome") }
    Column(
        Modifier.fillMaxSize().background(colors.canvasBrush).statusBarsPadding().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("LIFE OS", color = colors.accent, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text("Architect your future.", color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Text("Choose a look. You can change it later in Settings.", color = colors.textSecondary)
        ChromiumTextField(name, { name = it }, "Your name")
        LifeOsThemes.all.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { theme ->
                    val selected = style == theme.id
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) colors.accent else colors.elevated)
                            .border(1.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(20.dp))
                            .clickable { style = theme.id }
                            .padding(14.dp),
                    ) {
                        Text(theme.label, color = if (selected) colors.accentForeground else colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        ChromiumButton("Enter LIFE OS", { onDone(name, style) }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun AppShell(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val nav = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: RootTab.Today.route
    var panelOpen by remember { mutableStateOf(false) }
    var panelAction by remember { mutableStateOf<QuickAction?>(null) }
    val plusRotation by animateFloatAsState(if (panelOpen) 45f else 0f, spring(stiffness = Spring.StiffnessMediumLow), label = "plus")

    Box(Modifier.fillMaxSize().background(colors.canvasBrush)) {
        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                Column(
                    Modifier.fillMaxHeight().width(320.dp).background(colors.surface).statusBarsPadding().padding(18.dp).verticalScroll(rememberScrollState()),
                ) {
                    Text("LIFE OS", color = colors.accent, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text(state.prefs?.profileName ?: "Personal workspace", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    ChromiumSearchBar("", {
                        scope.launch { drawer.close() }
                        nav.navigate(Routes.Search)
                    }, "Search LifeOS")
                    Spacer(Modifier.height(14.dp))
                    DrawerItems.groupBy { it.group }.forEach { (group, items) ->
                        Text(group.uppercase(), color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        items.forEach { item ->
                            val selected = route == item.route
                            Text(
                                item.label,
                                color = if (selected) colors.accentForeground else colors.textPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) colors.accent else Color.Transparent)
                                    .clickable {
                                        scope.launch { drawer.close() }
                                        nav.navigate(item.route) { launchSingleTop = true }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            },
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { scope.launch { drawer.open() } }) {
                            Icon(Icons.Outlined.Menu, contentDescription = "Open menu", tint = colors.textPrimary)
                        }
                        Text(
                            when (route) {
                                RootTab.Money.route -> "Money"
                                RootTab.Jarvis.route -> "JARVIS"
                                Routes.Settings -> "Settings"
                                Routes.Work -> "Work"
                                Routes.Focus -> "Focus"
                                Routes.Learning -> "Learning"
                                Routes.Goals -> "Goals"
                                Routes.Projects -> "Projects"
                                Routes.Coding -> "Coding"
                                Routes.Sync -> "Cloud sync"
                                Routes.Planner -> "Tasks"
                                Routes.Habits -> "Habits"
                                Routes.Journal -> "Journal"
                                Routes.Search -> "Search"
                                else -> LifeOsTime.readableDate(state.today)
                            },
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { nav.navigate(Routes.Search) }) {
                            Icon(Icons.Outlined.Search, contentDescription = "Search", tint = colors.textPrimary)
                        }
                    }
                },
                bottomBar = {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(ChromiumRadius.pill))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(ChromiumRadius.pill))
                                .padding(6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            RootTab.entries.forEach { tab ->
                                val selected = route == tab.route
                                Text(
                                    tab.label,
                                    color = if (selected) colors.accentForeground else colors.textSecondary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(ChromiumRadius.pill))
                                        .background(if (selected) colors.accent else Color.Transparent)
                                        .clickable { nav.navigate(tab.route) { launchSingleTop = true } }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    panelOpen = !panelOpen
                                    if (!panelOpen) panelAction = null
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.Add,
                                contentDescription = if (panelOpen) "Close quick add" else "Quick add",
                                tint = colors.accentForeground,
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
                    enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(280)) { it / 12 } },
                    exitTransition = { fadeOut(tween(160)) },
                    popEnterTransition = { fadeIn(tween(200)) + slideInHorizontally(tween(240)) { -it / 14 } },
                    popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 14 } },
                ) {
                    composable(RootTab.Today.route) { TodayScreen(state, viewModel) }
                    composable(RootTab.Money.route) { MoneyScreen(state) }
                    composable(RootTab.Jarvis.route) { JarvisScreen(state, viewModel) }
                    composable(Routes.Planner) { PlannerScreen(state, viewModel) }
                    composable(Routes.Habits) { HabitsScreen(state, viewModel) }
                    composable(Routes.Journal) { JournalScreen(state, viewModel) }
                    composable(Routes.Search) { SearchScreen(viewModel) }
                    composable(Routes.Settings) { SettingsScreen(state, viewModel) }
                    composable(Routes.Work) { WorkScreen(state, viewModel) }
                    composable(Routes.Focus) { FocusScreen(state, viewModel) }
                    composable(Routes.Learning) { LearningScreen(state, viewModel) }
                    composable(Routes.Goals) { GoalsScreen(state, viewModel) }
                    composable(Routes.Projects) { ProjectsScreen(state, viewModel) }
                    composable(Routes.Coding) { CodingScreen(state, viewModel) }
                    composable(Routes.Sync) { SyncScreen(state) }
                }
            }
        }

        AnimatedVisibility(visible = panelOpen, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)).clickable {
                    panelOpen = false
                    panelAction = null
                },
            )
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
                onAction = { panelAction = it },
                onClose = {
                    panelOpen = false
                    panelAction = null
                },
                onStartFocus = {
                    viewModel.startFocus()
                    panelOpen = false
                    panelAction = null
                    nav.navigate(Routes.Focus)
                },
                onSave = { action, text, extra ->
                    when (action) {
                        QuickAction.Task -> viewModel.addTask(text)
                        QuickAction.Habit -> viewModel.addHabit(text)
                        QuickAction.Journal -> viewModel.addJournal(text)
                        QuickAction.Expense -> viewModel.addMoney("expense", extra, "General", text.ifBlank { "Expense" })
                        QuickAction.Income -> viewModel.addMoney("income", extra, "General", text.ifBlank { "Income" })
                        QuickAction.Jarvis -> viewModel.sendJarvis(text)
                        QuickAction.Goal -> viewModel.addGoal(text)
                        QuickAction.Subject -> viewModel.addSubject(text)
                        QuickAction.Project -> viewModel.addProject(text)
                        QuickAction.Savings -> viewModel.addSavings(text, extra)
                    }
                    panelOpen = false
                    panelAction = null
                },
            )
        }
    }
}

@Composable
private fun QuickSidePanel(
    route: String,
    action: QuickAction?,
    onAction: (QuickAction?) -> Unit,
    onClose: () -> Unit,
    onStartFocus: () -> Unit,
    onSave: (QuickAction, String, String) -> Unit,
) {
    val colors = LocalChromium.current
    var text by remember(action) { mutableStateOf("") }
    var extra by remember(action) { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxHeight()
            .width(312.dp)
            .background(colors.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Quick add", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Text("This panel slides in from the side.", color = colors.textMuted, fontSize = 12.sp)
        if (action == null) {
            val actions = when (route) {
                RootTab.Money.route -> listOf("Add expense" to QuickAction.Expense, "Add income" to QuickAction.Income, "Add savings goal" to QuickAction.Savings)
                RootTab.Jarvis.route -> listOf("Ask JARVIS" to QuickAction.Jarvis)
                Routes.Goals -> listOf("Add goal" to QuickAction.Goal)
                Routes.Learning -> listOf("Add subject" to QuickAction.Subject)
                Routes.Projects -> listOf("Add project" to QuickAction.Project)
                else -> listOf(
                    "Add task" to QuickAction.Task,
                    "Add habit" to QuickAction.Habit,
                    "Add quick note" to QuickAction.Journal,
                    "Add goal" to QuickAction.Goal,
                )
            }
            actions.forEach { (label, value) ->
                ChromiumButton(label, { onAction(value) }, Modifier.fillMaxWidth(), filled = false)
            }
            if (route != RootTab.Money.route && route != RootTab.Jarvis.route) {
                ChromiumButton("Start focus", onStartFocus, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.weight(1f))
            ChromiumButton("Close", onClose, Modifier.fillMaxWidth(), filled = false)
        } else {
            val money = action == QuickAction.Expense || action == QuickAction.Income || action == QuickAction.Savings
            ChromiumTextField(text, { text = it }, if (action == QuickAction.Savings) "Goal name" else if (money) "Description" else "Title")
            if (money) {
                ChromiumTextField(
                    extra,
                    { extra = it },
                    if (action == QuickAction.Savings) "Target amount" else "Amount",
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            ChromiumButton("Save", { onSave(action, text, extra) }, Modifier.fillMaxWidth())
            ChromiumButton("Back", { onAction(null) }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
private fun TodayScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    val prefs = state.prefs ?: return
    val todayTasks = state.tasks.filter { it.date == state.today }
    val spent = state.transactions.filter { it.date == state.today && it.type == "expense" }.sumOf { it.amountMinor }
    val doneHabits = state.habitLogs.count { it.date == state.today && it.status == "completed" }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Text("${LifeOsTime.greeting(prefs.timezone)}, ${prefs.profileName}.", color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(LifeOsTime.clock(prefs.timezone), color = colors.textSecondary)
        }
        item {
            ChromiumCard {
                Text("JARVIS daily briefing", color = colors.accent, fontWeight = FontWeight.Bold)
                Text(viewModel.localBriefing(), color = colors.textSecondary)
            }
        }
        item {
            ChromiumCard {
                Text("Today's priorities", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (todayTasks.isEmpty()) Text("No tasks yet. Tap + to add one.", color = colors.textMuted)
                todayTasks.forEach { task ->
                    ChromiumTaskRow(task.title, task.status == "done", { viewModel.toggleTask(task) }, task.category)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ChromiumCard(Modifier.weight(1f)) {
                    Text("Spent today", color = colors.textMuted, fontSize = 12.sp)
                    Text(Money.format(spent, prefs.currency), color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                ChromiumCard(Modifier.weight(1f)) {
                    Text("Habits", color = colors.textMuted, fontSize = 12.sp)
                    Text("$doneHabits / ${state.habits.size}", color = colors.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            ChromiumCard {
                Text("Habits", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (state.habits.isEmpty()) Text("No habits yet.", color = colors.textMuted)
                state.habits.forEach { habit ->
                    val done = state.habitLogs.any { it.habitId == habit.id && it.date == state.today && it.status == "completed" }
                    ChromiumTaskRow(habit.name, done, { viewModel.toggleHabit(habit, done) }, habit.category)
                }
            }
        }
    }
}

@Composable
private fun MoneyScreen(state: LifeOsUiState) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val month = state.today.take(7)
    val monthTx = state.transactions.filter { it.date.startsWith(month) }
    val spent = monthTx.filter { it.type == "expense" }.sumOf { it.amountMinor }
    val income = monthTx.filter { it.type == "income" }.sumOf { it.amountMinor }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            ChromiumCard {
                Text("This month", color = colors.textMuted)
                Text(Money.format(spent, currency), color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Income ${Money.format(income, currency)}", color = colors.success)
            }
        }
        if (state.savings.isNotEmpty()) {
            item { Text("Savings", color = colors.textPrimary, fontWeight = FontWeight.SemiBold) }
            items(state.savings, key = { it.id }) { goal ->
                ChromiumCard {
                    Text(goal.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text("${Money.format(goal.currentSavedMinor, currency)} of ${Money.format(goal.targetAmountMinor, currency)}", color = colors.textSecondary)
                }
            }
        }
        if (state.transactions.isEmpty()) item { ChromiumEmptyState("No transactions yet", "Tap + to add an expense or income.") }
        items(state.transactions, key = { it.id }) { tx ->
            ChromiumCard {
                Text(tx.description, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${tx.type} · ${tx.category} · ${tx.date}", color = colors.textMuted, fontSize = 12.sp)
                Text(Money.format(if (tx.type == "expense") -tx.amountMinor else tx.amountMinor, currency), color = if (tx.type == "expense") colors.danger else colors.success)
            }
        }
    }
}

@Composable
private fun JarvisScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var draft by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Local answers only until cloud JARVIS is connected.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
        ChromiumButton("New conversation", { viewModel.newJarvisConversation() }, Modifier.fillMaxWidth(), filled = false)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.jarvis, key = { it.id }) { ChromiumChatBubble(it.content, it.role == "user") }
        }
        ChromiumTextField(draft, { draft = it }, "Ask about spending, tasks, habits, goals, work, or focus")
        Spacer(Modifier.height(8.dp))
        ChromiumButton("Send", {
            viewModel.sendJarvis(draft)
            draft = ""
        }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun PlannerScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val todayTasks = state.tasks.filter { it.date == state.today }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        if (todayTasks.isEmpty()) item { ChromiumEmptyState("No tasks today", "Tap + to add a task.") }
        items(todayTasks, key = { it.id }) { task: TaskEntity ->
            ChromiumTaskRow(task.title, task.status == "done", { viewModel.toggleTask(task) }, "${task.category} · ${task.priority}")
        }
        val later = state.tasks.filter { it.date != state.today }
        if (later.isNotEmpty()) {
            item { Text("Other days", color = LocalChromium.current.textMuted, modifier = Modifier.padding(top = 8.dp)) }
            items(later, key = { "later-${it.id}" }) { task ->
                ChromiumTaskRow(task.title, task.status == "done", { viewModel.toggleTask(task) }, task.date)
            }
        }
    }
}

@Composable
private fun HabitsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.habits.isEmpty()) item { ChromiumEmptyState("No habits yet", "Tap + to add a habit.") }
        items(state.habits, key = { it.id }) { habit ->
            val done = state.habitLogs.any { it.habitId == habit.id && it.date == state.today && it.status == "completed" }
            ChromiumTaskRow(habit.name, done, { viewModel.toggleHabit(habit, done) }, habit.frequency)
        }
    }
}

@Composable
private fun JournalScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var note by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumTextField(note, { note = it }, "Quick note", singleLine = false)
        ChromiumButton("Save note", { viewModel.addJournal(note); note = "" }, Modifier.fillMaxWidth())
        state.journal.forEach { entry ->
            ChromiumCard {
                Text(entry.date, color = LocalChromium.current.textMuted, fontSize = 12.sp)
                Text(entry.content, color = LocalChromium.current.textPrimary)
            }
        }
    }
}

@Composable
private fun SearchScreen(viewModel: LifeOsViewModel) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumSearchBar(query, { query = it })
        ChromiumButton("Search", {
            scope.launch {
                val snap = viewModel.search(query)
                val q = query.trim().lowercase()
                results = buildList {
                    snap.tasks.filter { it.title.lowercase().contains(q) }.forEach { add("Task · ${it.title}") }
                    snap.transactions.filter { it.description.lowercase().contains(q) || it.category.lowercase().contains(q) }.forEach { add("Money · ${it.description}") }
                    snap.habits.filter { it.name.lowercase().contains(q) }.forEach { add("Habit · ${it.name}") }
                    snap.journal.filter { it.content.lowercase().contains(q) }.forEach { add("Journal · ${it.content.take(80)}") }
                    snap.goals.filter { it.title.lowercase().contains(q) }.forEach { add("Goal · ${it.title}") }
                    snap.subjects.filter { it.name.lowercase().contains(q) }.forEach { add("Subject · ${it.name}") }
                    snap.projects.filter { it.title.lowercase().contains(q) }.forEach { add("Project · ${it.title}") }
                    snap.coding.filter { it.title.lowercase().contains(q) }.forEach { add("Coding · ${it.title}") }
                    DrawerItems.filter { it.label.lowercase().contains(q) }.forEach { add("Feature · ${it.label}") }
                }
            }
        }, Modifier.fillMaxWidth())
        if (query.isNotBlank() && results.isEmpty()) ChromiumEmptyState("No matches", "Try a task, expense, habit, or journal word.")
        results.forEach { Text(it, color = LocalChromium.current.textPrimary, modifier = Modifier.padding(vertical = 6.dp)) }
    }
}

@Composable
private fun WorkScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val today = state.workDays.find { it.id == state.today }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumCard {
            Text("Today", color = LocalChromium.current.textMuted)
            Text(today?.status ?: "Not marked", color = LocalChromium.current.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Present", { viewModel.markWork("present") }, Modifier.weight(1f))
            ChromiumButton("Half", { viewModel.markWork("half") }, Modifier.weight(1f), filled = false)
            ChromiumButton("Leave", { viewModel.markWork("leave") }, Modifier.weight(1f), filled = false)
        }
        state.workDays.take(14).forEach { day ->
            ChromiumCard {
                Text(day.id, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${day.status} · ${day.units} day", color = LocalChromium.current.textSecondary)
            }
        }
        Text("GPS attendance and place prompts from the current app are not reconnected yet.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
    }
}

@Composable
private fun FocusScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val timer = state.timer
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer?.status) {
        while (timer?.status == "running") {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val elapsed = elapsedMs(timer, now)
    val minutes = (elapsed / 60000).toInt()
    val seconds = ((elapsed / 1000) % 60).toInt()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ChromiumCard {
            Text("Focus timer", color = LocalChromium.current.textMuted)
            Text("%02d:%02d".format(minutes, seconds), color = LocalChromium.current.textPrimary, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text(timer?.status ?: "idle", color = LocalChromium.current.accent)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Start", { viewModel.startFocus() }, Modifier.weight(1f))
            ChromiumButton("Pause", { viewModel.pauseFocus() }, Modifier.weight(1f), filled = false)
            ChromiumButton("Stop", { viewModel.stopFocus() }, Modifier.weight(1f), filled = false)
        }
        Text("Lock-screen timer controls from the current Android service are not reconnected yet.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
    }
}

private fun elapsedMs(timer: ActiveTimerEntity?, now: Long): Long {
    if (timer == null) return 0
    val running = if (timer.status == "running" && timer.startedAtMs != null) now - timer.startedAtMs else 0L
    return timer.pausedAccumulatedMs + running
}

@Composable
private fun LearningScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var name by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            ChromiumTextField(name, { name = it }, "New subject")
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add subject", { viewModel.addSubject(name); name = "" }, Modifier.fillMaxWidth())
        }
        if (state.subjects.isEmpty()) item { ChromiumEmptyState("No subjects yet", "Add a subject or import a LIFE OS backup.") }
        items(state.subjects, key = { it.id }) { subject ->
            ChromiumCard {
                Text(subject.name, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                val nodes = state.nodes.filter { it.subjectId == subject.id }
                Text("${nodes.size} topics", color = LocalChromium.current.textMuted, fontSize = 12.sp)
                nodes.take(6).forEach { Text(it.title, color = LocalChromium.current.textSecondary) }
            }
        }
    }
}

@Composable
private fun GoalsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var title by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(title, { title = it }, "New goal")
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add goal", { viewModel.addGoal(title); title = "" }, Modifier.fillMaxWidth())
        }
        if (state.goals.isEmpty()) item { ChromiumEmptyState("No goals yet", "Add a goal or import a backup.") }
        items(state.goals, key = { it.id }) { goal ->
            ChromiumCard {
                Text(goal.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${goal.horizon} · ${goal.progressPercent}%", color = LocalChromium.current.textSecondary)
            }
        }
    }
}

@Composable
private fun ProjectsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var title by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(title, { title = it }, "New project")
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add project", { viewModel.addProject(title); title = "" }, Modifier.fillMaxWidth())
        }
        items(state.projects, key = { it.id }) { project ->
            ChromiumCard {
                Text(project.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(project.stage, color = LocalChromium.current.textSecondary)
            }
        }
    }
}

@Composable
private fun CodingScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var title by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            ChromiumTextField(title, { title = it }, "New coding item")
            Spacer(Modifier.height(8.dp))
            ChromiumButton("Add item", { viewModel.addCoding(title); title = "" }, Modifier.fillMaxWidth())
        }
        items(state.coding, key = { it.id }) { item ->
            ChromiumCard {
                Text(item.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${item.kind} · ${item.progressPercent}%", color = LocalChromium.current.textSecondary)
            }
        }
    }
}

@Composable
private fun SyncScreen(state: LifeOsUiState) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumCard {
            Text("Cloud sync", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("Supabase owner login and cloud sync are not connected in this V3 build.", color = LocalChromium.current.textSecondary)
            Text("${state.outboxCount} local changes are queued for a later sync.", color = LocalChromium.current.accent)
        }
        ChromiumCard {
            Text("What is ready", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("Local writes are saved in Room and also recorded in a sync outbox. The current LifeOS cloud project is unchanged.", color = LocalChromium.current.textSecondary)
        }
    }
}

@Composable
private fun SettingsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backup by remember { mutableStateOf("") }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (raw.isNotBlank()) viewModel.importBackup(raw)
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val json = viewModel.exportBackup()
            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Appearance", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEach { (id, label) ->
                ChromiumButton(label, { viewModel.setAppearance(theme = id) }, Modifier.weight(1f), filled = state.prefs?.theme == id)
            }
        }
        LifeOsThemes.all.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { theme ->
                    ChromiumButton(
                        theme.label,
                        { viewModel.setAppearance(style = theme.id) },
                        Modifier.weight(1f),
                        filled = state.prefs?.visualStyle == theme.id,
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        ChromiumCard {
            Text("Bring data from the current LIFE OS app", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("Export a JSON backup from the current app, then import that file here. V3 cannot read the old app private storage because it installs beside it.", color = LocalChromium.current.textSecondary)
        }
        ChromiumButton("Import backup file", { importPicker.launch("application/json") }, Modifier.fillMaxWidth())
        ChromiumTextField(backup, { backup = it }, "Or paste backup JSON", singleLine = false)
        ChromiumButton("Import pasted backup", { viewModel.importBackup(backup) }, Modifier.fillMaxWidth(), filled = false)
        ChromiumButton("Export V3 backup", { exportPicker.launch("life-os-v3-backup.json") }, Modifier.fillMaxWidth(), filled = false)
        state.importMessage?.let { Text(it, color = LocalChromium.current.accent) }
        Text("Package ${context.packageName} is a side-by-side V3 development build. The current LIFE OS app is unchanged.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
    }
}
