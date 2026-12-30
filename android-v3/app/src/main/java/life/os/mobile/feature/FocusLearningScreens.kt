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

private fun LifeOsUiState.subjectName(id: String?) = subjects.find { it.id == id }?.name ?: "General focus"

@Composable
fun FocusScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val timer = state.timer
    val status = timer?.status ?: "idle"
    val mode = timer?.mode ?: "pomodoro"
    val now = rememberNow(status == "running")
    val elapsed = DailyLogic.timerElapsed(timer, now)
    val countdown = mode == "pomodoro" && (timer?.targetDurationMs ?: 0) > 0
    var logging by rememberSaveable { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StudySessionEntity?>(null) }
    val target = state.prefs?.dailyStudyTargetMinutes ?: 0
    val today = state.studyMinutes(state.today)

    ScreenList(24.dp) {
        if (status == "idle") item { Segmented(listOf("pomodoro", "stopwatch"), mode, { if (it == "pomodoro") "Countdown" else "Stopwatch" }) { vm.configureFocus(it, timer?.focusMinutes ?: 25) } }
        item {
            ChromiumCard(padding = 20.dp, spacing = 16.dp) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val fraction = if (countdown) (elapsed.toFloat() / timer!!.targetDurationMs).coerceIn(0f, 1f) else (elapsed % 3_600_000) / 3_600_000f
                    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(12.dp.toPx(), cap = StrokeCap.Round)
                            drawArc(c.border, 0f, 360f, false, style = stroke)
                            if (fraction > 0f) drawArc(c.accent, -90f, 360f * fraction, false, style = stroke)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Amount(timerDisplay(timer, now), large = true)
                            ChromiumStatusIndicator(when (status) { "running" -> "Focusing"; "paused" -> "Paused"; else -> "Ready" }, when (status) { "running" -> "ok"; "paused" -> "warn"; else -> "muted" })
                            life.os.mobile.core.work.FocusAlarms.dueAt(timer)?.let { due ->
                                Caption("Ends ${life.os.mobile.protection.ProtectionNotices.time(LocalContext.current, due)}", Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                if (status == "idle") {
                    if (countdown) Choices(null, listOf(15, 25, 45, 60, 90), timer?.focusMinutes, { "${it}m" }) { vm.configureFocus("pomodoro", it) }
                    ChromiumButton("Start focus", { vm.startFocus() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow)
                } else {
                    FieldPair(
                        { m -> ChromiumButton(if (status == "running") "Pause" else "Resume", { if (status == "running") vm.pauseFocus() else vm.startFocus() }, m, filled = status != "running", icon = if (status == "running") Icons.Rounded.Pause else Icons.Rounded.PlayArrow) },
                        { m -> ChromiumButton("Finish", { vm.stopFocus() }, m, filled = status == "running", icon = Icons.Rounded.Stop) },
                    )
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LinkButton("Discard session", { discard = true }) }
                }
            }
        }
        if (state.subjects.isNotEmpty()) item {
            Choices("Subject", listOf("") + state.subjects.map { it.id }, timer?.subjectId.orEmpty(), { id -> state.subjects.find { it.id == id }?.name ?: "General" }) {
                vm.setFocusSubject(it.ifEmpty { null })
            }
        }
        item {
            ChromiumCard {
                KeyValue("Today", if (target > 0) "${Labels.duration(today)} of ${Labels.duration(target)}" else Labels.duration(today))
                if (target > 0) ChromiumProgressIndicator(today / target.toFloat(), color = if (today >= target) c.success else c.info)
                ChromiumBarChart((6 downTo 0).map { PlannerMath.addDays(state.today, -it.toLong()) }.map { Labels.weekday(it) to state.studyMinutes(it).toLong() }) { Labels.duration(it.toInt()) }
            }
        }
        item { FocusAlerts(countdown) }
        item {
            Section("Recent sessions", "Log time", { logging = true }) {
                val recent = state.studySessions.sortedWith(compareByDescending<StudySessionEntity> { DailyLogic.sessionDate(it, state.timezone) }.thenByDescending { it.createdAt }).take(15)
                if (recent.isEmpty()) ListCard { ListRow("No sessions yet", "Finish a timer or log time you've already spent.", Icons.Rounded.History, onClick = { logging = true }) }
                else Rows(recent) { s ->
                    val time = if (s.mode == "manual") "Logged manually" else Labels.instantTime(s.startedAt, state.timezone)
                    ListRow("${Labels.duration(s.durationMinutes)} · ${state.subjectName(s.subjectId)}",
                        listOfNotNull(Labels.relative(DailyLogic.sessionDate(s, state.timezone), state.today), time, s.notes).joinToString(" · ")) {
                        IconAction(Icons.Rounded.Delete, "Delete session", { deleting = s })
                    }
                }
            }
        }
    }
    if (logging) LogStudySheet(state, vm, timer?.subjectId) { logging = false }
    if (discard) ConfirmDialog("Discard this session?", "The time on the timer won't be saved.", "Discard", onDismiss = { discard = false }) { vm.stopFocus(false) }
    deleting?.let { s -> ConfirmDialog("Delete session?", "${Labels.duration(s.durationMinutes)} will be removed from your history.", onDismiss = { deleting = null }) { vm.deleteStudySession(s.id) } }
}

