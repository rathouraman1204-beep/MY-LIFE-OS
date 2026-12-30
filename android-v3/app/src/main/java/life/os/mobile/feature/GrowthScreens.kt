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
import kotlin.math.roundToInt

@Composable
private fun MilestoneList(items: List<Milestone>, editable: Boolean = false, onChange: (List<Milestone>) -> Unit) {
    var draft by rememberText("")
    Column {
        if (editable) FieldLabel("Milestones")
        if (items.isNotEmpty()) {
            val rows: @Composable () -> Unit = {
                items.forEach { m ->
                    ChromiumTaskRow(m.title, m.done, { onChange(items.map { if (it.id == m.id) it.copy(done = !it.done) else it }) },
                        trailing = if (editable) ({ IconAction(Icons.Outlined.Close, "Remove ${m.title}", { onChange(items - m) }) }) else null)
                }
            }
            if (editable) ListCard { rows() } else rows()
        }
        if (editable) Row(verticalAlignment = Alignment.CenterVertically) {
            ChromiumTextField(draft, { draft = it }, "New milestone", Modifier.weight(1f))
            IconAction(Icons.Outlined.AddCircle, "Add milestone", {
                if (draft.isNotBlank()) { onChange(items + Milestone(newId(), draft.trim(), false)); draft = "" }
            }, LocalChromium.current.accent)
        }
    }
}

@Composable
private fun ProgressSlider(value: Int, onChange: (Int) -> Unit) =
    SliderField("Progress", "$value%", value.toFloat(), 0f..100f) { onChange((it / 5).roundToInt() * 5) }

@Composable
private fun ProgressLine(percent: Int, label: String? = null) {
    val c = LocalChromium.current
    ChromiumProgressIndicator(percent / 100f, color = if (percent >= 100) c.success else c.accent)
    KeyValue(label ?: "Progress", "$percent%")
}

private val Horizons = listOf("short_term", "monthly", "quarterly", "yearly", "long_term")

@Composable
fun GoalsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    var filter by rememberText("active")
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = state.goals.filter { it.status == filter || (filter == "active" && it.status !in listOf("paused", "completed")) }
        .sortedWith(compareBy({ listOf("high", "medium", "low").indexOf(it.priority) }, { it.targetDate ?: "9999" }))

    AddScreen("New goal", if (state.goals.isEmpty()) null else ({ adding = true })) {
        if (state.goals.isEmpty()) {
            item { EmptyState(Icons.Outlined.Flag, "Set your first goal", "Break something meaningful into milestones and track your progress.", "Create goal") { adding = true } }
            return@AddScreen
        }
        item { Segmented(listOf("active", "paused", "completed"), filter) { filter = it } }
        if (shown.isEmpty()) item {
            EmptyState(Icons.Outlined.Flag, "No $filter goals", if (filter == "active") "Create a new goal to get going." else "Goals you mark as $filter will appear here.",
                if (filter == "active") "Create goal" else null) { adding = true }
        }
        items(shown, key = { it.id }) { g ->
            val ms = JsonLists.milestones(g.milestonesJson)
            ChromiumCard {
                Box(Modifier.clickable(onClickLabel = "Edit goal") { editing = g.id }) {
                    CardHeader(g.title, listOfNotNull(Labels.of(g.horizon), g.targetDate?.let { "Due ${Labels.date(it)}" }, if (g.priority == "high") "High priority" else null).joinToString(" · "), Icons.Outlined.Flag, c.success) {
                        Icon(Icons.Outlined.Edit, null, tint = c.textMuted, modifier = Modifier.size(20.dp))
                    }
                }
                ProgressLine(g.progressPercent, if (ms.isEmpty()) null else "${ms.count { it.done }} of ${ms.size} milestones")
                MilestoneList(ms) { next ->
                    val p = JsonLists.progress(next, g.progressPercent)
                    vm.saveGoal(g.copy(milestonesJson = JsonLists.encodeMilestones(next), progressPercent = p, status = if (p == 100) "completed" else "active"), if (p == 100) "Goal completed" else null)
                }
                state.savings.find { it.id == g.linkedSavingsGoalId }?.let { s ->
                    LinkButton("${s.name}: ${state.money(s.currentSavedMinor)} saved", { actions.go(Routes.Savings) })
                }
                state.subjects.find { it.id == g.linkedSubjectId }?.let { s -> LinkButton("Learning: ${s.name}", { actions.go(Routes.Learning) }) }
            }
        }
    }
    if (adding) GoalSheet(state, vm, null) { adding = false }
    state.goals.find { it.id == editing }?.let { GoalSheet(state, vm, it) { editing = null } }
}

