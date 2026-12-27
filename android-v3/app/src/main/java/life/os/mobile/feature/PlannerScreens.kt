package life.os.mobile.feature

import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.FinanceMath
import life.os.mobile.core.common.HabitMath
import life.os.mobile.core.common.Money
import life.os.mobile.core.common.PlannerMath
import life.os.mobile.core.common.TimeSpan
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumDialog
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumStatusIndicator
import life.os.mobile.core.designsystem.ChromiumTaskRow
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun PlannerScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    var selected by remember { mutableStateOf(state.today) }
    var title by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("") }
    var end by remember { mutableStateOf("") }
    var recurrence by remember { mutableStateOf("none") }
    var category by remember { mutableStateOf("Personal") }
    var priority by remember { mutableStateOf("medium") }
    var notes by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    val dayTasks = state.tasks.filter { it.date == selected }
    val windowStart = PlannerMath.addDays(selected, -1)
    val windowEnd = PlannerMath.addDays(selected, 1)
    val conflicts = PlannerMath.detectConflicts(
        state.tasks.filter { it.date in windowStart..windowEnd }.map {
            TimeSpan(it.id, it.date, it.startTime, it.endTime, it.crossesMidnight)
        },
    )
    val conflictIds = conflicts.flatMap { listOf(it.first, it.second) }.toSet()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Planner", "Tasks and timed blocks, including overnight shifts.", "Add") { adding = true } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChromiumButton("Prev", { selected = PlannerMath.addDays(selected, -1) }, Modifier.weight(1f), filled = false)
                ChromiumButton(selected, { selected = state.today }, Modifier.weight(1f))
                ChromiumButton("Next", { selected = PlannerMath.addDays(selected, 1) }, Modifier.weight(1f), filled = false)
            }
        }
        if (conflicts.isNotEmpty()) item {
            ChromiumStatusIndicator("${conflicts.size} overlapping block pair(s), including overnight shifts", "warn")
        }
        if (dayTasks.isEmpty()) item { ChromiumEmptyState("No tasks on this day", "Add a task or a timed block. Overnight 22:30 → 06:00 is stored as crossing midnight.", "Add") { adding = true } }
        items(dayTasks, key = { it.id }) { task ->
            ChromiumCard(onClick = { editing = task }) {
                ChromiumTaskRow(task.title, task.status == "done", { viewModel.toggleTask(task) }, listOfNotNull(task.startTime, task.endTime, if (task.crossesMidnight) "+1d" else null, task.recurrence).joinToString(" · "))
                if (task.id in conflictIds) Text("Overlaps another block", color = colors.warning, fontSize = 12.sp)
            }
        }
    }
    if (adding) {
        ChromiumDialog("Add block", onDismiss = { adding = false }) {
            ChromiumTextField(title, { title = it }, "Task or block title")
            ChromiumTextField(category, { category = it }, "Category")
            ChromiumTextField(notes, { notes = it }, "Notes", singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("low", "medium", "high").forEach { ChromiumButton(it, { priority = it }, Modifier.weight(1f), filled = priority == it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChromiumTextField(start, { start = it }, "Start HH:mm", Modifier.weight(1f))
                ChromiumTextField(end, { end = it }, "End HH:mm", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("none", "daily", "weekly").forEach { ChromiumButton(it, { recurrence = it }, Modifier.weight(1f), filled = recurrence == it) }
            }
            formError?.let { Text(it, color = colors.danger, fontSize = 13.sp) }
            ChromiumButton("Save", {
                val rules = life.os.mobile.core.common.InputRules
                formError = when {
                    !rules.required(title) -> "Enter a title."
                    !rules.clock(start) || !rules.clock(end) -> "Use HH:mm for start and end."
                    else -> null
                }
                if (formError == null) {
                    viewModel.addTask(title, selected, start.ifBlank { null }, end.ifBlank { null }, recurrence, category, priority, notes.ifBlank { null })
                    title = ""; start = ""; end = ""; notes = ""; adding = false
                }
            }, Modifier.fillMaxWidth())
        }
    }
    editing?.let { task ->
        var editTitle by remember(task.id) { mutableStateOf(task.title) }
        var editStart by remember(task.id) { mutableStateOf(task.startTime.orEmpty()) }
        var editEnd by remember(task.id) { mutableStateOf(task.endTime.orEmpty()) }
        ChromiumDialog("Edit task", onDismiss = { editing = null }) {
            ChromiumTextField(editTitle, { editTitle = it }, "Title")
            ChromiumTextField(editStart, { editStart = it }, "Start HH:mm")
            ChromiumTextField(editEnd, { editEnd = it }, "End HH:mm")
            ChromiumButton("Save", {
                val crosses = editStart.isNotBlank() && editEnd.isNotBlank() && PlannerMath.timeToMinutes(editEnd) <= PlannerMath.timeToMinutes(editStart)
                viewModel.saveTask(task.copy(title = editTitle, startTime = editStart.ifBlank { null }, endTime = editEnd.ifBlank { null }, crossesMidnight = crosses))
                editing = null
            }, Modifier.fillMaxWidth())
            ChromiumButton("Delete", { viewModel.deleteTask(task.id); editing = null }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
fun CalendarScreen(state: LifeOsUiState, viewModel: LifeOsViewModel, go: (String) -> Unit) {
    val colors = LocalChromium.current
    var mode by remember { mutableStateOf("month") }
    var month by remember { mutableStateOf(YearMonth.parse(state.today.take(7))) }
    var selected by remember { mutableStateOf(state.today) }
    val rule = life.os.mobile.core.common.WorkPay.parse(state.workSettings?.payRuleJson)
    val marked = life.os.mobile.core.common.CalendarEvents.datesWithEvents(
        month, state.tasks, state.loans, state.savings, state.goals, state.transactions, rule?.paymentDay, rule?.rateMinor, state.projects,
    )
    val events = life.os.mobile.core.common.CalendarEvents.eventsOn(
        selected, state.tasks, state.loans, state.savings, state.goals, state.transactions, rule?.paymentDay, rule?.rateMinor, state.projects,
    )
    val first = month.atDay(1)
    val blanks = (first.dayOfWeek.value + 6) % 7
    val days = month.lengthOfMonth()
    val weekStart = java.time.LocalDate.parse(selected).minusDays(((java.time.LocalDate.parse(selected).dayOfWeek.value + 6) % 7).toLong())
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Calendar", "Month, week, and day views with salary, EMI, savings, and tasks.") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("month", "week", "day").forEach { value ->
                    ChromiumButton(value.replaceFirstChar { it.uppercase() }, { mode = value }, Modifier.weight(1f), filled = mode == value)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChromiumButton("Prev", {
                    if (mode == "month") {
                        month = month.minusMonths(1)
                        selected = month.atDay(1).toString()
                    } else {
                        selected = PlannerMath.addDays(selected, if (mode == "week") -7 else -1)
                        month = YearMonth.parse(selected.take(7))
                    }
                }, Modifier.weight(1f), filled = false)
                ChromiumButton(if (mode == "month") month.toString() else selected, {
                    selected = state.today
                    month = YearMonth.parse(state.today.take(7))
                }, Modifier.weight(1f))
                ChromiumButton("Next", {
                    if (mode == "month") {
                        month = month.plusMonths(1)
                        selected = month.atDay(1).toString()
                    } else {
                        selected = PlannerMath.addDays(selected, if (mode == "week") 7 else 1)
                        month = YearMonth.parse(selected.take(7))
                    }
                }, Modifier.weight(1f), filled = false)
            }
        }
        if (mode == "month") {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                        Text(it, color = colors.textMuted, fontSize = 12.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
            items((0 until blanks + days).chunked(7)) { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    week.forEach { index ->
                        val dayNum = index - blanks + 1
                        if (dayNum in 1..days) {
                            val iso = month.atDay(dayNum).toString()
                            Column(
                                Modifier.weight(1f).clickable {
                                    selected = iso
                                    mode = "day"
                                }.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("$dayNum", color = if (iso == selected || iso == state.today) colors.accent else colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text(if (iso in marked) "•" else " ", color = colors.accent, fontSize = 14.sp)
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (mode == "week") {
            items((0..6).toList()) { offset ->
                val iso = weekStart.plusDays(offset.toLong()).toString()
                val dayEvents = life.os.mobile.core.common.CalendarEvents.eventsOn(
                    iso, state.tasks, state.loans, state.savings, state.goals, state.transactions, rule?.paymentDay, rule?.rateMinor, state.projects,
                )
                ChromiumCard(onClick = { selected = iso; mode = "day" }) {
                    Text(iso, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    if (dayEvents.isEmpty()) Text("No events", color = colors.textMuted, fontSize = 13.sp)
                    dayEvents.take(3).forEach { Text(it.title, color = colors.textSecondary, fontSize = 13.sp) }
                }
            }
        }
        item {
            ChromiumCard {
                Text(selected, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                if (events.isEmpty()) Text("No events on this date.", color = colors.textMuted, fontSize = 14.sp)
                events.forEach { event ->
                    val route = when (event.kind) {
                        "task" -> life.os.mobile.core.navigation.Routes.Planner
                        "emi" -> life.os.mobile.core.navigation.Routes.Emi
                        "salary" -> life.os.mobile.core.navigation.Routes.Work
                        "savings" -> life.os.mobile.core.navigation.Routes.Savings
                        "goal" -> life.os.mobile.core.navigation.Routes.Goals
                        "project" -> life.os.mobile.core.navigation.Routes.Projects
                        else -> life.os.mobile.core.navigation.Routes.Transactions
                    }
                    ChromiumCard(onClick = { go(route) }) {
                        Text(event.title, color = colors.textPrimary, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                        Text(event.detail, color = colors.textSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun ReviewScreen(state: LifeOsUiState, weekly: Boolean) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val (start, end) = if (weekly) PlannerMath.weekBounds(state.today) else state.today.take(7) + "-01" to state.today
    val tasks = state.tasks.filter { it.date in start..end }
    val spent = state.transactions.filter { it.type == "expense" && it.date in start..end }.sumOf { it.amountMinor }
    val income = state.transactions.filter { it.type == "income" && it.date in start..end && it.incomeStatus != "expected" }.sumOf { it.amountMinor }
    val study = state.studySessions.filter { it.startedAt.take(10) in start..end }.sumOf { it.durationMinutes }
    val habits = state.habitLogs.count { it.date in start..end && it.status == "completed" }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader(if (weekly) "Weekly review" else "Monthly review", if (weekly) "Week $start to $end" else "Month ${state.today.take(7)}") }
        item {
            ChromiumCard {
                Text("Computed from local records. Nothing is invented.", color = colors.textMuted, fontSize = 12.sp)
            }
        }
        item { ChromiumCard { Text("Tasks", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("${tasks.count { it.status == "done" }} done · ${tasks.count { it.status != "done" }} open", color = colors.textSecondary) } }
        item { ChromiumCard { Text("Money", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("Income ${Money.format(income, currency)} · Spent ${Money.format(spent, currency)}", color = colors.textSecondary) } }
        item {
            val saved = state.contributions.filter { it.date in start..end && it.amountMinor > 0 }.sumOf { it.amountMinor }
            val emiPaid = state.loanPayments.count { it.paymentDate in start..end }
            ChromiumCard {
                Text("Savings and EMI", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("Contributed ${Money.format(saved, currency)} · $emiPaid EMI payment(s)", color = colors.textSecondary)
            }
        }
        item { ChromiumCard { Text("Study", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("$study minutes logged", color = colors.textSecondary) } }
        item { ChromiumCard { Text("Habits", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("$habits completions", color = colors.textSecondary) } }
    }
}

@Composable
fun InsightsScreen(state: LifeOsUiState) {
    val colors = LocalChromium.current
    val currency = state.prefs?.currency ?: "INR"
    val flow = FinanceMath.monthlyCashFlow(state.transactions, state.today.take(7))
    val open = state.tasks.count { it.date == state.today && it.status != "done" }
    val study = state.studySessions.filter { it.startedAt.startsWith(state.today) }.sumOf { it.durationMinutes }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Insights", "Rule-based notes from stored records only.") }
        item { ChromiumCard { Text("Today's open tasks", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("$open open tasks on ${state.today}", color = colors.textSecondary); Text("Basis: local planner records", color = colors.textMuted, fontSize = 12.sp) } }
        item { ChromiumCard { Text("Month cash flow", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("Surplus ${Money.format(flow.surplusMinor, currency)}", color = colors.textSecondary); Text("Basis: income minus expenses, transfers excluded", color = colors.textMuted, fontSize = 12.sp) } }
        item { ChromiumCard { Text("Study target", color = colors.textPrimary, fontWeight = FontWeight.SemiBold); Text("$study of ${state.prefs?.dailyStudyTargetMinutes ?: 0} minutes today", color = colors.textSecondary); Text("Basis: study session log", color = colors.textMuted, fontSize = 12.sp) } }
        state.habits.forEach { habit ->
            val stats = HabitMath.compute(habit.id, habit.frequency, habit.targetDaysPerWeek, 0, HabitMath.logsFor(habit.id, state.habitLogs.map { Triple(it.habitId, it.date, it.status) }), state.today)
            item {
                ChromiumCard {
                    Text(habit.name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Streak ${stats.currentStreak} · week ${stats.weeklyCompleted}/${stats.weeklyTarget}", color = colors.textSecondary)
                    Text("Basis: habit logs, rest days preserve streak", color = colors.textMuted, fontSize = 12.sp)
                }
            }
        }
    }
}
