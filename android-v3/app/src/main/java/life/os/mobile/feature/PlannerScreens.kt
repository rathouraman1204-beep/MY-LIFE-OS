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

/** Calendar events with readable details in the user's currency. */
fun LifeOsUiState.eventsOn(date: String, withTasks: List<TaskEntity> = tasks): List<CalendarEvent> {
    val rule = payRule()
    return CalendarEvents.eventsOn(date, withTasks, loans, savings, goals, transactions, rule?.paymentDay, rule?.rateMinor, projects).map { e ->
        val id = e.id.substringAfter(':')
        val detail = when (e.kind) {
            "task" -> withTasks.find { it.id == id }?.let { taskMeta(it) }
            "emi" -> loans.find { id.startsWith("${it.id}:") }?.let { "${money(it.emiMinor)} due" }
            "salary" -> transactions.find { "salary-tx:${it.id}" == e.id }?.let { "${Labels.of(it.incomeStatus ?: "received")} · ${money(it.amountMinor)}" }
                ?: rule?.let { if (it.basis == "monthly") "${money(it.rateMinor)} expected" else "Payday" }
            "savings" -> savings.find { it.id == id }?.let { "${money(it.currentSavedMinor)} of ${money(it.targetAmountMinor)}" }
            "goal" -> "Goal deadline · ${e.detail}"
            "bill" -> transactions.find { it.id == id }?.let { money(it.amountMinor) }
            else -> Labels.of(e.detail)
        }
        e.copy(detail = detail ?: e.detail)
    }
}

@Composable
private fun WeekStrip(selected: String, today: String, marked: Set<String>, onSelect: (String) -> Unit) {
    val c = LocalChromium.current
    val start = PlannerMath.weekBounds(selected).first
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0L..6L).map { PlannerMath.addDays(start, it) }.forEach { d ->
            val on = d == selected
            val fg = if (on) c.accentForeground else if (d == today) c.accent else c.textPrimary
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) c.accent else c.surface)
                    .selectable(on, role = Role.Tab) { onSelect(d) }
                    .clearAndSetSemantics { contentDescription = Labels.dayDate(d) + if (d in marked) ", has items" else ""; this.selected = on }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(Labels.weekday(d), color = if (on) fg else c.textMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text(d.takeLast(2).trimStart('0'), color = fg, style = MaterialTheme.typography.titleMedium)
                Box(Modifier.size(5.dp).clip(CircleShape).background(if (d in marked) (if (on) fg else c.accent) else Color.Transparent))
            }
        }
    }
}

private fun weekLabel(date: String): String {
    val (a, b) = PlannerMath.weekBounds(date)
    return "${Labels.shortDate(a)} – ${Labels.shortDate(b)}"
}

@Composable
fun PlannerScreen(state: LifeOsUiState, vm: LifeOsViewModel, initialDate: String? = null) {
    val c = LocalChromium.current
    var selected by rememberText(initialDate ?: state.today)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val dayTasks = sortTasks(state.tasks.filter { it.date == selected })
    val overdue = if (selected == state.today) state.tasks.filter { it.date < state.today && it.date >= PlannerMath.addDays(state.today, -30) && it.status != "done" } else emptyList()
    val near = PlannerMath.addDays(selected, -1)..PlannerMath.addDays(selected, 1)
    val ids = dayTasks.map { it.id }.toSet()
    val conflicts = PlannerMath.detectConflicts(state.tasks.filter { it.date in near && it.status != "done" }.map { TimeSpan(it.id, it.date, it.startTime, it.endTime, it.crossesMidnight) })
        .filter { it.first in ids || it.second in ids }
    val clash = conflicts.flatMap { listOf(it.first, it.second) }.toSet()

    AddScreen("Add task", if (dayTasks.isEmpty()) null else ({ adding = true })) {
        item {
            Column {
                PeriodSwitcher(weekLabel(selected), { selected = PlannerMath.addDays(selected, -7) }, { selected = PlannerMath.addDays(selected, 7) }, { selected = state.today })
                WeekStrip(selected, state.today, state.tasks.filter { it.status != "done" }.map { it.date }.toSet()) { selected = it }
            }
        }
        if (conflicts.isNotEmpty()) item { Banner("Some tasks overlap in time.", "warn", Icons.Outlined.WarningAmber) }
        if (dayTasks.isEmpty()) item {
            EmptyState(Icons.Outlined.EventAvailable, "Nothing planned", "${Labels.relative(selected, state.today)} is free. Add a task or block out some time.", "Add task") { adding = true }
        } else item {
            Section("${Labels.relative(selected, state.today)} · ${dayTasks.count { it.status == "done" }}/${dayTasks.size} done") {
                Rows(dayTasks) { t ->
                    val meta = listOfNotNull(taskMeta(t), if (t.id in clash) "Overlaps" else null, if (t.recurrence != "none") "Repeats ${t.recurrence}" else null).joinToString(" · ")
                    ChromiumTaskRow(t.title, t.status == "done", { vm.toggleTask(t) }, meta, { editing = t.id }, if (t.id in clash) c.warning else null)
                }
            }
        }
        if (overdue.isNotEmpty()) item {
            Section("Overdue (${overdue.size})", "Move to today", { vm.moveTasks(overdue, state.today) }) {
                Rows(overdue.sortedByDescending { it.date }.take(10)) { t ->
                    ChromiumTaskRow(t.title, false, { vm.toggleTask(t) }, Labels.relative(t.date, state.today), { editing = t.id })
                }
            }
        }
    }
    if (adding) TaskSheet(state, vm, null, selected) { adding = false }
    state.tasks.find { it.id == editing }?.let { TaskSheet(state, vm, it) { editing = null } }
}

