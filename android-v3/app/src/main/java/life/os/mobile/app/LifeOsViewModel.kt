package life.os.mobile.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.Money
import life.os.mobile.core.data.BackupExporter
import life.os.mobile.core.data.BackupImporter
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.data.SearchSnapshot
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.database.CodingItemEntity
import life.os.mobile.core.database.GoalEntity
import life.os.mobile.core.database.HabitEntity
import life.os.mobile.core.database.HabitLogEntity
import life.os.mobile.core.database.JarvisMessageEntity
import life.os.mobile.core.database.JournalEntryEntity
import life.os.mobile.core.database.LearningNodeEntity
import life.os.mobile.core.database.PreferencesEntity
import life.os.mobile.core.database.ProjectEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.SubjectEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.database.WorkDayEntity
import life.os.mobile.core.designsystem.LifeOsThemes
import javax.inject.Inject

data class LifeOsUiState(
    val ready: Boolean = false,
    val prefs: PreferencesEntity? = null,
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val tasks: List<TaskEntity> = emptyList(),
    val habits: List<HabitEntity> = emptyList(),
    val habitLogs: List<HabitLogEntity> = emptyList(),
    val journal: List<JournalEntryEntity> = emptyList(),
    val jarvis: List<JarvisMessageEntity> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val savings: List<SavingsGoalEntity> = emptyList(),
    val subjects: List<SubjectEntity> = emptyList(),
    val nodes: List<LearningNodeEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val coding: List<CodingItemEntity> = emptyList(),
    val timer: ActiveTimerEntity? = null,
    val workDays: List<WorkDayEntity> = emptyList(),
    val outboxCount: Int = 0,
    val today: String = "",
    val error: String? = null,
    val importMessage: String? = null,
)

private data class CoreSnapshot(
    val prefs: PreferencesEntity?,
    val accounts: List<AccountEntity>,
    val transactions: List<TransactionEntity>,
    val tasks: List<TaskEntity>,
    val habits: List<HabitEntity>,
)

private data class GrowthSnapshot(
    val journal: List<JournalEntryEntity>,
    val jarvis: List<JarvisMessageEntity>,
    val goals: List<GoalEntity>,
    val savings: List<SavingsGoalEntity>,
    val subjects: List<SubjectEntity>,
)

private data class ExtraSnapshot(
    val nodes: List<LearningNodeEntity>,
    val projects: List<ProjectEntity>,
    val coding: List<CodingItemEntity>,
    val timer: ActiveTimerEntity?,
    val workDays: List<WorkDayEntity>,
)