@Composable
private fun LogStudySheet(state: LifeOsUiState, vm: LifeOsViewModel, subjectId: String?, onClose: () -> Unit) {
    var minutes by rememberText("30")
    var subject by rememberText(subjectId.orEmpty())
    var date by rememberText(state.today)
    var notes by rememberText("")
    FormSheet("Log focus time", onClose, "Save session", {
        requireAll(((minutes.toIntOrNull() ?: 0) in 1..1440) to "Enter between 1 and 1440 minutes.", (date <= state.today) to "Choose today or an earlier date.")
    }, { vm.logStudy(subject, minutes.toInt(), date, notes.trim()) }) {
        NumberField(minutes, { minutes = it }, "Minutes")
        Choices(null, listOf("15", "30", "45", "60", "90"), minutes, { "${it}m" }) { minutes = it }
        if (state.subjects.isNotEmpty()) Choices("Subject", listOf("") + state.subjects.map { it.id }, subject, { id -> state.subjects.find { it.id == id }?.name ?: "General" }) { subject = it }
        DateField("Date", date) { date = it }
        NotesField(notes, { notes = it })
    }
}

private fun weeklyTarget(s: SubjectEntity) = (s.targetHoursPerWeek * 60).toInt()

@Composable
fun LearningScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val (ws, we) = PlannerMath.weekBounds(state.today)
    val subject = state.subjects.find { it.id == open }

    if (subject != null) SubjectDetail(state, vm, subject, { open = null }) { editing = subject.id }
    else AddScreen("Add subject", if (state.subjects.isEmpty()) null else ({ adding = true })) {
        if (state.subjects.isEmpty()) item {
            EmptyState(Icons.Rounded.School, "What are you learning?", "Add a subject, break it into topics, and set a weekly study target.", "Add subject") { adding = true }
        }
        items(state.subjects, key = { it.id }) { s ->
            val nodes = state.nodes.filter { it.subjectId == s.id }
            val done = nodes.count { it.status == "completed" }
            val review = nodes.count { it.status == "review_needed" || (it.nextRevisionDate != null && it.nextRevisionDate <= state.today) }
            ChromiumCard(onClick = { open = s.id }) {
                CardHeader(s.name, if (nodes.isEmpty()) "No topics yet" else "$done of ${Labels.count(nodes.size, "topic")} done", Icons.Rounded.School) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted)
                }
                if (nodes.isNotEmpty()) ChromiumProgressIndicator(done / nodes.size.toFloat())
                val week = state.studyMinutes(ws, we, s.id)
                Caption(if (weeklyTarget(s) > 0) "${Labels.duration(week)} of ${Labels.duration(weeklyTarget(s))} this week" else "${Labels.duration(week)} this week")
                if (review > 0) ChromiumStatusIndicator("${Labels.count(review, "topic")} to review", "warn")
            }
        }
    }
    if (adding) SubjectSheet(vm, null) { adding = false }
    state.subjects.find { it.id == editing }?.let { SubjectSheet(vm, it) { editing = null } }
}