@Composable
fun TaskSheet(state: LifeOsUiState, vm: LifeOsViewModel, task: TaskEntity?, initialDate: String = state.today, onClose: () -> Unit) {
    var title by rememberText(task?.title.orEmpty())
    var date by rememberText(task?.date ?: initialDate)
    var start by rememberText(task?.startTime.orEmpty())
    var end by rememberText(task?.endTime.orEmpty())
    var category by rememberText(task?.category ?: state.taskCategories().let { if ("Personal" in it) "Personal" else it.first() })
    var priority by rememberText(task?.priority ?: "medium")
    var repeat by rememberText("none")
    var goal by rememberText(task?.linkedGoalId.orEmpty())
    var notes by rememberText(task?.notes.orEmpty())
    var more by rememberSaveable { mutableStateOf(task != null) }
    val crosses = start.isNotBlank() && end.isNotBlank() && PlannerMath.timeToMinutes(end) < PlannerMath.timeToMinutes(start)

    FormSheet(if (task == null) "Add task" else "Edit task", onClose, if (task == null) "Save task" else "Save changes", {
        requireAll(
            title.isNotBlank() to "Enter what needs doing.",
            (end.isBlank() || start.isNotBlank()) to "Add a start time too.",
            (start.isBlank() || start != end) to "End time must differ from start time.",
        )
    }, {
        val now = LifeOsTime.nowIso()
        val base = task ?: TaskEntity(newId(), "", category, priority, "todo", date, date, null, null, false, "task", repeat, null, null, 0, false, now, now)
        val next = base.copy(
            title = title.trim(), date = date, dueDate = if (base.dueDate == base.date) date else base.dueDate,
            startTime = start.orNull(), endTime = end.orNull(), crossesMidnight = crosses, category = category, priority = priority,
            linkedGoalId = goal.orNull(), notes = notes.orNull(),
        )
        if (task == null) vm.createTask(next) else vm.saveTask(next)
    }) {
        ChromiumTextField(title, { title = it }, "What needs doing?")
        DateField("Date", date) { date = it }
        FieldPair({ m -> TimeField("Start", start, m) { start = it } }, { m -> TimeField("End", end, m, "10:00") { end = it } })
        if (crosses) Caption("Ends the next day · ${PlannerMath.formatDuration(start, end, true)}")
        if (!more) LinkButton("More options", { more = true }) else {
            FieldLabel("Priority")
            Segmented(listOf("low", "medium", "high"), priority) { priority = it }
            Choices("Category", withCurrent(state.taskCategories(), task?.category), category, { it }) { category = it }
            if (task == null) Choices("Repeat", listOf("none", "daily", "weekly"), repeat, { when (it) { "daily" -> "Daily for 2 weeks"; "weekly" -> "Weekly for 9 weeks"; else -> "Never" } }) { repeat = it }
            val goals = state.goals.filter { it.status == "active" || it.id == goal }
            if (goals.isNotEmpty()) Choices("Linked goal", listOf("") + goals.map { it.id }, goal, { id -> goals.find { it.id == id }?.title ?: "None" }) { goal = it }
            NotesField(notes, { notes = it })
        }
        if (task != null) DeleteButton("Delete task", "\"${task.title}\" will be removed.") { vm.deleteTask(task.id); onClose() }
    }
}