@HiltViewModel
class LifeOsViewModel @Inject constructor(
    private val repository: LifeOsRepository,
    private val importer: BackupImporter,
    private val exporter: BackupExporter,
) : ViewModel() {
    private val conversationId = "default"
    private val importMessage = MutableStateFlow<String?>(null)
    private val bootError = MutableStateFlow<String?>(null)

    private val core = combine(
        repository.preferences,
        repository.accounts,
        repository.transactions,
        repository.tasks,
        repository.habits,
    ) { prefs, accounts, transactions, tasks, habits ->
        CoreSnapshot(prefs, accounts, transactions, tasks, habits)
    }

    private val growth = combine(
        repository.journal,
        repository.jarvis(conversationId),
        repository.goals,
        repository.savings,
        repository.subjects,
    ) { journal, jarvis, goals, savings, subjects ->
        GrowthSnapshot(journal, jarvis, goals, savings, subjects)
    }

    private val extra = combine(
        repository.nodes,
        repository.projects,
        repository.coding,
        repository.timer,
        repository.workDays,
    ) { nodes, projects, coding, timer, workDays ->
        ExtraSnapshot(nodes, projects, coding, timer, workDays)
    }

    val state: StateFlow<LifeOsUiState> = combine(
        combine(core, growth, extra, repository.habitLogs, repository.outboxCount) { coreSnap, growthSnap, extraSnap, logs, outbox ->
            LifeOsUiState(
                ready = coreSnap.prefs != null,
                prefs = coreSnap.prefs,
                accounts = coreSnap.accounts,
                transactions = coreSnap.transactions,
                tasks = coreSnap.tasks,
                habits = coreSnap.habits,
                habitLogs = logs,
                journal = growthSnap.journal,
                jarvis = growthSnap.jarvis,
                goals = growthSnap.goals,
                savings = growthSnap.savings,
                subjects = growthSnap.subjects,
                nodes = extraSnap.nodes,
                projects = extraSnap.projects,
                coding = extraSnap.coding,
                timer = extraSnap.timer,
                workDays = extraSnap.workDays,
                outboxCount = outbox,
                today = LifeOsTime.todayIso(coreSnap.prefs?.timezone ?: "Asia/Kolkata"),
            )
        },
        importMessage,
        bootError,
    ) { snapshot, imported, error ->
        snapshot.copy(importMessage = imported, error = error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LifeOsUiState())

    init {
        viewModelScope.launch {
            runCatching { repository.initialize() }
                .onFailure { bootError.value = it.message ?: "Could not open local database." }
        }
    }

    fun completeOnboarding(name: String, style: String) = viewModelScope.launch {
        val spec = LifeOsThemes.spec(style)
        repository.updatePreferences {
            it.copy(
                profileName = name.ifBlank { "Explorer" },
                visualStyle = style,
                theme = if (spec.mode == "system") "system" else spec.mode,
                onboardingCompleted = true,
            )
        }
    }

    fun addTask(title: String) = viewModelScope.launch {
        val today = state.value.today.ifBlank { LifeOsTime.todayIso("Asia/Kolkata") }
        if (title.isNotBlank()) repository.addTask(title, today)
    }

    fun toggleTask(task: TaskEntity) = viewModelScope.launch { repository.toggleTask(task) }

    fun addHabit(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) repository.addHabit(name)
    }

    fun toggleHabit(habit: HabitEntity, completed: Boolean) = viewModelScope.launch {
        val today = state.value.today.ifBlank { LifeOsTime.todayIso("Asia/Kolkata") }
        repository.toggleHabit(habit, today, completed)
    }

    fun addJournal(content: String) = viewModelScope.launch {
        if (content.isNotBlank()) repository.addJournal(content, state.value.today)
    }

    fun addGoal(title: String) = viewModelScope.launch {
        if (title.isNotBlank()) repository.addGoal(title)
    }

    fun addSavings(name: String, target: String) = viewModelScope.launch {
        val minor = Money.parseToMinor(target)
        if (name.isNotBlank() && minor > 0) repository.addSavingsGoal(name, minor)
    }

    fun addSubject(name: String) = viewModelScope.launch {
        if (name.isNotBlank()) repository.addSubject(name)
    }

    fun addProject(title: String) = viewModelScope.launch {
        if (title.isNotBlank()) repository.addProject(title)
    }

    fun addCoding(title: String) = viewModelScope.launch {
        if (title.isNotBlank()) repository.addCoding(title)
    }

    fun markWork(status: String) = viewModelScope.launch {
        repository.markWorkDay(state.value.today, status)
    }

    fun startFocus() = viewModelScope.launch { repository.startTimer() }
    fun pauseFocus() = viewModelScope.launch { repository.pauseTimer() }
    fun stopFocus() = viewModelScope.launch { repository.stopTimer(state.value.today) }

    fun addMoney(type: String, amount: String, category: String, description: String) = viewModelScope.launch {
        val minor = Money.parseToMinor(amount)
        val accountId = state.value.accounts.firstOrNull()?.id ?: return@launch
        if (minor > 0) {
            repository.addTransaction(type, minor, accountId, category, description, state.value.today)
        }
    }

    fun setAppearance(theme: String? = null, style: String? = null) = viewModelScope.launch {
        repository.updatePreferences {
            val nextStyle = style ?: it.visualStyle
            val spec = LifeOsThemes.spec(nextStyle)
            it.copy(
                theme = theme ?: if (style != null && spec.mode != "system") spec.mode else it.theme,
                visualStyle = nextStyle,
            )
        }
    }

    fun sendJarvis(text: String) = viewModelScope.launch {
        val question = text.trim()
        if (question.isEmpty()) return@launch
        repository.addJarvisMessage(conversationId, "user", question)
        repository.addJarvisMessage(conversationId, "assistant", localJarvisAnswer(question))
    }

    fun newJarvisConversation() = viewModelScope.launch {
        repository.clearJarvis(conversationId)
        repository.addJarvisMessage(conversationId, "assistant", localBriefing())
    }

    fun importBackup(raw: String) = viewModelScope.launch {
        runCatching { importer.importJson(raw) }
            .onSuccess { report ->
                repository.refreshWidget()
                importMessage.value = "Imported ${report.imported.values.sum()} records. Rejected ${report.rejected}."
            }
            .onFailure { importMessage.value = it.message ?: "Import failed." }
    }

    suspend fun exportBackup(): String = exporter.exportJson()

    suspend fun search(query: String): SearchSnapshot {
        repository.rememberSearch(query)
        return repository.snapshotForSearch()
    }

    fun localBriefing(): String {
        val today = state.value.today
        val open = state.value.tasks.count { it.date == today && it.status != "done" }
        val spent = state.value.transactions.filter { it.date == today && it.type == "expense" }.sumOf { it.amountMinor }
        val currency = state.value.prefs?.currency ?: "INR"
        val habitsDone = state.value.habitLogs.count { it.date == today && it.status == "completed" }
        return "Local briefing for $today: $open open tasks, ${Money.format(spent, currency)} spent, $habitsDone of ${state.value.habits.size} habits done. Cloud JARVIS is not connected in this V3 build."
    }

    private fun localJarvisAnswer(question: String): String {
        val q = question.lowercase()
        val today = state.value.today
        val spent = state.value.transactions
            .filter { it.date == today && it.type == "expense" && !it.isDemo }
            .sumOf { it.amountMinor }
        val currency = state.value.prefs?.currency ?: "INR"
        val openTasks = state.value.tasks.count { it.date == today && it.status != "done" }
        return when {
            "brief" in q || "today" in q -> localBriefing()
            "spend" in q || "spent" in q || "expense" in q ->
                "You have spent ${Money.format(spent, currency)} today from the local ledger."
            "task" in q ->
                "You have $openTasks open task${if (openTasks == 1) "" else "s"} today."
            "habit" in q ->
                "You have ${state.value.habits.size} active habits in this V3 workspace."
            "goal" in q ->
                "You have ${state.value.goals.size} active goals saved locally."
            "save" in q || "saving" in q ->
                "You have ${state.value.savings.size} savings goals on this phone."
            "work" in q -> {
                val day = state.value.workDays.find { it.id == today }
                if (day == null) "No work day is marked for today yet." else "Today is marked ${day.status}."
            }
            "focus" in q || "study" in q ->
                "The local focus timer is ${state.value.timer?.status ?: "idle"}."
            else ->
                "I can answer from this phone's local LifeOS data. Cloud JARVIS is not connected in this V3 build yet. Try asking about spending, tasks, habits, goals, savings, work, or focus."
        }
    }
}
