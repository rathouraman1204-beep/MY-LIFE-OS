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

val TodaySections = listOf(
    "focus" to "Focus and work", "tasks" to "Tasks", "habits" to "Habits", "dues" to "Coming up",
    "money" to "Spending and budget", "savings" to "Savings", "goals" to "Goals",
)

@Composable
fun TodayScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    val prefs = state.prefs ?: return
    val hidden = state.device.hiddenTodayCards
    var customizing by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val tasks = sortTasks(state.tasks.filter { it.date == state.today })
    val overdue = state.tasks.count { it.date < state.today && it.date >= PlannerMath.addDays(state.today, -7) && it.status != "done" }
    val balance = remember(state.accounts, state.transactions) { DailyLogic.totalBalance(state.accounts, state.transactions) }
    val flow = remember(state.transactions, state.month) { FinanceMath.monthlyCashFlow(state.transactions, state.month) }
    val budget = DailyLogic.budgetSummary(FinanceMath.budgetStatuses(state.budgets, state.transactions, state.month, state.today))

    ScreenList {
        item {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Caption(LifeOsTime.readableDate(state.today))
                Text("${LifeOsTime.greeting(prefs.timezone)}, ${prefs.profileName}", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            }
        }
        item {
            HeroCard {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = "Open Money") { actions.go(RootTab.Money.route) },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1.3f).semantics(mergeDescendants = true) {}) {
                        Text("Balance", color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall)
                        FitText(state.money(balance), MaterialTheme.typography.headlineLarge, c.onHero)
                    }
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        Text("Spent today", color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall)
                        FitText(state.money(DailyLogic.spentOn(state.transactions, state.today)), MaterialTheme.typography.headlineLarge, c.onHero)
                    }
                }
                HeroButton("Add expense", Icons.Outlined.Add, Modifier.fillMaxWidth()) { actions.add(QuickAdd.Expense) }
            }
        }
        if ("focus" !in hidden) item {
            if (usableWidth() < 300) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusTile(state, vm, Modifier.fillMaxWidth())
                WorkTile(state, vm, Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusTile(state, vm, Modifier.weight(1f).fillMaxHeight())
                WorkTile(state, vm, Modifier.weight(1f).fillMaxHeight())
            }
        }
        if ("tasks" !in hidden) item {
            Column {
                SectionHeader(if (tasks.isEmpty()) "Tasks" else "Tasks · ${tasks.count { it.status == "done" }}/${tasks.size}", "Add task") { actions.add(QuickAdd.Task) }
                ListCard {
                    if (tasks.isEmpty()) ListRow("Nothing planned today", "Add a task to see it here.", Icons.Outlined.CheckCircle, onClick = { actions.add(QuickAdd.Task) })
                    tasks.take(5).forEachIndexed { i, t ->
                        if (i > 0) Hairline()
                        ChromiumTaskRow(t.title, t.status == "done", { vm.toggleTask(t) }, taskMeta(t), { editing = t.id })
                    }
                    if (tasks.size > 5 || overdue > 0) {
                        Hairline()
                        val text = listOfNotNull(
                            if (tasks.size > 5) "${tasks.size - 5} more today" else null,
                            if (overdue > 0) "$overdue overdue this week" else null,
                        ).joinToString(" · ")
                        ListRow(text, onClick = { actions.openPlanner(state.today) }, chevron = true)
                    }
                }
            }
        }
        if ("habits" !in hidden) item {
            Column {
                val done = state.habits.count { state.habitStatus(it.id) == "completed" }
                SectionHeader(if (state.habits.isEmpty()) "Habits" else "Habits · $done/${state.habits.size}", if (state.habits.isEmpty()) null else "See all") { actions.go(Routes.Habits) }
                ListCard {
                    if (state.habits.isEmpty()) ListRow("Start a habit", "Build a streak one day at a time.", Icons.Outlined.LocalFireDepartment, c.warning, { actions.add(QuickAdd.Habit) }, chevron = true)
                    state.habits.forEachIndexed { i, h ->
                        if (i > 0) Hairline()
                        val stats = state.habitStats(h)
                        val isDone = stats.todayStatus == "completed"
                        val meta = when {
                            stats.todayStatus == "skipped" -> "Skipped today"
                            stats.currentStreak > 0 -> "${stats.currentStreak}-day streak"
                            else -> "${stats.weeklyCompleted} of ${stats.weeklyTarget} this week"
                        }
                        ChromiumTaskRow(h.name, isDone, { vm.toggleHabit(h, isDone) }, meta, tint = c.success)
                    }
                }
            }
        }
        if ("dues" !in hidden) {
            val upcoming = (0L..7L).flatMap { d -> state.eventsOn(PlannerMath.addDays(state.today, d), emptyList()) }.filter { e -> e.kind != "emi" || state.loans.find { e.id.startsWith("emi:${it.id}:") }?.let { DailyLogic.nextDue(it, state.loanPayments, state.today) == e.date } == true }
            if (upcoming.isNotEmpty()) item {
                Column {
                    SectionHeader("Coming up", "Calendar") { actions.go(Routes.Calendar) }
                    Rows(upcoming.take(4)) { e ->
                        ListRow(e.title, "${Labels.relative(e.date, state.today)} · ${e.detail}", iconForKind(e.kind), onClick = { actions.go(routeForKind(e.kind)) })
                    }
                }
            }
        }
        if ("money" !in hidden) item {
            Column {
                SectionHeader("Spending", "Insights") { actions.go(Routes.Analytics) }
                ChromiumCard {
                    StatRow("Spent this month" to state.money(flow.expenseMinor), "Income" to state.money(flow.incomeMinor))
                    if (budget != null) {
                        Column(Modifier.clickable { actions.go(Routes.Budgets) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ChromiumProgressIndicator(budget.fraction, color = if (budget.remainingMinor < 0) c.danger else c.accent)
                            Caption(if (budget.remainingMinor < 0) "${state.money(-budget.remainingMinor)} over budget" else "${state.money(budget.remainingMinor)} left of ${state.money(budget.limitMinor)} budget",
                                color = if (budget.remainingMinor < 0) c.danger else null)
                        }
                    }
                    Hairline()
                    FieldLabel("Last 7 days")
                    ChromiumBarChart((6 downTo 0).map { PlannerMath.addDays(state.today, -it.toLong()) }.map { Labels.weekday(it) to DailyLogic.spentOn(state.transactions, it) }) { state.money(it) }
                }
            }
        }
        if ("savings" !in hidden && state.savings.isNotEmpty()) item {
            Column {
                SectionHeader("Savings", "See all") { actions.go(Routes.Savings) }
                ChromiumCard(onClick = { actions.go(Routes.Savings) }) {
                    state.savings.take(3).forEach { g ->
                        val p = FinanceMath.savingsProgress(g)
                        KeyValue(g.name, "${state.money(g.currentSavedMinor)} · ${Labels.percent(p)}")
                        ChromiumProgressIndicator((p / 100).toFloat(), color = c.success)
                    }
                }
            }
        }
        val goals = state.goals.filter { it.status == "active" }
        if ("goals" !in hidden && goals.isNotEmpty()) item {
            Column {
                SectionHeader("Goals", "See all") { actions.go(Routes.Goals) }
                ChromiumCard(onClick = { actions.go(Routes.Goals) }) {
                    goals.take(3).forEach { g ->
                        KeyValue(g.title, "${g.progressPercent}%")
                        ChromiumProgressIndicator(g.progressPercent / 100f)
                    }
                }
            }
        }
        item {
            ListCard {
                ListRow("Ask JARVIS", if (state.device.jarvisPreview) "Preview mode · no AI model connected" else "Disconnected · no AI model connected",
                    Icons.Outlined.AutoAwesome, onClick = { actions.go(Routes.Jarvis) }, chevron = true)
            }
        }
        item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton("Customize Today", { customizing = true }) } }
    }
    state.tasks.find { it.id == editing }?.let { TaskSheet(state, vm, it) { editing = null } }
    if (customizing) AppSheet("Customize Today", { customizing = false }) {
        Body("Choose which sections appear on your home screen.")
        ListCard { TodaySections.forEach { (id, label) -> SwitchRow(label, null, id !in hidden) { vm.toggleTodayCard(id) } } }
        PrimaryButton("Done") { customizing = false }
    }
}

