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

private val WeekDays = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 0 to "Sun")
private fun scheduled(h: HabitEntity?) = JsonLists.strings(h?.scheduledDaysJson).mapNotNull { it.toIntOrNull() }

private fun habitSchedule(h: HabitEntity) = when (h.frequency) {
    "daily" -> "Every day"
    "custom_days" -> WeekDays.filter { it.first in scheduled(h) }.joinToString(", ") { it.second }.ifBlank { "Chosen days" }
    else -> "${h.targetDaysPerWeek}× a week"
}

@Composable
private fun HabitHistory(state: LifeOsUiState, vm: LifeOsViewModel, h: HabitEntity, count: Int) {
    val c = LocalChromium.current
    val logs = state.habitLogs.filter { it.habitId == h.id }.associate { it.date to it.status }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ((count - 1) downTo 0).map { PlannerMath.addDays(state.today, -it.toLong()) }.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { d ->
                    val s = logs[d]
                    val bg = when (s) { "completed" -> c.success; "skipped" -> c.soft(c.warning); else -> c.elevated }
                    val fg = when (s) { "completed" -> c.accentForeground; "skipped" -> c.warning; else -> c.textSecondary }
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(bg)
                            .then(if (d == state.today) Modifier.border(2.dp, c.accent, RoundedCornerShape(10.dp)) else Modifier)
                            .clickable(role = Role.Checkbox) { vm.setHabitLog(h, d, if (s == "completed") null else "completed") }
                            .clearAndSetSemantics { contentDescription = "${h.name}, ${Labels.dayDate(d)}, ${s ?: "not done"}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (count == 7) Labels.weekday(d).take(2) else d.takeLast(2).trimStart('0'), color = fg, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun HabitsScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var adding by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val archived = state.allHabits.filter { it.archived }

    AddScreen("New habit", if (state.habits.isEmpty()) null else ({ adding = true })) {
        if (state.habits.isEmpty()) item {
            EmptyState(Icons.Outlined.LocalFireDepartment, "Build your first habit", "Pick something small you want to do regularly and track your streak.", "Create habit") { adding = true }
        }
        items(state.habits, key = { it.id }) { h ->
            val s = state.habitStats(h)
            ChromiumCard {
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open details") { open = h.id }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        CardHeader(h.name, "${habitSchedule(h)} · ${s.weeklyCompleted}/${s.weeklyTarget} in 7 days", Icons.Outlined.LocalFireDepartment, c.warning)
                    }
                    if (s.currentStreak > 0) ChromiumStatusIndicator("${s.currentStreak}-day streak", "warn")
                }
                HabitHistory(state, vm, h, 7)
                FieldPair(
                    { m ->
                        val done = s.todayStatus == "completed"
                        ChromiumButton(if (done) "Done today" else "Mark done", { vm.toggleHabit(h, done) }, m, filled = !done, icon = Icons.Outlined.Check)
                    },
                    { m ->
                        val skipped = s.todayStatus == "skipped"
                        ChromiumButton(if (skipped) "Skipped" else "Skip today", { vm.setHabitLog(h, state.today, if (skipped) null else "skipped") }, m, filled = false)
                    },
                )
            }
        }
        if (state.habits.isNotEmpty()) item { Caption("Skipping keeps your streak. Tap a past day to fill it in.", Modifier.padding(horizontal = 4.dp)) }
        if (archived.isNotEmpty()) item {
            Section("Archived") { Rows(archived) { h -> ListRow(h.name, habitSchedule(h)) { LinkButton("Restore", { vm.saveHabit(h.copy(archived = false), "Habit restored") }) } } }
        }
    }
    state.habits.find { it.id == open }?.let { h ->
        val s = state.habitStats(h)
        AppSheet(h.name, { open = null }) {
            StatRow("Streak" to Labels.count(s.currentStreak, "day"), "Best" to Labels.count(s.longestStreak, "day"),
                "Total" to state.habitLogs.count { it.habitId == h.id && it.status == "completed" }.toString())
            FieldLabel("Last 4 weeks")
            HabitHistory(state, vm, h, 28)
            h.notes?.let { Body(it) }
            FieldPair(
                { m -> ChromiumButton("Edit", { open = null; editing = h.id }, m) },
                { m -> ChromiumButton("Archive", { open = null; vm.saveHabit(h.copy(archived = true), "Habit archived") }, m, filled = false) },
            )
            DeleteButton("Delete habit", "${h.name} and all of its history will be removed. Archive it to keep the history.") { vm.deleteHabit(h.id); open = null }
        }
    }
    if (adding) HabitSheet(state, vm, null) { adding = false }
    state.habits.find { it.id == editing }?.let { HabitSheet(state, vm, it) { editing = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitSheet(state: LifeOsUiState, vm: LifeOsViewModel, h: HabitEntity?, onClose: () -> Unit) {
    var name by rememberText(h?.name.orEmpty())
    var frequency by rememberText(h?.frequency ?: "daily")
    var target by rememberSaveable { mutableIntStateOf(if (h?.frequency == "weekly") h.targetDaysPerWeek.coerceIn(1, 7) else 3) }
    var picked by rememberSaveable { mutableStateOf(ArrayList(scheduled(h))) }
    var notes by rememberText(h?.notes.orEmpty())
    FormSheet(if (h == null) "New habit" else "Edit habit", onClose, "Save habit", {
        requireAll(name.isNotBlank() to "Enter a habit name.", (frequency != "custom_days" || picked.isNotEmpty()) to "Choose at least one day.")
    }, {
        val now = LifeOsTime.nowIso()
        val base = h ?: HabitEntity(newId(), "", "Personal", frequency, 7, null, null, null, false, false, now, now)
        vm.saveHabit(base.copy(
            name = name.trim(), frequency = frequency, notes = notes.orNull(),
            targetDaysPerWeek = when (frequency) { "daily" -> 7; "custom_days" -> picked.size; else -> target },
            scheduledDaysJson = if (frequency == "custom_days") picked.sorted().joinToString(",", "[", "]") else null,
        ))
    }) {
        ChromiumTextField(name, { name = it }, "Habit name")
        Choices("How often", withCurrent(listOf("daily", "weekly", "custom_days"), h?.frequency), frequency, { if (it == "weekly") "Times per week" else Labels.of(it) }) { frequency = it }
        if (frequency == "weekly") SliderField("Days per week", "$target", target.toFloat(), 1f..7f, 5) { target = it.roundToInt() }
        if (frequency == "custom_days") FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WeekDays.forEach { (n, label) -> ChromiumChip(label, n in picked, { picked = ArrayList(if (n in picked) picked - n else picked + n) }) }
        }
        NotesField(notes, { notes = it })
    }
}

private val Moods = listOf("calm", "energized", "focused", "neutral", "tired", "stressed")

private fun moodTone(mood: String) = when (mood) {
    "calm", "energized" -> "ok"
    "focused" -> "info"
    "tired" -> "warn"
    "stressed" -> "bad"
    else -> "muted"
}

@Composable
fun JournalScreen(state: LifeOsUiState, vm: LifeOsViewModel) {
    val c = LocalChromium.current
    var query by rememberText("")
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val export = rememberTextSaver("text/markdown") { vm.journalMarkdown() }
    val rows = state.journal.filter { e ->
        query.isBlank() || listOfNotNull(e.title, e.content, e.mood, JsonLists.strings(e.tagsJson).joinToString(" ")).any { it.contains(query, true) }
    }
    AddScreen("Write", if (state.journal.isEmpty()) null else ({ adding = true })) {
        if (state.journal.isEmpty()) {
            item { EmptyState(Icons.Outlined.EditNote, "Your journal is empty", "Write a few lines about your day. Entries stay on this phone.", "Write first entry") { adding = true } }
            return@AddScreen
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ChromiumSearchBar(query, { query = it }, "Search entries") }
                IconAction(Icons.Outlined.FileDownload, "Export journal", { export("life-os-journal.md") })
            }
        }
        if (rows.isEmpty()) item { EmptyState(Icons.Outlined.SearchOff, "No matches", "No entries mention \"$query\".", "Clear search") { query = "" } }
        items(rows, key = { it.id }) { e ->
            ChromiumCard(onClick = { editing = e.id }, spacing = 6.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Caption(Labels.relative(e.date, state.today) + if (e.reflectionType != "daily") " · ${Labels.of(e.reflectionType)} reflection" else "", Modifier.weight(1f))
                    e.mood?.takeIf { it.isNotBlank() }?.let { ChromiumStatusIndicator(Labels.of(it), moodTone(it)) }
                }
                e.title?.takeIf { it.isNotBlank() }?.let { Title(it) }
                Body(e.content, color = c.textSecondary, maxLines = 4)
                val tags = JsonLists.strings(e.tagsJson)
                if (tags.isNotEmpty()) Caption(tags.joinToString("  ") { "#$it" }, color = c.accent, maxLines = 1)
            }
        }
    }
    if (adding) JournalSheet(state, vm, null) { adding = false }
    state.journal.find { it.id == editing }?.let { JournalSheet(state, vm, it) { editing = null } }
}