@Composable
private fun SubjectDetail(state: LifeOsUiState, vm: LifeOsViewModel, s: SubjectEntity, onBack: () -> Unit, onEdit: () -> Unit) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var logging by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onBack)
    val (ws, we) = PlannerMath.weekBounds(state.today)
    val week = state.studyMinutes(ws, we, s.id)
    val nodes = state.nodes.filter { it.subjectId == s.id }.sortedWith(compareBy({ it.order }, { it.createdAt }))
    // Keep imported chapters and their children together.
    val ids = nodes.map { it.id }.toSet()
    fun tree(parent: String?, depth: Int): List<Pair<LearningNodeEntity, Int>> =
        nodes.filter { (if (parent == null) it.parentId !in ids else it.parentId == parent) }.flatMap { listOf(it to depth) + tree(it.id, depth + 1) }

    AddScreen("Add topic", if (nodes.isEmpty()) null else ({ adding = true })) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinkButton("All subjects", onBack)
                Spacer(Modifier.weight(1f))
                IconAction(Icons.Rounded.Edit, "Edit subject", onEdit)
            }
        }
        item {
            HeroCard {
                HeroHeader(s.name, Labels.duration(week))
                Text(if (weeklyTarget(s) > 0) "of ${Labels.duration(weeklyTarget(s))} this week" else "studied this week", color = c.onHeroMuted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroButton("Focus", Icons.Rounded.PlayArrow, Modifier.weight(1f)) {
                        if ((state.timer?.status ?: "idle") == "idle") vm.setFocusSubject(s.id)
                        actions.go(Routes.Focus)
                    }
                    HeroButton("Log time", Icons.Rounded.Add, Modifier.weight(1f), primary = false) { logging = true }
                }
            }
        }
        s.description?.let { item { Body(it, Modifier.padding(horizontal = 4.dp)) } }
        if (nodes.isEmpty()) item { EmptyState(Icons.AutoMirrored.Rounded.MenuBook, "No topics yet", "List the topics you want to cover.", "Add topic") { adding = true } }
        else item {
            Section("Topics · ${nodes.count { it.status == "completed" }}/${nodes.size}") {
                Rows(tree(null, 0)) { (n, depth) ->
                    val done = n.status == "completed"
                    Box(Modifier.padding(start = (depth.coerceAtMost(2) * 16).dp)) {
                        ChromiumTaskRow(n.title, done, { vm.saveLearningNode(n.copy(status = if (done) "not_started" else "completed"), null) },
                            listOfNotNull(Labels.of(n.status), n.nextRevisionDate?.let { "Review ${Labels.relative(it, state.today)}" }).joinToString(" · "), { editing = n.id })
                    }
                }
            }
        }
    }
    if (adding) TopicSheet(vm, s.id, null, nodes.size) { adding = false }
    nodes.find { it.id == editing }?.let { TopicSheet(vm, s.id, it, 0) { editing = null } }
    if (logging) LogStudySheet(state, vm, s.id) { logging = false }
}

@Composable
private fun SubjectSheet(vm: LifeOsViewModel, s: SubjectEntity?, onClose: () -> Unit) {
    var name by rememberText(s?.name.orEmpty())
    var hours by rememberText(s?.targetHoursPerWeek?.takeIf { it > 0 }?.toString()?.removeSuffix(".0").orEmpty())
    var about by rememberText(s?.description.orEmpty())
    FormSheet(if (s == null) "Add subject" else "Edit subject", onClose, "Save subject", {
        requireAll(name.isNotBlank() to "Enter a subject name.", (hours.isBlank() || (hours.toDoubleOrNull() ?: -1.0) in 0.0..100.0) to "Enter weekly hours between 0 and 100.")
    }, {
        val now = LifeOsTime.nowIso()
        vm.saveSubject((s ?: SubjectEntity(newId(), "", "#CDB6F8", 0.0, null, false, now, now)).copy(name = name.trim(), targetHoursPerWeek = hours.toDoubleOrNull() ?: 0.0, description = about.orNull()))
    }) {
        ChromiumTextField(name, { name = it }, "Subject name")
        ChromiumTextField(hours, { hours = it }, "Hours per week (optional)", keyboardOptions = DecimalKeys)
        NotesField(about, { about = it }, "Description (optional)")
        if (s != null) DeleteButton("Delete subject", "${s.name} and its topics will be removed. Logged focus time is kept.") { vm.deleteSubject(s.id); onClose() }
    }
}

@Composable
private fun TopicSheet(vm: LifeOsViewModel, subjectId: String, n: LearningNodeEntity?, order: Int, onClose: () -> Unit) {
    var title by rememberText(n?.title.orEmpty())
    var status by rememberText(n?.status ?: "not_started")
    var difficulty by rememberText(n?.difficulty ?: "beginner")
    var review by rememberText(n?.nextRevisionDate.orEmpty())
    var notes by rememberText(n?.notes.orEmpty())
    FormSheet(if (n == null) "Add topic" else "Edit topic", onClose, "Save topic", { requireAll(title.isNotBlank() to "Enter a topic.") }, {
        val now = LifeOsTime.nowIso()
        val base = n ?: LearningNodeEntity(newId(), subjectId, null, "topic", "", difficulty, status, 1, null, 0, null, "[]", null, order, false, now, now)
        vm.saveLearningNode(base.copy(title = title.trim(), status = status, difficulty = difficulty, nextRevisionDate = review.orNull(), notes = notes.orNull()))
    }) {
        ChromiumTextField(title, { title = it }, "Topic")
        Choices("Status", withCurrent(listOf("not_started", "in_progress", "review_needed", "completed"), n?.status), status) { status = it }
        Choices("Difficulty", withCurrent(listOf("beginner", "intermediate", "advanced"), n?.difficulty), difficulty) { difficulty = it }
        DateField("Review date (optional)", review, optional = true) { review = it }
        NotesField(notes, { notes = it })
        if (n != null) DeleteButton("Delete topic", "\"${n.title}\" will be removed.") { vm.deleteLearningNode(n.id); onClose() }
    }
}