@Composable
fun CalendarScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var mode by rememberText("month")
    var selected by rememberText(state.today)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val month = selected.take(7)
    val marked = remember(month, state.tasks, state.loans, state.savings, state.goals, state.transactions, state.workSettings, state.projects) {
        val rule = state.payRule()
        CalendarEvents.datesWithEvents(java.time.YearMonth.parse(month), state.tasks, state.loans, state.savings, state.goals, state.transactions, rule?.paymentDay, rule?.rateMinor, state.projects)
    }
    fun shift(n: Long) { selected = PlannerMath.addDays(selected, if (mode == "week") n * 7 else n) }

    @Composable
    fun EventList(date: String, events: List<CalendarEvent>) {
        if (events.isEmpty()) ListCard { ListRow("Nothing scheduled", "Tasks, EMIs, paydays, and deadlines appear here.") }
        else Rows(events) { e ->
            val task = if (e.kind == "task") state.tasks.find { "task:${it.id}" == e.id } else null
            if (task != null) ChromiumTaskRow(task.title, task.status == "done", { vm.toggleTask(task) }, e.detail, { editing = task.id })
            else ListRow(e.title, e.detail, iconForKind(e.kind), if (e.kind == "emi") c.warning else c.success, { actions.go(routeForKind(e.kind)) }, chevron = true)
        }
    }

    AddScreen("Add task", { adding = true }) {
        item { Segmented(listOf("month", "week", "day"), mode) { mode = it } }
        item {
            when (mode) {
                "month" -> MonthSwitcher(month, state.month) { selected = if (it == state.month) state.today else "$it-01" }
                "week" -> PeriodSwitcher(weekLabel(selected), { shift(-1) }, { shift(1) }, { selected = state.today })
                else -> PeriodSwitcher(Labels.relative(selected, state.today), { shift(-1) }, { shift(1) }, { selected = state.today })
            }
        }
        when (mode) {
            "month" -> {
                item {
                    ChromiumCard(padding = 10.dp) {
                        MonthGrid(month) { date, d ->
                            val on = date == selected
                            Column(
                                Modifier.fillMaxWidth().height(46.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (on) c.accent else Color.Transparent)
                                    .then(if (date == state.today && !on) Modifier.border(1.5.dp, c.accent, RoundedCornerShape(12.dp)) else Modifier)
                                    .selectable(on) { selected = date }
                                    .clearAndSetSemantics { contentDescription = Labels.date(date) + if (date in marked) ", has events" else ""; this.selected = on },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                            ) {
                                Text("$d", color = if (on) c.accentForeground else c.textPrimary, style = MaterialTheme.typography.labelLarge)
                                Box(Modifier.size(5.dp).clip(CircleShape).background(if (date !in marked) Color.Transparent else if (on) c.accentForeground else c.accent))
                            }
                        }
                    }
                }
                item { Section(Labels.relative(selected, state.today)) { EventList(selected, state.eventsOn(selected)) } }
            }
            "week" -> {
                val start = PlannerMath.weekBounds(selected).first
                val week = (0L..6L).map { PlannerMath.addDays(start, it) }.map { it to state.eventsOn(it) }.filter { it.second.isNotEmpty() }
                if (week.isEmpty()) item { EmptyState(Icons.Outlined.CalendarMonth, "A free week", "Nothing is scheduled for these seven days.") }
                week.forEach { (d, events) -> item(key = d) { Section(Labels.relative(d, state.today)) { EventList(d, events) } } }
            }
            else -> {
                item { EventList(selected, state.eventsOn(selected, sortTasks(state.tasks.filter { it.date == selected }))) }
                val spent = DailyLogic.spentOn(state.transactions, selected)
                val focus = state.studyMinutes(selected)
                val work = state.workDays.find { it.id == selected }
                if (spent > 0 || focus > 0 || work != null) item {
                    ChromiumCard { StatRow("Spent" to state.money(spent), "Focus" to Labels.duration(focus), "Work" to workLabel(work)) }
                }
            }
        }
    }
    if (adding) TaskSheet(state, vm, null, selected) { adding = false }
    state.tasks.find { it.id == editing }?.let { TaskSheet(state, vm, it) { editing = null } }
}