@Composable
private fun GoalSheet(state: LifeOsUiState, vm: LifeOsViewModel, g: GoalEntity?, onClose: () -> Unit) {
    var title by rememberText(g?.title.orEmpty())
    var horizon by rememberText(g?.horizon ?: "quarterly")
    var priority by rememberText(g?.priority ?: "medium")
    var status by rememberText(g?.status ?: "active")
    var date by rememberText(g?.targetDate.orEmpty())
    var progress by rememberSaveable { mutableIntStateOf(g?.progressPercent ?: 0) }
    var ms by rememberText(g?.milestonesJson ?: "[]")
    var savings by rememberText(g?.linkedSavingsGoalId.orEmpty())
    var subject by rememberText(g?.linkedSubjectId.orEmpty())
    var notes by rememberText(g?.notes.orEmpty())
    val items = JsonLists.milestones(ms)
    FormSheet(if (g == null) "New goal" else "Edit goal", onClose, "Save goal", { requireAll(title.isNotBlank() to "Enter a goal.") }, {
        val now = LifeOsTime.nowIso()
        val p = if (status == "completed") 100 else JsonLists.progress(items, progress)
        val base = g ?: GoalEntity(newId(), "", horizon, "Personal", priority, null, status, 0, "[]", null, null, null, false, now, now)
        vm.saveGoal(base.copy(title = title.trim(), horizon = horizon, priority = priority, targetDate = date.orNull(), progressPercent = p,
            status = if (p == 100) "completed" else status, milestonesJson = ms, linkedSavingsGoalId = savings.orNull(), linkedSubjectId = subject.orNull(), notes = notes.orNull()))
    }) {
        ChromiumTextField(title, { title = it }, "Goal")
        Choices("Time frame", withCurrent(Horizons, g?.horizon), horizon) { horizon = it }
        DateField("Target date (optional)", date, optional = true) { date = it }
        MilestoneList(items, true) { ms = JsonLists.encodeMilestones(it) }
        if (g != null) {
            if (items.isEmpty()) ProgressSlider(progress) { progress = it; if (it < 100 && status == "completed") status = "active" }
            Choices("Status", withCurrent(listOf("active", "paused", "completed"), g.status), status) {
                status = it
                if (it != "completed" && progress == 100) progress = 90
            }
        }
        FieldLabel("Priority")
        Segmented(listOf("low", "medium", "high"), priority) { priority = it }
        if (state.savings.isNotEmpty()) Choices("Linked savings", listOf("") + state.savings.map { it.id }, savings, { id -> state.savings.find { it.id == id }?.name ?: "None" }) { savings = it }
        if (state.subjects.isNotEmpty()) Choices("Linked subject", listOf("") + state.subjects.map { it.id }, subject, { id -> state.subjects.find { it.id == id }?.name ?: "None" }) { subject = it }
        NotesField(notes, { notes = it })
        if (g != null) DeleteButton("Delete goal", "\"${g.title}\" and its milestones will be removed.") { vm.deleteGoal(g.id); onClose() }
    }
}

private val Stages = listOf("idea", "planning", "in_progress", "testing", "completed")

