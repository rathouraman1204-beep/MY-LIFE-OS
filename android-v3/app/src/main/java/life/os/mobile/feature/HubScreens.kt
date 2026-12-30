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

@Composable
fun PlanHubScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    val tasks = state.tasks.filter { it.date == state.today }
    val open = sortTasks(tasks).filter { it.status != "done" }
    val habitsDone = state.habits.count { state.habitStatus(it.id) == "completed" }
    val (ws, we) = PlannerMath.weekBounds(state.today)
    val week = state.tasks.filter { it.date in ws..we }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val next = (0L..14L).asSequence().flatMap { d ->
        state.eventsOn(PlannerMath.addDays(state.today, d), state.tasks.filter { it.status != "done" && it.date > state.today })
    }.firstOrNull()
    ScreenList {
        item {
            Column {
                SectionHeader("Up next today", "Add task") { actions.add(QuickAdd.Task) }
                ListCard {
                    if (open.isEmpty()) ListRow(if (tasks.isEmpty()) "Your day is open" else "All done for today", "Tap to add a task.", Icons.Rounded.CheckCircle, c.success, { actions.add(QuickAdd.Task) })
                    open.take(3).forEachIndexed { i, t ->
                        if (i > 0) Hairline()
                        ChromiumTaskRow(t.title, false, { vm.toggleTask(t) }, taskMeta(t), { editing = t.id })
                    }
                }
            }
        }
        item {
            Column {
                SectionHeader("Organize")
                ListCard {
                    ListRow("Tasks", "${tasks.count { it.status == "done" }} of ${tasks.size} done today", Icons.Rounded.CheckCircle, onClick = { actions.openPlanner(state.today) }, chevron = true)
                    Hairline()
                    ListRow("Calendar", next?.let { "${Labels.relative(it.date, state.today)}: ${it.title}" } ?: "Nothing in the next two weeks", Icons.Rounded.CalendarMonth, c.info, { actions.go(Routes.Calendar) }, chevron = true)
                    Hairline()
                    ListRow("Habits", if (state.habits.isEmpty()) "Start your first habit" else "$habitsDone of ${state.habits.size} done today", Icons.Rounded.LocalFireDepartment, c.warning, { actions.go(Routes.Habits) }, chevron = true)
                    Hairline()
                    ListRow("Journal", state.journal.firstOrNull()?.let { "Last entry: ${Labels.relative(it.date, state.today)}" } ?: "Write your first entry", Icons.Rounded.EditNote, c.success, { actions.go(Routes.Journal) }, chevron = true)
                }
            }
        }
        item {
            Column {
                SectionHeader("Reflect")
                ListCard {
                    ListRow("Weekly review", "${week.count { it.status == "done" }} of ${Labels.count(week.size, "task")} done this week", Icons.Rounded.DateRange, onClick = { actions.go(Routes.WeeklyReview) }, chevron = true)
                    Hairline()
                    ListRow("Monthly review", Labels.month(state.month), Icons.Rounded.Assessment, c.info, { actions.go(Routes.MonthlyReview) }, chevron = true)
                    Hairline()
                    ListRow("Insights", "What needs your attention", Icons.Rounded.Lightbulb, c.warning, { actions.go(Routes.Insights) }, chevron = true)
                }
            }
        }
    }
    state.tasks.find { it.id == editing }?.let { TaskSheet(state, vm, it) { editing = null } }
}

@Composable
fun GrowthHubScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    val status = state.timer?.status ?: "idle"
    val now = rememberNow(status == "running")
    val target = state.prefs?.dailyStudyTargetMinutes ?: 0
    val minutes = state.studyMinutes(state.today)
    val (ws, we) = PlannerMath.weekBounds(state.today)
    val goals = state.goals.filter { it.status == "active" }
    val projects = state.projects.filter { it.stage != "completed" }
    ScreenList {
        item {
            HeroCard(onClick = { actions.go(Routes.Focus) }) {
                Text(if (status == "idle") "Focus today" else if (status == "running") "Focus in progress" else "Focus paused", color = c.onHeroMuted, style = MaterialTheme.typography.bodyMedium)
                Amount(if (status == "idle") Labels.duration(minutes) else timerDisplay(state.timer, now), color = c.onHero, large = true)
                if (target > 0) {
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth((minutes / target.toFloat()).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(c.onHero))
                    }
                    Text("${Labels.duration(minutes)} of ${Labels.duration(target)} daily target · ${Labels.duration(state.studyMinutes(ws, we))} this week", color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall)
                }
                HeroButton(when (status) { "running" -> "Pause"; "paused" -> "Resume"; else -> "Start focus" },
                    if (status == "running") Icons.Rounded.Pause else Icons.Rounded.PlayArrow, Modifier.fillMaxWidth()) {
                    if (status == "running") vm.pauseFocus() else vm.startFocus()
                }
            }
        }
        item {
            ListCard {
                ListRow("Focus timer", "Timer, subjects, and history", Icons.Rounded.Timer, c.info, { actions.go(Routes.Focus) }, chevron = true)
                Hairline()
                ListRow("Protection", "Block Instagram Reels and YouTube Shorts", routeIcon(Routes.Protection), onClick = { actions.go(Routes.Protection) }, chevron = true)
                Hairline()
                ListRow("Learning", if (state.subjects.isEmpty()) "Add a subject to study" else "${Labels.count(state.subjects.size, "subject")} · ${state.nodes.count { it.status == "completed" }}/${state.nodes.size} topics done",
                    Icons.Rounded.School, onClick = { actions.go(Routes.Learning) }, chevron = true)
                Hairline()
                ListRow("Goals", if (goals.isEmpty()) "Set a goal" else "${goals.size} active · ${goals.sumOf { it.progressPercent } / goals.size}% average", Icons.Rounded.Flag, c.success, { actions.go(Routes.Goals) }, chevron = true)
                Hairline()
                ListRow("Projects", if (projects.isEmpty()) "Start a project" else "${projects.size} active", Icons.Rounded.RocketLaunch, c.warning, { actions.go(Routes.Projects) }, chevron = true)
                Hairline()
                ListRow("Coding", if (state.coding.isEmpty()) "Track a course or skill" else "${Labels.count(state.coding.size, "item")} · ${state.coding.sumOf { it.progressPercent } / state.coding.size}% average",
                    Icons.Rounded.Code, c.info, { actions.go(Routes.Coding) }, chevron = true)
            }
        }
    }
}
