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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import life.os.mobile.app.LifeOsUiState
import life.os.mobile.app.LifeOsViewModel
import life.os.mobile.core.common.HabitMath
import life.os.mobile.core.common.PlannerMath
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.designsystem.ChromiumButton
import life.os.mobile.core.designsystem.ChromiumCard
import life.os.mobile.core.designsystem.ChromiumDialog
import life.os.mobile.core.designsystem.ChromiumEmptyState
import life.os.mobile.core.designsystem.ChromiumTaskRow
import life.os.mobile.core.designsystem.ChromiumTextField
import life.os.mobile.core.designsystem.LocalChromium

@Composable
fun HabitsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val colors = LocalChromium.current
    var editingId by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var frequency by remember { mutableStateOf("daily") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Habits", "Streaks, rest days, and a 14-day history.", "Add") { adding = true } }
        if (state.habits.isEmpty()) item { ChromiumEmptyState("No habits yet", "Add a habit to start a streak.", "Add") { adding = true } }
        items(state.habits, key = { it.id }) { habit ->
            val scheduled = habit.scheduledDaysJson.orEmpty().count { it == '"' } / 2
            val stats = HabitMath.compute(habit.id, habit.frequency, habit.targetDaysPerWeek, scheduled, HabitMath.logsFor(habit.id, state.habitLogs.map { Triple(it.habitId, it.date, it.status) }), state.today)
            val done = stats.todayStatus == "completed"
            ChromiumCard {
                ChromiumTaskRow(habit.name, done, { viewModel.toggleHabit(habit, done) }, "Streak ${stats.currentStreak} · ${stats.weeklyCompleted}/${stats.weeklyTarget}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChromiumButton("Skip / rest", { viewModel.skipHabit(habit) }, Modifier.weight(1f), filled = false)
                    ChromiumButton("Edit", { editingId = habit.id; name = habit.name }, Modifier.weight(1f), filled = false)
                    ChromiumButton("Archive", { viewModel.saveHabit(habit.copy(archived = true)) }, Modifier.weight(1f), filled = false)
                    ChromiumButton("Delete", { viewModel.deleteHabit(habit.id) }, Modifier.weight(1f), filled = false)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
                    repeat(14) { offset ->
                        val day = PlannerMath.addDays(state.today, (offset - 13).toLong())
                        val status = state.habitLogs.find { it.habitId == habit.id && it.date == day }?.status
                        Text(if (status == "completed") "●" else if (status == "skipped") "○" else "·", color = if (status == "completed") colors.accent else colors.textMuted)
                    }
                }
            }
        }
        val archived = state.allHabits.filter { it.archived }
        if (archived.isNotEmpty()) {
            item { Text("Archived", color = colors.textMuted) }
            items(archived, key = { "arch-${it.id}" }) { habit ->
                ChromiumCard {
                    Text(habit.name, color = colors.textSecondary)
                    ChromiumButton("Restore", { viewModel.saveHabit(habit.copy(archived = false)) }, Modifier.fillMaxWidth(), filled = false)
                }
            }
        }
    }
    if (adding) {
        ChromiumDialog("Add habit", onDismiss = { adding = false }) {
            ChromiumTextField(name, { name = it }, "Name")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("daily", "weekly").forEach { value ->
                    ChromiumButton(value, { frequency = value }, Modifier.weight(1f), filled = frequency == value)
                }
            }
            ChromiumButton("Save", { viewModel.addHabit(name, frequency); name = ""; adding = false }, Modifier.fillMaxWidth())
        }
    }
    val editing = state.allHabits.find { it.id == editingId }
    if (editing != null) {
        var frequency by remember(editing.id) { mutableStateOf(editing.frequency) }
        ChromiumDialog("Edit habit", onDismiss = { editingId = null }) {
            ChromiumTextField(name, { name = it }, "Name")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("daily", "weekly").forEach { value ->
                    ChromiumButton(value, { frequency = value }, Modifier.weight(1f), filled = frequency == value)
                }
            }
            ChromiumButton("Save", { viewModel.saveHabit(editing.copy(name = name, frequency = frequency)); editingId = null }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun JournalScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var note by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(state.today) }
    var mood by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    val rows = state.journal.filter { query.isBlank() || it.content.contains(query, true) || (it.title?.contains(query, true) == true) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val exportPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(viewModel.journalMarkdown().toByteArray()) }
    }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        life.os.mobile.core.designsystem.ChromiumPageHeader("Journal", "Private notes with mood, tags, and markdown export.")
        ChromiumTextField(query, { query = it }, "Search journal")
        ChromiumTextField(title, { title = it }, "Title")
        ChromiumTextField(date, { date = it }, "Date YYYY-MM-DD")
        ChromiumTextField(note, { note = it }, "Entry", singleLine = false)
        ChromiumTextField(mood, { mood = it }, "Mood")
        ChromiumTextField(tags, { tags = it }, "Tags, comma separated")
        ChromiumButton("Save note", { viewModel.addJournal(note, mood.ifBlank { null }, tags, title, date); note = ""; title = ""; mood = ""; tags = "" }, Modifier.fillMaxWidth())
        ChromiumButton("Export markdown", { exportPicker.launch("life-os-journal.md") }, Modifier.fillMaxWidth(), filled = false)
        rows.forEach { entry ->
            ChromiumCard(onClick = {
                editingId = entry.id
                note = entry.content
                title = entry.title.orEmpty()
                date = entry.date
                mood = entry.mood.orEmpty()
            }) {
                Text(entry.date, color = LocalChromium.current.textMuted, fontSize = 12.sp)
                if (!entry.title.isNullOrBlank()) Text(entry.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                if (!entry.mood.isNullOrBlank()) Text(entry.mood, color = LocalChromium.current.accent, fontSize = 12.sp)
                Text(entry.content, color = LocalChromium.current.textPrimary)
            }
        }
    }
    val editing = state.journal.find { it.id == editingId }
    if (editing != null) {
        ChromiumDialog("Edit entry", onDismiss = { editingId = null }) {
            ChromiumTextField(title, { title = it }, "Title")
            ChromiumTextField(date, { date = it }, "Date YYYY-MM-DD")
            ChromiumTextField(mood, { mood = it }, "Mood")
            ChromiumTextField(note, { note = it }, "Content", singleLine = false)
            ChromiumButton("Save", {
                if (life.os.mobile.core.common.InputRules.isoDate(date)) {
                    viewModel.saveJournal(editing.copy(title = title.ifBlank { null }, date = date, mood = mood.ifBlank { null }, content = note))
                    editingId = null
                }
            }, Modifier.fillMaxWidth())
            ChromiumButton("Delete", { viewModel.deleteJournal(editing.id); editingId = null }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
fun WorkScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    val currency = state.prefs?.currency ?: "INR"
    val rule = life.os.mobile.core.common.WorkPay.parse(state.workSettings?.payRuleJson)
    var salary by remember { mutableStateOf(rule?.rateMinor?.let { (it / 100.0).toString() }.orEmpty()) }
    var paidDays by remember { mutableStateOf((rule?.paidDaysInMonth ?: 30).toString()) }
    var paymentDay by remember { mutableStateOf((rule?.paymentDay ?: 1).toString()) }
    var basis by remember { mutableStateOf(rule?.basis ?: "monthly") }
    var received by remember { mutableStateOf("") }
    var expected by remember { mutableStateOf(rule?.rateMinor?.let { (it / 100.0).toString() }.orEmpty()) }
    var salaryAccount by remember { mutableStateOf(state.accounts.firstOrNull()?.id.orEmpty()) }
    var month by remember { mutableStateOf(state.today.take(7)) }
    var editingDate by remember { mutableStateOf<String?>(null) }
    val monthDays = state.workDays.filter { it.id.startsWith(month) }.sortedByDescending { it.id }
    val estimated = monthDays.mapNotNull { life.os.mobile.core.common.WorkPay.estimate(it, rule) }.sum()
    val salaryRows = state.transactions.filter { it.type == "income" && it.incomeSource == "salary" }
    val receivedMonth = salaryRows.filter { it.date.startsWith(month) && it.incomeStatus != "expected" }.sumOf { it.amountMinor }
    val expectedMonth = salaryRows.filter { it.date.startsWith(month) && it.incomeStatus == "expected" }.sumOf { it.expectedAmountMinor ?: it.amountMinor }
    val selected = state.workDays.find { it.id == (editingDate ?: state.today) }
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        life.os.mobile.core.designsystem.ChromiumPageHeader("Salary & work", "Any date, pay rule, expected salary, and received salary.")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            life.os.mobile.core.designsystem.ChromiumKpi("Expected", life.os.mobile.core.common.Money.format(if (expectedMonth > 0) expectedMonth else estimated, currency), "This month", Modifier.weight(1f))
            life.os.mobile.core.designsystem.ChromiumKpi("Received", life.os.mobile.core.common.Money.format(receivedMonth, currency), "Salary income", Modifier.weight(1f))
        }
        ChromiumTextField(month, { month = it }, "Month YYYY-MM")
        ChromiumCard {
            Text(selected?.id ?: state.today, color = LocalChromium.current.textMuted)
            Text(selected?.status ?: "Not marked", color = LocalChromium.current.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            val dayPay = selected?.let { life.os.mobile.core.common.WorkPay.estimate(it, rule) }
            Text(dayPay?.let { "Estimated day pay ${life.os.mobile.core.common.Money.format(it, currency)}" } ?: "Save a pay rule to price this day.", color = LocalChromium.current.textSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Worked", { viewModel.markWork("worked", editingDate ?: state.today) }, Modifier.weight(1f))
            ChromiumButton("Half", { viewModel.markWork("half", editingDate ?: state.today) }, Modifier.weight(1f), filled = false)
            ChromiumButton("Paid leave", { viewModel.markWork("paid_leave", editingDate ?: state.today) }, Modifier.weight(1f), filled = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Unpaid leave", { viewModel.markWork("unpaid_leave", editingDate ?: state.today) }, Modifier.weight(1f), filled = false)
            ChromiumButton("Day off", { viewModel.markWork("day_off", editingDate ?: state.today) }, Modifier.weight(1f), filled = false)
        }
        ChromiumButton("Edit day details", { editingDate = editingDate ?: state.today }, Modifier.fillMaxWidth(), filled = false)
        ChromiumCard {
            Text("Pay rule", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("monthly", "daily", "hourly").forEach { value ->
                    ChromiumButton(value, { basis = value }, Modifier.weight(1f), filled = basis == value)
                }
            }
            ChromiumTextField(salary, { salary = it }, if (basis == "monthly") "Monthly salary" else if (basis == "hourly") "Hourly rate" else "Daily rate")
            ChromiumTextField(paidDays, { paidDays = it }, "Paid days in month")
            ChromiumTextField(paymentDay, { paymentDay = it }, "Salary payment day")
            ChromiumButton("Save pay rule", { viewModel.savePayRule(basis, salary, paidDays, paymentDay) }, Modifier.fillMaxWidth())
        }
        ChromiumCard {
            Text("Record salary", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
            Text("One salary row is kept for this month. Receiving updates the expected row and uses the payment day.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
            ChromiumTextField(expected, { expected = it }, "Expected amount")
            ChromiumTextField(received, { received = it }, "Received amount")
            state.accounts.forEach { account ->
                ChromiumButton(account.name, { salaryAccount = account.id }, Modifier.fillMaxWidth(), filled = salaryAccount == account.id)
            }
            ChromiumButton("Mark expected", { viewModel.recordSalary(expected, false, expected, salaryAccount) }, Modifier.fillMaxWidth(), filled = false)
            ChromiumButton("Mark received", { viewModel.recordSalary(received.ifBlank { expected }, true, expected, salaryAccount) }, Modifier.fillMaxWidth())
        }
        Text("Salary history", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        if (salaryRows.isEmpty()) Text("No salary income recorded yet.", color = LocalChromium.current.textMuted)
        salaryRows.take(12).forEach { row ->
            ChromiumCard {
                Text(row.description, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${row.date} · ${row.incomeStatus ?: "received"}", color = LocalChromium.current.textMuted, fontSize = 12.sp)
                Text(life.os.mobile.core.common.Money.format(row.amountMinor, currency), color = LocalChromium.current.success, fontWeight = FontWeight.Bold)
            }
        }
        Text("Attendance", color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
        monthDays.forEach { day ->
            val pay = life.os.mobile.core.common.WorkPay.estimate(day, rule)
            ChromiumCard(onClick = { editingDate = day.id }) {
                Text(day.id, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${day.status} · ${day.units} day${pay?.let { " · ${life.os.mobile.core.common.Money.format(it, currency)}" } ?: ""}", color = LocalChromium.current.textSecondary)
                if (day.notes.isNotBlank()) Text(day.notes, color = LocalChromium.current.textMuted, fontSize = 12.sp)
            }
        }
        Text("GPS attendance and place prompts from the current app are not reconnected yet.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
    }
    val day = state.workDays.find { it.id == editingDate }
    if (editingDate != null) {
        var status by remember(editingDate) { mutableStateOf(day?.status ?: "worked") }
        var units by remember(editingDate) { mutableStateOf((day?.units ?: 1.0).toString()) }
        var start by remember(editingDate) { mutableStateOf(day?.startTime.orEmpty()) }
        var end by remember(editingDate) { mutableStateOf(day?.endTime.orEmpty()) }
        var breakMinutes by remember(editingDate) { mutableStateOf((day?.breakMinutes ?: 0).toString()) }
        var notes by remember(editingDate) { mutableStateOf(day?.notes.orEmpty()) }
        var date by remember(editingDate) { mutableStateOf(editingDate ?: state.today) }
        ChromiumDialog("Work day", onDismiss = { editingDate = null }) {
            ChromiumTextField(date, { date = it }, "Date YYYY-MM-DD")
            listOf("worked", "paid_leave", "unpaid_leave", "day_off").forEach { value ->
                ChromiumButton(value, { status = value }, Modifier.fillMaxWidth(), filled = status == value)
            }
            ChromiumTextField(units, { units = it }, "Units, 1 or 0.5")
            ChromiumTextField(start, { start = it }, "Start HH:mm")
            ChromiumTextField(end, { end = it }, "End HH:mm")
            ChromiumTextField(breakMinutes, { breakMinutes = it }, "Break minutes")
            ChromiumTextField(notes, { notes = it }, "Notes", singleLine = false)
            ChromiumButton("Save day", {
                viewModel.saveWorkDay(date, status, units, start, end, breakMinutes, notes)
                editingDate = null
            }, Modifier.fillMaxWidth())
            if (day != null) ChromiumButton("Delete day", { viewModel.deleteWorkDay(day.id); editingDate = null }, Modifier.fillMaxWidth(), filled = false)
        }
    }
}

@Composable
fun FocusScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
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
        life.os.mobile.core.designsystem.ChromiumPageHeader("Focus", "Local timer and recent study sessions.")
        ChromiumCard {
            Text("Focus timer", color = LocalChromium.current.textMuted)
            Text("%02d:%02d".format(minutes, seconds), color = LocalChromium.current.textPrimary, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text("${timer?.mode ?: "pomodoro"} · ${timer?.status ?: "idle"}", color = LocalChromium.current.accent)
        }
        Text("Subject", color = LocalChromium.current.textMuted, fontSize = 13.sp)
        state.subjects.forEach { subject ->
            ChromiumButton(subject.name, { viewModel.setFocusSubject(subject.id) }, Modifier.fillMaxWidth(), filled = timer?.subjectId == subject.id)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChromiumButton("Start", { viewModel.startFocus() }, Modifier.weight(1f))
            ChromiumButton("Pause", { viewModel.pauseFocus() }, Modifier.weight(1f), filled = false)
            ChromiumButton("Stop", { viewModel.stopFocus() }, Modifier.weight(1f), filled = false)
        }
        var manualMinutes by remember { mutableStateOf("") }
        ChromiumTextField(manualMinutes, { manualMinutes = it }, "Log minutes manually")
        ChromiumButton("Save study session", {
            viewModel.logStudy(timer?.subjectId ?: state.subjects.firstOrNull()?.id ?: "general", manualMinutes, "")
            manualMinutes = ""
        }, Modifier.fillMaxWidth(), filled = false)
        state.studySessions.take(12).forEach { session ->
            ChromiumCard {
                Text("${session.durationMinutes} min · ${session.mode}", color = LocalChromium.current.textPrimary)
                Text(session.startedAt, color = LocalChromium.current.textMuted, fontSize = 12.sp)
                ChromiumButton("Delete session", { viewModel.deleteStudySession(session.id) }, Modifier.fillMaxWidth(), filled = false)
            }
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
fun LearningScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var name by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 28.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Learning", "Subjects and topics from the local library.", "Add") { name = ""; editingId = "new" } }
        if (state.subjects.isEmpty()) item { ChromiumEmptyState("No subjects yet", "Add a subject or import a LIFE OS backup.") }
        items(state.subjects, key = { it.id }) { subject ->
            ChromiumCard {
                Text(subject.name, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                val nodes = state.nodes.filter { it.subjectId == subject.id }
                Text("${nodes.size} topics", color = LocalChromium.current.textMuted, fontSize = 12.sp)
                nodes.forEach { node ->
                    ChromiumCard(onClick = {
                        val next = when (node.status) {
                            "not_started" -> "in_progress"
                            "in_progress" -> "completed"
                            else -> "not_started"
                        }
                        viewModel.saveLearningNode(node.copy(status = next))
                    }) {
                        Text("${node.level} · ${node.title} · ${node.status}", color = LocalChromium.current.textPrimary)
                        Text("Tap to change status. ${node.studyMinutesLogged} min logged.", color = LocalChromium.current.textMuted, fontSize = 12.sp)
                        ChromiumButton("Delete topic", { viewModel.deleteLearningNode(node.id) }, Modifier.fillMaxWidth(), filled = false)
                    }
                }
                ChromiumTextField(topic, { topic = it }, "New topic")
                ChromiumButton("Add topic", { viewModel.addLearningNode(subject.id, topic); topic = "" }, Modifier.fillMaxWidth(), filled = false)
                ChromiumButton("Edit subject", { editingId = subject.id; name = subject.name }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (editingId == "new") {
        ChromiumDialog("Add subject", onDismiss = { editingId = null }) {
            ChromiumTextField(name, { name = it }, "Name")
            ChromiumButton("Save", { viewModel.addSubject(name); name = ""; editingId = null }, Modifier.fillMaxWidth())
        }
    }
    val editing = state.subjects.find { it.id == editingId }
    if (editing != null) {
        ChromiumDialog("Edit subject", onDismiss = { editingId = null }) {
            ChromiumTextField(name, { name = it }, "Name")
            ChromiumButton("Save", { viewModel.saveSubject(editing.copy(name = name)); editingId = null }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun GoalsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var title by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("0") }
    var horizon by remember { mutableStateOf("yearly") }
    var targetDate by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("active") }
    var linkedSavings by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Goals", "Life goals, dates, and linked savings.", "Add") { title = ""; editingId = "new" } }
        if (state.goals.isEmpty()) item { ChromiumEmptyState("No goals yet", "Add a goal or import a backup.") }
        items(state.goals, key = { it.id }) { goal ->
            val linked = state.savings.find { it.id == goal.linkedSavingsGoalId }
            ChromiumCard {
                Text(goal.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${goal.status} · ${goal.horizon} · ${goal.progressPercent}%${goal.targetDate?.let { " · $it" }.orEmpty()}", color = LocalChromium.current.textSecondary)
                if (linked != null) Text("Savings · ${linked.name} · ${life.os.mobile.core.common.FinanceMath.savingsProgress(linked)}%", color = LocalChromium.current.accent, fontSize = 13.sp)
                ChromiumButton("Edit", {
                    editingId = goal.id
                    title = goal.title
                    progress = goal.progressPercent.toString()
                    horizon = goal.horizon
                    targetDate = goal.targetDate.orEmpty()
                    status = goal.status
                    linkedSavings = goal.linkedSavingsGoalId
                }, Modifier.fillMaxWidth(), filled = false)
                ChromiumButton("Delete", { viewModel.deleteGoal(goal.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (editingId == "new" || state.goals.any { it.id == editingId }) {
        val editing = state.goals.find { it.id == editingId }
        ChromiumDialog(if (editing == null) "Add goal" else "Edit goal", onDismiss = { editingId = null }) {
            ChromiumTextField(title, { title = it }, "Title")
            ChromiumTextField(horizon, { horizon = it }, "Horizon")
            ChromiumTextField(targetDate, { targetDate = it }, "Target date YYYY-MM-DD")
            if (editing != null) {
                ChromiumTextField(progress, { progress = it }, "Progress %")
                ChromiumTextField(status, { status = it }, "Status")
            }
            state.savings.forEach { goal ->
                ChromiumButton(goal.name, { linkedSavings = goal.id }, Modifier.fillMaxWidth(), filled = linkedSavings == goal.id)
            }
            ChromiumButton("Save", {
                if (editing == null) viewModel.addGoal(title, horizon, targetDate, linkedSavings)
                else viewModel.saveGoal(editing.copy(title = title, horizon = horizon, targetDate = targetDate.ifBlank { null }, status = status, progressPercent = progress.toIntOrNull() ?: editing.progressPercent, linkedSavingsGoalId = linkedSavings))
                title = ""; editingId = null
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun ProjectsScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var title by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf("idea") }
    var github by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Projects", "Stages and GitHub links.", "Add") { title = ""; editingId = "new" } }
        items(state.projects, key = { it.id }) { project ->
            ChromiumCard {
                Text(project.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text(project.stage, color = LocalChromium.current.textSecondary)
                if (!project.deadline.isNullOrBlank()) Text("Deadline ${project.deadline}", color = LocalChromium.current.textMuted, fontSize = 12.sp)
                if (!project.githubUrl.isNullOrBlank()) Text(project.githubUrl, color = LocalChromium.current.textMuted, fontSize = 12.sp)
                ChromiumButton("Edit", {
                    editingId = project.id
                    title = project.title
                    stage = project.stage
                    github = project.githubUrl.orEmpty()
                    deadline = project.deadline.orEmpty()
                }, Modifier.fillMaxWidth(), filled = false)
                ChromiumButton("Delete", { viewModel.deleteProject(project.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (editingId == "new") {
        ChromiumDialog("Add project", onDismiss = { editingId = null }) {
            ChromiumTextField(title, { title = it }, "Title")
            ChromiumButton("Save", { viewModel.addProject(title); title = ""; editingId = null }, Modifier.fillMaxWidth())
        }
    }
    val editing = state.projects.find { it.id == editingId }
    if (editing != null) {
        ChromiumDialog("Edit project", onDismiss = { editingId = null }) {
            ChromiumTextField(title, { title = it }, "Title")
            ChromiumTextField(stage, { stage = it }, "Stage")
            ChromiumTextField(github, { github = it }, "GitHub URL")
            ChromiumTextField(deadline, { deadline = it }, "Deadline YYYY-MM-DD")
            ChromiumButton("Save", {
                viewModel.saveProject(editing.copy(title = title, stage = stage, githubUrl = github.ifBlank { null }, deadline = deadline.ifBlank { null }))
                editingId = null
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun CodingScreen(state: LifeOsUiState, viewModel: LifeOsViewModel) {
    var title by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("0") }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { life.os.mobile.core.designsystem.ChromiumPageHeader("Coding", "Courses and practice progress.", "Add") { title = ""; editingId = "new" } }
        items(state.coding, key = { it.id }) { item ->
            ChromiumCard {
                Text(item.title, color = LocalChromium.current.textPrimary, fontWeight = FontWeight.SemiBold)
                Text("${item.kind} · ${item.progressPercent}%", color = LocalChromium.current.textSecondary)
                ChromiumButton("Edit", { editingId = item.id; title = item.title; progress = item.progressPercent.toString() }, Modifier.fillMaxWidth(), filled = false)
                ChromiumButton("Delete", { viewModel.deleteCoding(item.id) }, Modifier.fillMaxWidth(), filled = false)
            }
        }
    }
    if (editingId == "new") {
        ChromiumDialog("Add coding item", onDismiss = { editingId = null }) {
            ChromiumTextField(title, { title = it }, "Title")
            ChromiumButton("Save", { viewModel.addCoding(title); title = ""; editingId = null }, Modifier.fillMaxWidth())
        }
    }
    val editing = state.coding.find { it.id == editingId }
    if (editing != null) {
        ChromiumDialog("Edit coding item", onDismiss = { editingId = null }) {
            ChromiumTextField(title, { title = it }, "Title")
            ChromiumTextField(progress, { progress = it }, "Progress %")
            ChromiumButton("Save", {
                viewModel.saveCoding(editing.copy(title = title, progressPercent = progress.toIntOrNull() ?: editing.progressPercent))
                editingId = null
            }, Modifier.fillMaxWidth())
        }
    }
}