@Composable
private fun Tile(title: String, icon: ImageVector, tint: Color, value: String, detail: String, modifier: Modifier, onOpen: () -> Unit, action: @Composable () -> Unit) {
    ChromiumCard(modifier, onClick = onOpen, padding = 14.dp, spacing = 4.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(icon, tint, 28.dp)
            FieldLabel(title)
        }
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = LocalChromium.current.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Caption(detail, maxLines = 2)
        Spacer(Modifier.weight(1f).heightIn(min = 4.dp))
        action()
    }
}

@Composable
private fun FocusTile(state: LifeOsUiState, vm: LifeOsViewModel, modifier: Modifier) {
    val actions = LocalActions.current
    val status = state.timer?.status ?: "idle"
    val now = rememberNow(status == "running")
    val target = state.prefs?.dailyStudyTargetMinutes ?: 0
    val done = Labels.duration(state.studyMinutes(state.today))
    Tile(
        "Focus", Icons.Outlined.Timer, LocalChromium.current.info,
        if (status == "idle") done else timerDisplay(state.timer, now),
        when (status) {
            "running" -> "In progress"
            "paused" -> "Paused"
            else -> if (target > 0) "of ${Labels.duration(target)} today" else "today"
        },
        modifier, { actions.go(Routes.Focus) },
    ) {
        when (status) {
            "running" -> ChromiumButton("Pause", { vm.pauseFocus() }, Modifier.fillMaxWidth(), filled = false)
            "paused" -> ChromiumButton("Resume", { vm.startFocus() }, Modifier.fillMaxWidth())
            else -> ChromiumButton("Start", { vm.startFocus() }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
private fun WorkTile(state: LifeOsUiState, vm: LifeOsViewModel, modifier: Modifier) {
    val actions = LocalActions.current
    val day = state.workDays.find { it.id == state.today }
    val rule = state.payRule()
    val salary = SalaryLedger.managedRowForMonth(state.transactions, state.month)
    val detail = when {
        salary != null -> "Salary ${state.money(salary.amountMinor)} ${if (salary.incomeStatus == "expected") "expected" else "received"}"
        rule != null -> "Payday ${Labels.shortDate(SalaryLedger.paymentDate(state.today, rule.paymentDay))}"
        else -> "Salary not set up"
    }
    Tile("Work", Icons.Outlined.WorkOutline, LocalChromium.current.warning, workLabel(day), detail, modifier, { actions.go(Routes.Work) }) {
        when {
            day == null -> ChromiumButton("Mark worked", { vm.markWork("worked") }, Modifier.fillMaxWidth(), filled = false)
            rule == null -> ChromiumButton("Set salary", { actions.go(Routes.Work) }, Modifier.fillMaxWidth(), filled = false)
            else -> ChromiumButton("View", { actions.go(Routes.Work) }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}
