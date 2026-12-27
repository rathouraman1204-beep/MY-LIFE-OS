package life.os.mobile.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.Money
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumChip
import life.os.mobile.core.designsystem.ChromiumKpi
import life.os.mobile.core.designsystem.ChromiumPageHeader
import life.os.mobile.core.designsystem.ChromiumChatBubble
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumProgressIndicator
import life.os.mobile.core.designsystem.ChromiumSearchBar
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.ChromiumTaskRow
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium
import life.os.mobile.core.navigation.DrawerItems
import life.os.mobile.core.navigation.Routes

private val TodayCards = listOf("briefing", "tasks", "money", "salary", "savings", "habits", "study", "focus", "schedule", "goals")

@Composable
fun TodayScreen(state: LifeOsUiState, viewModel: LifeOsViewModel, go: (String) -> Unit) {
    val colors = LocalChromium.current
    val prefs = state.prefs ?: return
    val hidden = state.device.hiddenTodayCards
    val todayTasks = state.tasks.filter { it.date == state.today }
    val spent = state.transactions.filter { it.date == state.today && it.type == "expense" }.sumOf { it.amountMinor }
    val doneHabits = state.habitLogs.count { it.date == state.today && it.status == "completed" }
    val studyMinutes = state.studySessions.filter { it.startedAt.startsWith(state.today) }.sumOf { it.durationMinutes }
    val upcoming = state.tasks.filter { it.date == state.today && !it.startTime.isNullOrBlank() }.sortedBy { it.startTime }
    val balances = FinanceMath.accountBalances(state.accounts, state.transactions)
    val available = balances.sumOf { it.balanceMinor }
    val monthFlow = FinanceMath.monthlyCashFlow(state.transactions, state.today.take(7))
    val budgets = FinanceMath.budgetStatuses(state.budgets, state.transactions, state.today.take(7), state.today)
    val budgetLeft = budgets.sumOf { it.remainingMinor }
    val emiDue = state.loans.filter { loan ->
        val analysis = FinanceMath.analyzeLoan(loan)
        val due = life.os.mobile.core.common.CalendarEvents.salaryDate(java.time.YearMonth.parse(state.today.take(7)), loan.paymentDay).toString()
        !analysis.paidOff && due == state.today
    }
    val rule = life.os.mobile.core.common.WorkPay.parse(state.workSettings?.payRuleJson)
    val salaryToday = life.os.mobile.core.common.ReminderDigest.forDate(
        state.today, state.tasks, state.loans, state.savings, state.transactions, rule?.paymentDay, rule?.rateMinor,
    ).filter { it.kind == "salary" || it.kind == "emi" || it.kind == "savings" }
    val weekSpend = (6 downTo 0).map { offset ->
        val day = life.os.mobile.core.common.PlannerMath.addDays(state.today, -offset.toLong())
        day.takeLast(2) to state.transactions.filter { it.date == day && it.type == "expense" }.sumOf { it.amountMinor }
    }
    var editingDashboard by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Text("${LifeOsTime.greeting(prefs.timezone)}, ${prefs.profileName}.", color = colors.textPrimary, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
            Text(LifeOsTime.clock(prefs.timezone), color = colors.textSecondary, fontSize = 15.sp)
        }
        item {
            ChromiumButton(if (editingDashboard) "Done arranging" else "Arrange dashboard", { editingDashboard = !editingDashboard }, Modifier.fillMaxWidth(), filled = false)
        }
        if (editingDashboard) item {
            TodayCards.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    row.forEach { card ->
                        ChromiumChip(card.replaceFirstChar { it.uppercase() }, card !in hidden, { viewModel.toggleTodayCard(card) }, Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if ("briefing" !in hidden) item {
            ChromiumCard { Text("JARVIS daily briefing", color = colors.accent, fontWeight = FontWeight.Bold); Text(viewModel.localBriefing(), color = colors.textSecondary) }
        }
        if ("tasks" !in hidden) item {
            ChromiumCard {
                Text("Today's priorities", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (todayTasks.isEmpty()) Text("No tasks yet. Tap + to add one.", color = colors.textMuted)
                todayTasks.forEach { ChromiumTaskRow(it.title, it.status == "done", { viewModel.toggleTask(it) }, it.category) }
            }
        }
        if ("money" !in hidden) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Available", Money.format(available, prefs.currency), "All accounts", Modifier.weight(1f))
                ChromiumKpi("Spent today", Money.format(spent, prefs.currency), "Month ${Money.format(monthFlow.expenseMinor, prefs.currency)}", Modifier.weight(1f))
            }
        }
        if ("money" !in hidden) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChromiumKpi("Month income", Money.format(monthFlow.incomeMinor, prefs.currency), "Surplus ${Money.format(monthFlow.surplusMinor, prefs.currency)}", Modifier.weight(1f))
                ChromiumKpi("Budget left", if (budgets.isEmpty()) "No budget" else Money.format(budgetLeft, prefs.currency), "${budgets.size} limits", Modifier.weight(1f))
            }
        }
        if ("money" !in hidden) item {
            ChromiumCard {
                Text("Last 7 days spending", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                life.os.mobile.core.designsystem.ChromiumBarChart(weekSpend)
            }
        }
        if ("salary" !in hidden) item {
            ChromiumCard(onClick = { go(Routes.Work) }) {
                Text("Salary and dues", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                if (salaryToday.isEmpty()) Text("No salary, EMI, or savings deadline today.", color = colors.textMuted, fontSize = 13.sp)
                salaryToday.forEach { Text("${it.title} · ${it.detail}", color = colors.textSecondary, fontSize = 15.sp) }
            }
        }
        if ("savings" !in hidden) item {
            ChromiumCard(onClick = { go(Routes.Savings) }) {
                Text("Savings", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                if (state.savings.isEmpty()) Text("No savings goals yet.", color = colors.textMuted, fontSize = 13.sp)
                state.savings.take(3).forEach { goal ->
                    Text("${goal.name} · ${FinanceMath.savingsProgress(goal)}%", color = colors.textSecondary, fontSize = 15.sp)
                }
            }
        }
        if ("money" !in hidden && emiDue.isNotEmpty()) item {
            ChromiumCard(onClick = { go(Routes.Emi) }) {
                Text("EMI due today", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                emiDue.forEach { Text("${it.name} · ${Money.format(it.emiMinor, prefs.currency)}", color = colors.warning, fontSize = 15.sp) }
            }
        }
        if ("habits" !in hidden) item {
            ChromiumKpi("Habits", "$doneHabits / ${state.habits.size}", "Completed today")
        }
        if ("study" !in hidden) item {
            ChromiumCard(onClick = { go(Routes.Focus) }) {
                Text("Study today", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("$studyMinutes / ${prefs.dailyStudyTargetMinutes} min", color = colors.textSecondary)
                ChromiumProgressIndicator(if (prefs.dailyStudyTargetMinutes == 0) 0f else studyMinutes / prefs.dailyStudyTargetMinutes.toFloat())
            }
        }
        if ("focus" !in hidden) item {
            ChromiumCard(onClick = { go(Routes.Focus) }) {
                Text("Focus", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                ChromiumStatusIndicator(state.timer?.status ?: "idle", if (state.timer?.status == "running") "ok" else "info")
            }
        }
        if ("schedule" !in hidden) item {
            ChromiumCard(onClick = { go(Routes.Planner) }) {
                Text("Upcoming schedule", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (upcoming.isEmpty()) Text("No timed blocks today.", color = colors.textMuted)
                upcoming.forEach { Text("${it.startTime}–${it.endTime ?: "?"} · ${it.title}${if (it.crossesMidnight) " (+1d)" else ""}", color = colors.textSecondary) }
            }
        }
        if ("goals" !in hidden) item {
            ChromiumCard(onClick = { go(Routes.Goals) }) {
                Text("Goals", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                if (state.goals.isEmpty()) Text("No active goals.", color = colors.textMuted)
                state.goals.take(4).forEach { Text("${it.title} · ${it.progressPercent}%", color = colors.textSecondary) }
            }
        }
        if ("habits" !in hidden) item {
            ChromiumCard {
                Text("Habits", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                state.habits.forEach { habit ->
                    val done = state.habitLogs.any { it.habitId == habit.id && it.date == state.today && it.status == "completed" }
                    ChromiumTaskRow(habit.name, done, { viewModel.toggleHabit(habit, done) }, habit.category)
                }
            }
        }
    }
}

@Composable
fun JarvisScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var draft by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ChromiumPageHeader("JARVIS", "Local answers from this phone. Cloud chat is not connected.")
        ChromiumButton("New conversation", { viewModel.newJarvisConversation() }, Modifier.fillMaxWidth(), filled = false)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.jarvis, key = { it.id }) { ChromiumChatBubble(it.content, it.role == "user") }
        }
        ChromiumTextField(draft, { draft = it }, "Ask about spending, tasks, habits, goals, work, or focus")
        Spacer(Modifier.height(8.dp))
        ChromiumButton("Send", { viewModel.sendJarvis(draft); draft = "" }, Modifier.fillMaxWidth())
    }
}

private data class SearchHit(val category: String, val title: String, val route: String)

@Composable
fun SearchScreen(state: LifeOsUiState, viewModel: LifeOsViewModel, go: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) {
        delay(280)
        if (query.isBlank()) {
            results = emptyList()
            return@LaunchedEffect
        }
        val snap = viewModel.search(query)
        val q = query.trim().lowercase()
        results = buildList {
            snap.tasks.filter { it.title.lowercase().contains(q) }.forEach { add(SearchHit("Task", it.title, Routes.Planner)) }
            snap.transactions.filter { it.description.lowercase().contains(q) || it.category.lowercase().contains(q) }.forEach { add(SearchHit("Money", it.description, Routes.Transactions)) }
            snap.habits.filter { it.name.lowercase().contains(q) }.forEach { add(SearchHit("Habit", it.name, Routes.Habits)) }
            snap.journal.filter { it.content.lowercase().contains(q) }.forEach { add(SearchHit("Journal", it.content.take(80), Routes.Journal)) }
            snap.goals.filter { it.title.lowercase().contains(q) }.forEach { add(SearchHit("Goal", it.title, Routes.Goals)) }
            snap.subjects.filter { it.name.lowercase().contains(q) }.forEach { add(SearchHit("Subject", it.name, Routes.Learning)) }
            snap.projects.filter { it.title.lowercase().contains(q) }.forEach { add(SearchHit("Project", it.title, Routes.Projects)) }
            snap.coding.filter { it.title.lowercase().contains(q) }.forEach { add(SearchHit("Coding", it.title, Routes.Coding)) }
            snap.accounts.filter { it.name.lowercase().contains(q) }.forEach { add(SearchHit("Account", it.name, Routes.Accounts)) }
            state.loans.filter { it.name.lowercase().contains(q) || it.lender.orEmpty().lowercase().contains(q) }.forEach { add(SearchHit("EMI", it.name, Routes.Emi)) }
            state.savings.filter { it.name.lowercase().contains(q) }.forEach { add(SearchHit("Savings", it.name, Routes.Savings)) }
            DrawerItems.filter { it.label.lowercase().contains(q) }.forEach { add(SearchHit("Feature", it.label, it.route)) }
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChromiumSearchBar(query, { query = it })
        if (query.isBlank()) {
            Text("Recent searches", color = LocalChromium.current.textMuted)
            state.recentSearches.forEach { recent ->
                ChromiumCard(onClick = { query = recent.query }) { Text(recent.query, color = LocalChromium.current.textPrimary) }
            }
        }
        if (query.isNotBlank() && results.isEmpty()) ChromiumEmptyState("No matches", "Try a task, expense, habit, or journal word.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { hit ->
                ChromiumCard(onClick = { go(hit.route) }) {
                    Text(hit.category, color = LocalChromium.current.textMuted, fontSize = 12.sp)
                    Text(hit.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun MoneyHubScreen(state: LifeOsUiState, go: (String) -> Unit) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val month = state.today.take(7)
    val flow = FinanceMath.monthlyCashFlow(state.transactions, month)
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { ChromiumPageHeader("Money", "This month’s cash flow from the local ledger.") }
        item {
            ChromiumCard {
                Text("Spent this month", color = colors.textMuted)
                Text(Money.format(flow.expenseMinor, currency), color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Income ${Money.format(flow.incomeMinor, currency)} · Surplus ${Money.format(flow.surplusMinor, currency)}", color = colors.success)
            }
        }
        item {
            listOf(
                "Transactions" to Routes.Transactions,
                "Accounts" to Routes.Accounts,
                "Budgets" to Routes.Budgets,
                "EMI & Debt" to Routes.Emi,
                "Savings" to Routes.Savings,
                "Analytics" to Routes.Analytics,
                "What-if" to Routes.Simulator,
                "Salary & work" to Routes.Work,
            ).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    row.forEach { (label, route) ->
                        ChromiumCard(Modifier.weight(1f), onClick = { go(route) }) {
                            Text(label, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text("View details", color = colors.textMuted, fontSize = 12.sp)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (state.transactions.isEmpty()) item { ChromiumEmptyState("No transactions yet", "Tap + to add an expense or income.") }
        items(state.transactions.take(8), key = { it.id }) { tx ->
            ChromiumCard(onClick = { go(Routes.Transactions) }) {
                Text(tx.description, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${tx.type} · ${tx.category} · ${tx.date}", color = colors.textMuted, fontSize = 12.sp)
                Text(Money.format(if (tx.type == "expense") -tx.amountMinor else tx.amountMinor, currency), color = if (tx.type == "expense") colors.danger else colors.success)
            }
        }
    }
}