@Composable
fun JournalSheet(state: LifeOsUiState, vm: LifeOsViewModel, e: JournalEntryEntity?, onClose: () -> Unit) {
    var content by rememberText(e?.content.orEmpty())
    var title by rememberText(e?.title.orEmpty())
    var mood by rememberText(e?.mood.orEmpty())
    var date by rememberText(e?.date ?: state.today)
    var gratitude by rememberText(JsonLists.strings(e?.gratitudeJson).joinToString("\n"))
    var wins by rememberText(JsonLists.strings(e?.achievementsJson).joinToString("\n"))
    var tags by rememberText(JsonLists.strings(e?.tagsJson).joinToString(", "))
    var more by rememberSaveable { mutableStateOf(gratitude.isNotEmpty() || wins.isNotEmpty() || tags.isNotEmpty()) }
    fun lines(s: String) = JsonLists.encode(JsonLists.split(s, '\n'))
    FormSheet(if (e == null) "New entry" else "Edit entry", onClose, "Save entry", { requireAll(content.isNotBlank() to "Write something first.") }, {
        val now = LifeOsTime.nowIso()
        val base = e ?: JournalEntryEntity(newId(), date, null, "", null, "[]", "[]", null, "{}", "[]", "daily", false, now, now)
        vm.saveJournal(base.copy(content = content.trim(), title = title.orNull(), mood = mood.orNull(), date = date,
            gratitudeJson = lines(gratitude), achievementsJson = lines(wins), tagsJson = JsonLists.encode(JsonLists.split(tags))))
    }) {
        ChromiumTextField(content, { content = it }, "What's on your mind?", singleLine = false, minLines = 5)
        Choices("Mood", withCurrent(Moods, e?.mood), mood) { mood = if (mood == it) "" else it }
        ChromiumTextField(title, { title = it }, "Title (optional)")
        DateField("Date", date) { date = it }
        if (!more) LinkButton("Add gratitude, wins, and tags", { more = true }) else {
            NotesField(gratitude, { gratitude = it }, "Grateful for (one per line)")
            NotesField(wins, { wins = it }, "Wins (one per line)")
            ChromiumTextField(tags, { tags = it }, "Tags", supporting = "Separate with commas")
        }
        if (e != null) DeleteButton("Delete entry", "This entry will be permanently removed.") { vm.deleteJournal(e.id); onClose() }
    }
}