@Composable
fun ProjectsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    val actions = LocalActions.current
    val uri = LocalUriHandler.current
    var filter by rememberText("all")
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = state.projects.filter { filter == "all" || it.stage == filter }.sortedBy { if (it.stage == "completed") 9 else -Stages.indexOf(it.stage) }

    AddScreen("New project", if (state.projects.isEmpty()) null else ({ adding = true })) {
        if (state.projects.isEmpty()) {
            item { EmptyState(Icons.Outlined.RocketLaunch, "No projects yet", "Follow a side project from idea to launch.", "Create project") { adding = true } }
            return@AddScreen
        }
        if (state.projects.size > 1) item { FilterRow(listOf("all") + Stages, filter) { filter = it } }
        if (shown.isEmpty()) item { EmptyState(Icons.Outlined.RocketLaunch, "Nothing at this stage", "No projects are in ${Labels.of(filter).lowercase()}.", "Show all") { filter = "all" } }
        items(shown, key = { it.id }) { p ->
            val ms = JsonLists.milestones(p.milestonesJson)
            val stack = JsonLists.strings(p.techStackJson)
            ChromiumCard {
                Box(Modifier.clickable(onClickLabel = "Edit project") { editing = p.id }) {
                    CardHeader(p.title, listOfNotNull(p.deadline?.let { "Due ${Labels.date(it)}" }, stack.joinToString(", ").ifEmpty { null }).joinToString(" · "), Icons.Outlined.RocketLaunch, c.warning) {
                        ChromiumStatusIndicator(Labels.of(p.stage), if (p.stage == "completed") "ok" else "accent")
                    }
                }
                if (ms.isNotEmpty()) {
                    ProgressLine(JsonLists.progress(ms, 0), "${ms.count { it.done }} of ${ms.size} milestones")
                    MilestoneList(ms) { vm.saveProject(p.copy(milestonesJson = JsonLists.encodeMilestones(it)), null) }
                }
                p.githubUrl?.takeIf { it.isNotBlank() }?.let { link ->
                    LinkButton("Open repository", {
                        runCatching { uri.openUri(if (link.startsWith("http")) link else "https://$link") }.onFailure { actions.notify("Couldn't open that link.") }
                    })
                }
            }
        }
    }
    if (adding) ProjectSheet(vm, null) { adding = false }
    state.projects.find { it.id == editing }?.let { ProjectSheet(vm, it) { editing = null } }
}

@Composable
private fun ProjectSheet(vm: LifeOsViewModel, p: ProjectEntity?, onClose: () -> Unit) {
    var title by rememberText(p?.title.orEmpty())
    var stage by rememberText(p?.stage ?: "idea")
    var deadline by rememberText(p?.deadline.orEmpty())
    var stack by rememberText(JsonLists.strings(p?.techStackJson).joinToString(", "))
    var link by rememberText(p?.githubUrl.orEmpty())
    var ms by rememberText(p?.milestonesJson ?: "[]")
    var notes by rememberText(p?.notes.orEmpty())
    FormSheet(if (p == null) "New project" else "Edit project", onClose, "Save project", { requireAll(title.isNotBlank() to "Enter a project name.") }, {
        val now = LifeOsTime.nowIso()
        vm.saveProject((p ?: ProjectEntity(newId(), "", stage, null, null, "[]", "[]", null, false, now, now)).copy(
            title = title.trim(), stage = stage, deadline = deadline.orNull(), githubUrl = link.orNull(),
            techStackJson = JsonLists.encode(JsonLists.split(stack)), milestonesJson = ms, notes = notes.orNull()))
    }) {
        ChromiumTextField(title, { title = it }, "Project name")
        Choices("Stage", withCurrent(Stages, p?.stage), stage) { stage = it }
        DateField("Deadline (optional)", deadline, optional = true) { deadline = it }
        MilestoneList(JsonLists.milestones(ms), true) { ms = JsonLists.encodeMilestones(it) }
        ChromiumTextField(stack, { stack = it }, "Tools or tech", supporting = "Separate with commas")
        ChromiumTextField(link, { link = it }, "Repository link (optional)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        NotesField(notes, { notes = it })
        if (p != null) DeleteButton("Delete project", "\"${p.title}\" will be removed.") { vm.deleteProject(p.id); onClose() }
    }
}

private fun exerciseProgress(done: Int, target: Int) = (done * 100f / target).roundToInt().coerceIn(0, 100)

@Composable
fun CodingScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    AddScreen("Add", if (state.coding.isEmpty()) null else ({ adding = true })) {
        if (state.coding.isEmpty()) item {
            EmptyState(Icons.Outlined.Code, "Track your coding practice", "Add a course, language, skill, or set of exercises.", "Add coding item") { adding = true }
        }
        items(state.coding.sortedBy { it.progressPercent >= 100 }, key = { it.id }) { item ->
            val target = item.targetExercises?.takeIf { it > 0 }
            val done = item.exercisesCompleted ?: 0
            ChromiumCard {
                Box(Modifier.clickable(onClickLabel = "Edit") { editing = item.id }) {
                    CardHeader(item.title, listOfNotNull(Labels.of(item.kind), item.language).joinToString(" · "), Icons.Outlined.Code, c.info) {
                        Icon(Icons.Outlined.Edit, null, tint = c.textMuted, modifier = Modifier.size(20.dp))
                    }
                }
                ProgressLine(item.progressPercent, target?.let { "$done of $it exercises" })
                if (item.progressPercent < 100) ChromiumButton(if (target != null) "Add 1 exercise" else "Add 5%", {
                    vm.saveCoding(if (target != null) item.copy(exercisesCompleted = done + 1, progressPercent = exerciseProgress(done + 1, target))
                    else item.copy(progressPercent = (item.progressPercent + 5).coerceAtMost(100)), null)
                }, Modifier.fillMaxWidth(), filled = false, icon = Icons.Outlined.Add)
            }
        }
    }
    if (adding) CodingSheet(vm, null) { adding = false }
    state.coding.find { it.id == editing }?.let { CodingSheet(vm, it) { editing = null } }
}

@Composable
private fun CodingSheet(vm: LifeOsViewModel, item: CodingItemEntity?, onClose: () -> Unit) {
    var title by rememberText(item?.title.orEmpty())
    var kind by rememberText(item?.kind ?: "course")
    var language by rememberText(item?.language.orEmpty())
    var target by rememberText(item?.targetExercises?.takeIf { it > 0 }?.toString().orEmpty())
    var done by rememberText(item?.exercisesCompleted?.toString().orEmpty())
    var progress by rememberSaveable { mutableIntStateOf(item?.progressPercent ?: 0) }
    var notes by rememberText(item?.notes.orEmpty())
    val t = target.toIntOrNull()?.takeIf { it > 0 }
    val d = done.toIntOrNull() ?: 0
    FormSheet(if (item == null) "Add coding item" else "Edit coding item", onClose, "Save", {
        requireAll(title.isNotBlank() to "Enter a title.", (t == null || d <= t) to "Completed exercises can't exceed the target.")
    }, {
        val now = LifeOsTime.nowIso()
        vm.saveCoding((item ?: CodingItemEntity(newId(), kind, "", null, 0, null, null, null, false, now, now)).copy(
            title = title.trim(), kind = kind, language = language.orNull(), notes = notes.orNull(), targetExercises = t,
            exercisesCompleted = if (t != null) d else done.toIntOrNull(), progressPercent = if (t != null) exerciseProgress(d, t) else progress))
    }) {
        ChromiumTextField(title, { title = it }, "Title")
        Choices("Type", withCurrent(listOf("course", "language", "exercise", "skill"), item?.kind), kind) { kind = it }
        ChromiumTextField(language, { language = it }, "Language (optional)")
        FieldPair({ m -> NumberField(done, { done = it }, "Exercises done", m) }, { m -> NumberField(target, { target = it }, "Target", m) })
        if (t == null) ProgressSlider(progress) { progress = it } else KeyValue("Progress", "${exerciseProgress(d, t)}%")
        NotesField(notes, { notes = it })
        if (item != null) DeleteButton("Delete item", "\"${item.title}\" will be removed.") { vm.deleteCoding(item.id); onClose() }
    }
}
