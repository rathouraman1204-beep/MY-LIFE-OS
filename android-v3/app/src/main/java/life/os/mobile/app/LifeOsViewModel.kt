package life.os.mobile.app

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import life.os.mobile.core.common.CsvLedger
import life.os.mobile.core.common.ExpenseText
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.Money
import life.os.mobile.core.data.BackupExporter
import life.os.mobile.core.data.BackupImporter
import life.os.mobile.core.data.LifeOsRepository
import life.os.mobile.core.data.SearchSnapshot
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.database.BudgetEntity
import life.os.mobile.core.database.CodingItemEntity
import life.os.mobile.core.database.GoalEntity
import life.os.mobile.core.database.HabitEntity
import life.os.mobile.core.database.HabitLogEntity
import life.os.mobile.core.database.JarvisMessageEntity
import life.os.mobile.core.database.JournalEntryEntity
import life.os.mobile.core.database.LearningNodeEntity
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.LoanPaymentEntity
import life.os.mobile.core.database.PreferencesEntity
import life.os.mobile.core.database.ProjectEntity
import life.os.mobile.core.database.SavingsContributionEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.SearchHistoryEntity
import life.os.mobile.core.database.StudySessionEntity
import life.os.mobile.core.database.SubjectEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.database.WorkDayEntity
import life.os.mobile.core.database.WorkSettingsEntity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import life.os.mobile.core.common.DailyLogic
import life.os.mobile.core.prefs.DevicePreferences
import life.os.mobile.core.prefs.DevicePrefs
import life.os.mobile.core.work.OutboxWorker
import javax.inject.Inject

data class LifeOsUiState(
    val ready: Boolean = false,
    val prefs: PreferencesEntity? = null,
    val device: DevicePrefs = DevicePrefs(),
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val tasks: List<TaskEntity> = emptyList(),
    val habits: List<HabitEntity> = emptyList(),
    val allHabits: List<HabitEntity> = emptyList(),
    val allAccounts: List<AccountEntity> = emptyList(),
    val habitLogs: List<HabitLogEntity> = emptyList(),
    val journal: List<JournalEntryEntity> = emptyList(),
    val jarvis: List<JarvisMessageEntity> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val savings: List<SavingsGoalEntity> = emptyList(),
    val contributions: List<SavingsContributionEntity> = emptyList(),
    val subjects: List<SubjectEntity> = emptyList(),
    val nodes: List<LearningNodeEntity> = emptyList(),
    val projects: List<ProjectEntity> = emptyList(),
    val coding: List<CodingItemEntity> = emptyList(),
    val timer: ActiveTimerEntity? = null,
    val studySessions: List<StudySessionEntity> = emptyList(),
    val workDays: List<WorkDayEntity> = emptyList(),
    val workSettings: WorkSettingsEntity? = null,
    val budgets: List<BudgetEntity> = emptyList(),
    val loans: List<LoanEntity> = emptyList(),
    val loanPayments: List<LoanPaymentEntity> = emptyList(),
    val recentSearches: List<SearchHistoryEntity> = emptyList(),
    val outboxCount: Int = 0,
    val today: String = "",
    val error: String? = null,
    val importMessage: String? = null,
    val jarvisThinking: Boolean = false,
)

data class Notice(val message: String, val undo: (() -> Unit)? = null)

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

private data class FinanceSnapshot(
    val budgets: List<BudgetEntity>,
    val loans: List<LoanEntity>,
    val contributions: List<SavingsContributionEntity>,
    val sessions: List<StudySessionEntity>,
    val searches: List<SearchHistoryEntity>,
)

@HiltViewModel
class LifeOsViewModel @Inject constructor(
    private val repository: LifeOsRepository,
    private val importer: BackupImporter,
    private val exporter: BackupExporter,
    private val devicePreferences: DevicePreferences,
    private val cloudSession: life.os.mobile.core.cloud.CloudSession,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val conversationId = "default"
    private val importMessage = MutableStateFlow<String?>(null)
    private val jarvisThinking = MutableStateFlow(false)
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

    private val finance = combine(
        repository.budgets,
        repository.loans,
        repository.contributions,
        repository.studySessions,
        repository.recentSearches,
    ) { budgets, loans, contributions, sessions, searches ->
        FinanceSnapshot(budgets, loans, contributions, sessions, searches)
    }

    val state: StateFlow<LifeOsUiState> = combine(
        combine(core, growth, extra, finance, repository.habitLogs) { coreSnap, growthSnap, extraSnap, financeSnap, logs ->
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
                budgets = financeSnap.budgets,
                loans = financeSnap.loans,
                contributions = financeSnap.contributions,
                studySessions = financeSnap.sessions,
                recentSearches = financeSnap.searches,
                today = LifeOsTime.todayIso(coreSnap.prefs?.timezone ?: "Asia/Kolkata"),
            )
        },
        combine(repository.outboxCount, repository.allHabits, repository.workSettings, devicePreferences.flow, importMessage) { outbox, allHabits, workSettings, device, imported ->
            Triple(outbox, allHabits, Triple(workSettings, device, imported))
        },
        combine(bootError, repository.loanPayments, repository.allAccounts, jarvisThinking) { error, payments, allAccounts, thinking ->
            Triple(error, payments, Triple(allAccounts, thinking, Unit))
        },
    ) { snapshot, extras, boot ->
        snapshot.copy(
            outboxCount = extras.first,
            allHabits = extras.second,
            allAccounts = boot.third.first,
            workSettings = extras.third.first,
            device = extras.third.second,
            importMessage = extras.third.third,
            loanPayments = boot.second,
            error = boot.first,
            jarvisThinking = boot.third.second,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LifeOsUiState())

    private val noticeChannel = Channel<Notice>(Channel.BUFFERED)
    val notices = noticeChannel.receiveAsFlow()

    fun notify(message: String, undo: (() -> Unit)? = null) {
        noticeChannel.trySend(Notice(message, undo))
    }

    /** Runs a write and reports the outcome to the user. */
    private fun write(done: String? = null, block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
            if (done != null) notify(done)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            notify("Could not save that change. ${e.message.orEmpty()}".trim())
        }
    }

    init { boot() }

    fun boot() {
        bootError.value = null
        viewModelScope.launch {
            runCatching {
                repository.initialize()
                OutboxWorker.enqueue(context)
                life.os.mobile.core.work.ReminderWorker.enqueue(context)
            }.onFailure { bootError.value = it.message ?: "Could not open local database." }
        }
    }

    fun completeOnboarding(name: String, style: String) = viewModelScope.launch {
        val mode = if (style in setOf("light", "dark", "system")) style else "dark"
        repository.updatePreferences {
            it.copy(
                profileName = name.trim().ifBlank { "Explorer" },
                visualStyle = "classic",
                theme = mode,
                onboardingCompleted = true,
            )
        }
    }

    fun addTask(
        title: String,
        date: String? = null,
        start: String? = null,
        end: String? = null,
        recurrence: String = "none",
        category: String = "Personal",
        priority: String = "medium",
        notes: String? = null,
    ) = viewModelScope.launch {
        val day = date ?: state.value.today.ifBlank { LifeOsTime.todayIso("Asia/Kolkata") }
        if (title.isBlank() || !life.os.mobile.core.common.InputRules.isoDate(day)) return@launch
        if (!life.os.mobile.core.common.InputRules.clock(start.orEmpty()) || !life.os.mobile.core.common.InputRules.clock(end.orEmpty())) return@launch
        repository.addTask(title, day, category, start, end, recurrence, notes, priority)
        val copies = when (recurrence) {
            "daily" -> (1..13).map { life.os.mobile.core.common.PlannerMath.addDays(day, it.toLong()) }
            "weekly" -> (1..8).map { life.os.mobile.core.common.PlannerMath.addDays(day, it * 7L) }
            else -> emptyList()
        }
        copies.forEach { next ->
            repository.addTask(title, next, category, start, end, recurrence, notes, priority)
        }
    }

    fun createTask(task: TaskEntity) = write {
        val offsets = when (task.recurrence) {
            "daily" -> (1..13).map { it.toLong() }
            "weekly" -> (1..8).map { it * 7L }
            else -> emptyList()
        }
        repository.saveTask(task)
        offsets.forEach { n ->
            val d = life.os.mobile.core.common.PlannerMath.addDays(task.date, n)
            repository.saveTask(task.copy(id = life.os.mobile.core.common.newId(), date = d, dueDate = d))
        }
        notify(if (offsets.isEmpty()) "Task added" else "${offsets.size + 1} repeating tasks added")
    }

    fun saveTask(task: TaskEntity, done: String? = "Task saved") = write(done) { repository.saveTask(task) }
    fun moveTasks(tasks: List<TaskEntity>, date: String) = write("Moved ${life.os.mobile.core.common.Labels.count(tasks.size, "task")}") {
        tasks.forEach { repository.saveTask(it.copy(date = date, dueDate = if (it.dueDate == it.date) date else it.dueDate)) }
    }
    fun deleteTask(id: String) = write {
        val old = state.value.tasks.find { it.id == id }
        repository.deleteTask(id)
        notify("Task deleted", old?.let { t -> { write { repository.saveTask(t) } } })
    }
    fun toggleTask(task: TaskEntity) = viewModelScope.launch { repository.toggleTask(task) }

    fun addHabit(name: String, frequency: String = "daily") = viewModelScope.launch { if (name.isNotBlank()) repository.addHabit(name, frequency) }
    fun deleteHabit(id: String) = write("Habit deleted") { repository.deleteHabit(id) }
    fun saveHabit(habit: HabitEntity, done: String = "Habit saved") = write(done) { repository.saveHabit(habit) }
    fun setHabitLog(habit: HabitEntity, date: String, status: String?) = write {
        when (status) {
            "completed" -> repository.toggleHabit(habit, date, false)
            "skipped" -> repository.skipHabit(habit, date)
            else -> repository.toggleHabit(habit, date, true)
        }
    }
    fun skipHabit(habit: HabitEntity) = viewModelScope.launch {
        repository.skipHabit(habit, state.value.today.ifBlank { LifeOsTime.todayIso("Asia/Kolkata") })
    }

    fun toggleHabit(habit: HabitEntity, completed: Boolean) = viewModelScope.launch {
        repository.toggleHabit(habit, state.value.today.ifBlank { LifeOsTime.todayIso("Asia/Kolkata") }, completed)
    }

    fun addJournal(content: String, mood: String? = null, tags: String = "", title: String? = null, date: String = state.value.today) = viewModelScope.launch {
        if (content.isNotBlank() && life.os.mobile.core.common.InputRules.isoDate(date)) {
            val tagsJson = tags.split(",").map { it.trim() }.filter { it.isNotBlank() }
                .joinToString(prefix = "[", postfix = "]") { "\"$it\"" }
            repository.addJournal(content, date, title = title?.ifBlank { null }, mood = mood, tagsJson = if (tags.isBlank()) "[]" else tagsJson)
        }
    }

    fun saveJournal(entry: JournalEntryEntity) = write("Entry saved") { repository.saveJournal(entry) }
    fun deleteJournal(id: String) = write("Entry deleted") { repository.deleteJournal(id) }

    fun addGoal(title: String, horizon: String = "yearly", targetDate: String = "", linkedSavingsGoalId: String? = null) = viewModelScope.launch {
        if (title.isNotBlank()) repository.addGoal(title, horizon, targetDate.ifBlank { null }, linkedSavingsGoalId)
    }
    fun saveGoal(goal: GoalEntity, done: String? = "Goal saved") = write(done) { repository.saveGoal(goal) }
    fun deleteGoal(id: String, done: String? = "Goal deleted") = write(done) { repository.deleteGoal(id) }

    fun addSavings(name: String, target: String, monthly: String = "", targetDate: String = "", category: String = "General", saved: String = "") = viewModelScope.launch {
        val minor = Money.parseToMinor(target)
        if (name.isNotBlank() && minor > 0) {
            repository.addSavingsGoal(name, minor, Money.parseToMinor(monthly), targetDate, category, Money.parseToMinor(saved))
        }
    }

    fun contributeSavings(goalId: String, amount: String) = viewModelScope.launch {
        val minor = Money.parseToMinor(amount)
        if (goalId.isNotBlank() && minor > 0) repository.contributeToSavings(goalId, minor, state.value.today)
    }

    fun withdrawSavings(goalId: String, amount: String) = viewModelScope.launch {
        val minor = Money.parseToMinor(amount)
        if (goalId.isNotBlank() && minor > 0) repository.withdrawFromSavings(goalId, minor, state.value.today)
    }

    fun deleteSavings(id: String) = write("Savings goal deleted") { repository.deleteSavings(id) }
    fun saveSavings(goal: SavingsGoalEntity) = write("Savings goal saved") { repository.saveSavings(goal) }

    fun addSubject(name: String) = viewModelScope.launch { if (name.isNotBlank()) repository.addSubject(name) }
    fun saveSubject(subject: SubjectEntity, done: String? = "Subject saved") = write(done) { repository.saveSubject(subject) }
    fun addLearningNode(subjectId: String, title: String, parentId: String? = null, level: String = "topic") = viewModelScope.launch {
        if (title.isNotBlank()) repository.addLearningNode(subjectId, title, parentId, level)
    }

    fun addProject(title: String) = viewModelScope.launch { if (title.isNotBlank()) repository.addProject(title) }
    fun saveProject(project: ProjectEntity, done: String? = "Project saved") = write(done) { repository.saveProject(project) }
    fun deleteProject(id: String, done: String? = "Project deleted") = write(done) { repository.deleteProject(id) }
    fun addCoding(title: String) = viewModelScope.launch { if (title.isNotBlank()) repository.addCoding(title) }
    fun saveCoding(item: CodingItemEntity, done: String? = "Saved") = write(done) { repository.saveCoding(item) }
    fun deleteCoding(id: String, done: String? = "Deleted") = write(done) { repository.deleteCoding(id) }
    fun saveLearningNode(node: life.os.mobile.core.database.LearningNodeEntity, done: String? = "Topic saved") = write(done) { repository.saveLearningNode(node) }
    fun deleteLearningNode(id: String, done: String? = "Topic deleted") = write(done) { repository.deleteLearningNode(id) }

    /** One-tap attendance that keeps any times and notes already on that day. */
    fun markWork(status: String, date: String = state.value.today) = write {
        val existing = state.value.workDays.find { it.id == date }
        val mapped = if (status == "half") "worked" else status
        val keepTimes = mapped == "worked"
        repository.saveWorkDay(
            date, mapped, if (status == "half") 0.5 else 1.0,
            existing?.startTime.takeIf { keepTimes }, existing?.endTime.takeIf { keepTimes },
            if (keepTimes) existing?.breakMinutes ?: 0 else 0, existing?.notes.orEmpty(),
        )
        notify("${life.os.mobile.core.common.Labels.relative(date, state.value.today)}: ${life.os.mobile.core.common.Labels.of(status)}") {
            write {
                if (existing == null) repository.deleteWorkDay(date)
                else repository.saveWorkDay(date, existing.status, existing.units, existing.startTime, existing.endTime, existing.breakMinutes, existing.notes)
            }
        }
    }

    fun saveWorkDay(date: String, status: String, units: Double, start: String, end: String, breakMinutes: Int, notes: String) = write("Attendance saved") {
        repository.saveWorkDay(date, status, units, start, end, breakMinutes, notes)
    }

    fun deleteWorkDay(date: String) = write("Attendance cleared") { repository.deleteWorkDay(date) }

    fun savePay(rule: life.os.mobile.core.common.PayRule, annualLeave: Double?) = write("Pay settings saved") {
        val old = state.value.workSettings?.payRuleJson
        // Keep fields V2 stored alongside the rule, such as currency.
        val json = runCatching { org.json.JSONObject(old ?: "{}") }.getOrDefault(org.json.JSONObject())
        val fresh = org.json.JSONObject(life.os.mobile.core.common.WorkPay.encode(rule))
        fresh.keys().forEach { json.put(it, fresh.get(it)) }
        if (!json.has("currency")) json.put("currency", state.value.prefs?.currency ?: "INR")
        repository.saveWorkSettings(WorkSettingsEntity(payRuleJson = json.toString(), annualPaidLeaveDays = annualLeave, updatedAt = LifeOsTime.nowIso()))
    }

    fun recordMonthSalary(month: String, amountMinor: Long, received: Boolean, expectedMinor: Long, accountId: String) =
        write(if (received) "Salary marked received" else "Expected salary saved") {
            val day = life.os.mobile.core.common.WorkPay.parse(state.value.workSettings?.payRuleJson)?.paymentDay ?: 1
            repository.recordSalary(amountMinor, "$month-01", received, expectedMinor, accountId, day)
        }
    fun saveWorkSettings(payRuleJson: String) = viewModelScope.launch {
        repository.saveWorkSettings(WorkSettingsEntity(payRuleJson = payRuleJson, annualPaidLeaveDays = state.value.workSettings?.annualPaidLeaveDays, updatedAt = LifeOsTime.nowIso()))
    }

    fun savePayRule(basis: String, salary: String, paidDays: String, paymentDay: String = "1") = viewModelScope.launch {
        val rule = life.os.mobile.core.common.PayRule(
            basis = basis.ifBlank { "monthly" },
            rateMinor = Money.parseToMinor(salary),
            paidDaysInMonth = paidDays.toIntOrNull()?.coerceAtLeast(1) ?: 30,
            paidLeaveMinutes = 480,
            paymentDay = paymentDay.toIntOrNull()?.coerceIn(1, 31) ?: 1,
        )
        if (rule.rateMinor <= 0) return@launch
        repository.saveWorkSettings(
            WorkSettingsEntity(
                payRuleJson = life.os.mobile.core.common.WorkPay.encode(rule),
                annualPaidLeaveDays = state.value.workSettings?.annualPaidLeaveDays,
                updatedAt = LifeOsTime.nowIso(),
            ),
        )
    }

    fun recordSalary(amount: String, received: Boolean, expected: String, accountId: String? = null) = viewModelScope.launch {
        val account = accountId?.takeIf { it.isNotBlank() } ?: state.value.accounts.firstOrNull()?.id ?: return@launch
        val amountMinor = Money.parseToMinor(amount)
        val expectedMinor = expected.takeIf { it.isNotBlank() }?.let { Money.parseToMinor(it) }
        if (amountMinor <= 0 && (expectedMinor ?: 0) <= 0) return@launch
        val paymentDay = life.os.mobile.core.common.WorkPay.parse(state.value.workSettings?.payRuleJson)?.paymentDay ?: 1
        repository.recordSalary(amountMinor, state.value.today, received, expectedMinor, account, paymentDay)
    }

    fun startFocus() = write { repository.startTimer() }
    fun pauseFocus() = write { repository.pauseTimer() }
    fun stopFocus(save: Boolean = true) = write {
        val t = state.value.timer ?: return@write
        if (t.status == "idle") return@write
        val raw = life.os.mobile.core.common.DailyLogic.timerElapsed(t, System.currentTimeMillis())
        val minutes = ((if (t.mode == "pomodoro" && t.targetDurationMs > 0) raw.coerceAtMost(t.targetDurationMs) else raw) / 60000).toInt()
        repository.stopTimer(state.value.today, save)
        notify(when {
            !save -> "Session discarded"
            minutes < 1 -> "Sessions under a minute aren't saved"
            else -> "Saved ${life.os.mobile.core.common.Labels.duration(minutes)} of focus"
        })
    }
    fun configureFocus(mode: String, minutes: Int) = write { repository.configureTimer(mode, minutes) }
    fun setFocusSubject(subjectId: String?) = write { repository.setTimerSubject(subjectId) }
    fun logStudy(subjectId: String, minutes: Int, date: String, notes: String) = write("Session logged") {
        repository.logStudySession(subjectId, minutes, date, notes)
    }
    fun deleteSubject(id: String) = write("Subject deleted") { repository.deleteSubject(id) }
    fun deleteStudySession(id: String, done: String? = "Session deleted") = write(done) { repository.deleteStudySession(id) }

    fun addMoney(type: String, amount: String, category: String, description: String, toAccountId: String? = null) = viewModelScope.launch {
        val minor = Money.parseToMinor(amount)
        val accountId = state.value.accounts.firstOrNull()?.id ?: return@launch
        if (minor > 0) repository.addTransaction(type, minor, accountId, category, description, state.value.today, toAccountId)
    }

    fun addMoneyFromAccount(
        type: String,
        amount: String,
        accountId: String,
        category: String,
        description: String,
        toAccountId: String? = null,
        date: String = state.value.today,
        notes: String? = null,
    ) = viewModelScope.launch {
        val minor = Money.parseToMinor(amount)
        if (minor > 0 && accountId.isNotBlank()) {
            repository.addTransaction(type, minor, accountId, category, description, date.ifBlank { state.value.today }, toAccountId, notes)
        }
    }

    fun addQuickExpense(amountMinor: Long, category: String, label: String, essentiality: String, accountId: String, date: String, note: String) = write {
        if (amountMinor <= 0 || accountId.isBlank() || !life.os.mobile.core.common.InputRules.isoDate(date)) return@write
        val id = repository.addTransaction(
            "expense", amountMinor, accountId, category, note.trim().ifBlank { label }, date, essentiality = essentiality,
        )
        devicePreferences.setLastAccount(accountId)
        val text = Money.format(amountMinor, state.value.prefs?.currency ?: "INR")
        notify("$text expense saved") { write("Expense removed") { repository.deleteTransaction(id) } }
    }

    fun storeTransaction(tx: TransactionEntity, isNew: Boolean) = write {
        val known = life.os.mobile.core.common.JsonLists.strings(state.value.prefs?.customExpenseCategoriesJson)
            .ifEmpty { life.os.mobile.core.common.Defaults.expenseCategories }
        if (isNew && tx.type == "expense" && tx.category !in known) {
            repository.updatePreferences { it.copy(customExpenseCategoriesJson = life.os.mobile.core.common.JsonLists.encode(known + tx.category)) }
        }
        if (isNew) {
            val id = repository.addTransaction(
                tx.type, tx.amountMinor, tx.accountId, tx.category, tx.description, tx.date, tx.toAccountId, tx.notes,
                incomeSource = tx.incomeSource, incomeStatus = tx.incomeStatus,
                expectedAmountMinor = tx.expectedAmountMinor, essentiality = tx.essentiality,
            )
            if (id.isNotBlank()) notify("${life.os.mobile.core.common.Labels.of(tx.type)} saved") { write("Removed") { repository.deleteTransaction(id) } }
        } else {
            repository.saveTransaction(tx)
            notify("Changes saved")
        }
    }

    fun moveSavings(goalId: String, amountMinor: Long, date: String, accountId: String, withdraw: Boolean) =
        write(if (withdraw) "Withdrawal saved" else "Added to savings") {
            if (withdraw) repository.withdrawFromSavings(goalId, amountMinor, date, accountId)
            else repository.contributeToSavings(goalId, amountMinor, date, accountId)
        }

    fun payEmi(loan: LoanEntity, date: String, accountId: String) = write("EMI payment recorded") {
        val current = state.value.loans.find { it.id == loan.id } ?: return@write
        repository.recordLoanPayment(current.copy(linkedAccountId = accountId), date)
    }

    fun copyBudgets(from: String, to: String) = write("Budgets copied") {
        state.value.budgets.filter { it.month == from }.forEach { repository.saveBudget(to, it.category, it.limitMinor) }
    }

    fun captureExpenseText(text: String) = viewModelScope.launch {
        val currency = state.value.prefs?.currency ?: "INR"
        val draft = ExpenseText.read(text, currency) ?: return@launch
        addMoneyNow("expense", draft.amount, draft.category, draft.note.ifBlank { "Expense" })
    }

    fun previewSpokenExpense(text: String): String? {
        val currency = state.value.prefs?.currency ?: "INR"
        val draft = ExpenseText.read(text, currency) ?: return null
        return "${draft.amount} · ${draft.category} · ${draft.note.ifBlank { "Expense" }}"
    }

    private suspend fun addMoneyNow(type: String, amount: String, category: String, description: String) {
        val minor = Money.parseToMinor(amount)
        val accountId = state.value.accounts.firstOrNull()?.id ?: return
        if (minor > 0) repository.addTransaction(type, minor, accountId, category, description, state.value.today)
    }

    fun saveTransaction(tx: TransactionEntity) = write("Changes saved") { repository.saveTransaction(tx) }
    fun deleteTransaction(id: String) = write("Transaction deleted") { repository.deleteTransaction(id) }

    fun addAccount(name: String, type: String, opening: String, institution: String = "") = viewModelScope.launch {
        if (name.isBlank()) return@launch
        repository.addAccount(name, type, Money.parseToMinor(opening), institution)
    }

    fun transfer(fromId: String, toId: String, amount: String, date: String, description: String) = viewModelScope.launch {
        val minor = Money.parseToMinor(amount)
        if (minor <= 0 || fromId.isBlank() || toId.isBlank() || fromId == toId) return@launch
        repository.addTransaction("transfer", minor, fromId, "Transfer", description.ifBlank { "Transfer" }, date.ifBlank { state.value.today }, toId)
    }

    fun saveAccount(account: AccountEntity, done: String = "Account saved") = write(done) { repository.saveAccount(account) }

    fun saveBudget(category: String, limit: String, month: String = state.value.today.take(7)) = write {
        val minor = Money.parseToMinor(limit)
        if (minor > 0 && month.length == 7) {
            repository.saveBudget(month, category, minor)
            notify("Budget saved")
        }
    }

    fun deleteBudget(id: String) = write("Budget deleted") { repository.deleteBudget(id) }

    fun addLoan(name: String, emi: String, principal: String, rate: String, tenure: String) = viewModelScope.launch {
        saveLoanDetails(
            existingId = null,
            name = name,
            lender = "",
            emi = emi,
            principal = principal,
            rate = rate,
            tenure = tenure,
            paid = "0",
            startDate = state.value.today,
            paymentDay = "1",
            notes = "",
        )
    }

    fun saveLoanDetails(
        existingId: String?,
        name: String,
        lender: String,
        emi: String,
        principal: String,
        rate: String,
        tenure: String,
        paid: String,
        startDate: String,
        paymentDay: String,
        notes: String,
        linkedAccountId: String? = null,
    ) = viewModelScope.launch {
        val emiMinor = Money.parseToMinor(emi)
        if (name.isBlank() || emiMinor <= 0) return@launch
        val now = LifeOsTime.nowIso()
        val existing = existingId?.let { id -> state.value.loans.find { it.id == id } }
        val entity = (existing ?: LoanEntity(
            id = life.os.mobile.core.common.newId(),
            name = name.trim(),
            lender = null,
            principalMinor = null,
            annualInterestRate = null,
            emiMinor = emiMinor,
            totalInstallments = null,
            paidInstallments = 0,
            startDate = startDate.ifBlank { state.value.today },
            paymentDay = 1,
            linkedAccountId = null,
            notes = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )).copy(
            name = name.trim(),
            lender = lender.trim().ifBlank { null },
            principalMinor = principal.takeIf { it.isNotBlank() }?.let { Money.parseToMinor(it) },
            annualInterestRate = rate.toDoubleOrNull(),
            emiMinor = emiMinor,
            totalInstallments = tenure.toIntOrNull(),
            paidInstallments = paid.toIntOrNull()?.coerceAtLeast(0) ?: existing?.paidInstallments ?: 0,
            startDate = startDate.ifBlank { existing?.startDate ?: state.value.today },
            paymentDay = paymentDay.toIntOrNull()?.coerceIn(1, 31) ?: existing?.paymentDay ?: 1,
            notes = notes.trim().ifBlank { null },
            linkedAccountId = linkedAccountId?.ifBlank { null } ?: existing?.linkedAccountId,
            updatedAt = now,
        )
        repository.saveLoan(entity)
    }

    fun saveLoan(loan: LoanEntity) = write("Loan saved") { repository.saveLoan(loan) }
    fun recordLoanPayment(loan: LoanEntity) = viewModelScope.launch { repository.recordLoanPayment(loan, state.value.today) }
    fun deleteLoan(id: String) = write("Loan deleted") { repository.deleteLoan(id) }

    fun setAppearance(theme: String? = null, style: String? = null) = viewModelScope.launch {
        repository.updatePreferences {
            it.copy(
                theme = if (theme in setOf("light", "dark", "system")) theme!! else it.theme,
                visualStyle = "classic",
            )
        }
    }

    fun updateProfile(name: String? = null, currency: String? = null, timezone: String? = null, studyTarget: String? = null, tagline: String? = null) = viewModelScope.launch {
        repository.updatePreferences {
            it.copy(
                profileName = name?.ifBlank { it.profileName } ?: it.profileName,
                currency = currency?.ifBlank { it.currency } ?: it.currency,
                timezone = timezone?.ifBlank { it.timezone } ?: it.timezone,
                dailyStudyTargetMinutes = studyTarget?.toIntOrNull()?.coerceAtLeast(0) ?: it.dailyStudyTargetMinutes,
                tagline = tagline?.ifBlank { it.tagline } ?: it.tagline,
            )
        }
    }

    fun setNotifications(enabled: Boolean) = viewModelScope.launch {
        repository.updatePreferences { it.copy(notificationsEnabled = enabled) }
    }

    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch {
        devicePreferences.setReducedMotion(enabled)
        repository.updatePreferences { it.copy(reducedMotion = enabled) }
    }

    fun setGlassLevel(level: Int) = viewModelScope.launch { devicePreferences.setGlassLevel(level) }
    fun setTextScale(scale: Float) = viewModelScope.launch { devicePreferences.setTextScale(scale) }
    fun togglePin(route: String) = viewModelScope.launch { devicePreferences.togglePin(route) }
    fun rememberRoute(route: String) = viewModelScope.launch { devicePreferences.rememberRoute(route) }
    fun toggleTodayCard(card: String) = viewModelScope.launch { devicePreferences.toggleTodayCard(card) }

    fun wipeData() = viewModelScope.launch { repository.wipeLocalData() }

    fun exportTransactionsCsv(): String {
        val names = state.value.allAccounts.associate { it.id to it.name }
        return CsvLedger.export(state.value.transactions, names)
    }

    fun importTransactionsCsv(raw: String, fallbackAccountId: String? = null) = write {
        val parsed = CsvLedger.parse(raw)
        val accounts = state.value.accounts
        if (accounts.isEmpty()) {
            notify("Add an account before importing CSV.")
            return@write
        }
        // Also match rows already in the ledger, so re-importing an export adds nothing.
        val existing = (state.value.transactions.mapNotNull { it.importHash } +
            state.value.transactions.map { CsvLedger.importHash(it.date, it.amountMinor, it.accountId, it.description) }).toMutableSet()
        var imported = 0
        var skipped = 0
        for (row in parsed.validRows) {
            val accountId = accounts.find { it.name.equals(row.accountName, true) }?.id ?: fallbackAccountId ?: accounts.first().id
            val toAccountId = row.toAccountName?.let { name -> accounts.find { it.name.equals(name, true) }?.id }
            if (row.type == "transfer" && (toAccountId == null || toAccountId == accountId)) {
                skipped++
                continue
            }
            val hash = CsvLedger.importHash(row.date, row.amountMinor, accountId, row.description)
            if (!existing.add(hash)) {
                skipped++
                continue
            }
            repository.addTransaction(
                row.type,
                row.amountMinor,
                accountId,
                row.category,
                row.description,
                row.date,
                toAccountId = toAccountId,
                notes = row.notes,
                importHash = hash,
                essentiality = row.essentiality,
            )
            imported++
        }
        notify("Imported $imported. Skipped $skipped duplicate or unmatched rows." + if (parsed.errors.isEmpty()) "" else " ${parsed.errors.size} rows had errors.")
    }

    fun updateCategories(expense: String, task: String) = viewModelScope.launch {
        fun json(raw: String) = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
            .joinToString(prefix = "[", postfix = "]") { "\"$it\"" }
        repository.updatePreferences {
            it.copy(
                customExpenseCategoriesJson = if (expense.isBlank()) it.customExpenseCategoriesJson else json(expense),
                customTaskCategoriesJson = if (task.isBlank()) it.customTaskCategoriesJson else json(task),
            )
        }
    }

    fun seedSampleRecords() = viewModelScope.launch {
        if (state.value.tasks.isNotEmpty() || state.value.transactions.size > 1) {
            importMessage.value = "Sample records were not added because this workspace already has data."
            return@launch
        }
        repository.addTask("Review today", state.value.today)
        repository.addHabit("Walk")
        repository.addJournal("Sample journal note", state.value.today)
        val accountId = state.value.accounts.firstOrNull()?.id ?: return@launch
        repository.addTransaction("expense", 12000, accountId, "Dining & Coffee", "Sample lunch", state.value.today)
        repository.updatePreferences { it.copy(demoModeActive = true) }
        importMessage.value = "Sample local records added. This is not the V2 demo database."
    }

    fun journalMarkdown(): String = buildString {
        appendLine("# LIFE OS journal")
        state.value.journal.forEach { entry ->
            appendLine()
            appendLine("## ${entry.date}${entry.title?.let { " · $it" } ?: ""}")
            entry.mood?.let { appendLine("Mood: $it") }
            appendLine(entry.content)
            val thanks = life.os.mobile.core.common.JsonLists.strings(entry.gratitudeJson)
            if (thanks.isNotEmpty()) { appendLine(); appendLine("Grateful for:"); thanks.forEach { appendLine("- $it") } }
        }
    }

    fun sendJarvis(text: String) = viewModelScope.launch {
        val question = text.trim()
        if (question.isEmpty()) return@launch
        repository.addJarvisMessage(conversationId, "user", question)
        jarvisThinking.value = true
        val gateway = if (state.value.device.jarvisPreview) {
            life.os.mobile.jarvis.PreviewJarvisGateway()
        } else {
            life.os.mobile.jarvis.DisconnectedJarvisGateway()
        }
        val reply = gateway.reply(question)
        repository.addJarvisMessage(conversationId, "assistant", reply.content)
        jarvisThinking.value = false
    }

    fun newJarvisConversation() = viewModelScope.launch {
        repository.clearJarvis(conversationId)
    }

    fun setJarvisPreview(enabled: Boolean) = viewModelScope.launch {
        devicePreferences.setJarvisPreview(enabled)
    }

    fun cloudStatus() = cloudSession.status()

    fun saveCloudConfig(url: String, anonKey: String) = viewModelScope.launch {
        cloudSession.saveConfig(url, anonKey)
        importMessage.value = cloudSession.status().detail
    }

    fun signInOwner(email: String, password: String) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        importMessage.value = cloudSession.signIn(email, password)
    }

    fun signOutOwner() = viewModelScope.launch {
        cloudSession.signOut()
        importMessage.value = "Signed out. Local records were kept."
    }

    fun importBackup(raw: String) = viewModelScope.launch {
        runCatching { importer.importJson(raw) }
            .onSuccess { report ->
                repository.refreshWidget()
                val audit = life.os.mobile.core.data.MigrationAudit.inspect(raw)
                val detail = report.imported.entries.joinToString(", ") { "${it.key} ${it.value}" }
                val live = repository.snapshotForSearch()
                val byType = report.imported.entries.joinToString("\n") { "${it.key}: ${it.value}" }
                importMessage.value = "Import finished. Repeat import updates the same ids and keeps V3 rows that are not in the file.\n$byType\nRejected rows: ${report.rejected}.\n${audit.summary()}\nLive counts: accounts ${live.accounts.size}, transactions ${live.transactions.size}, tasks ${live.tasks.size}."
            }
            .onFailure { importMessage.value = it.message ?: "Import failed." }
    }

    suspend fun exportBackup(): String = exporter.exportJson()

    suspend fun search(query: String): SearchSnapshot {
        repository.rememberSearch(query)
        return repository.snapshotForSearch()
    }

    fun rememberSearch(query: String) = viewModelScope.launch { repository.rememberSearch(query) }

    fun localBriefing(): String {
        val today = state.value.today
        val open = state.value.tasks.count { it.date == today && it.status != "done" }
        val spent = state.value.transactions.filter { it.date == today && it.type == "expense" }.sumOf { it.amountMinor }
        val currency = state.value.prefs?.currency ?: "INR"
        val habitsDone = state.value.habitLogs.count { it.date == today && it.status == "completed" }
        return "Today: $open open tasks, ${Money.format(spent, currency)} spent, $habitsDone of ${state.value.habits.size} habits done."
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
            "task" in q -> "You have $openTasks open task${if (openTasks == 1) "" else "s"} today."
            "habit" in q -> "You have ${state.value.habits.size} active habits in this V3 workspace."
            "goal" in q -> "You have ${state.value.goals.size} active goals saved locally."
            "save" in q || "saving" in q -> "You have ${state.value.savings.size} savings goals on this phone."
            "work" in q -> {
                val day = state.value.workDays.find { it.id == today }
                if (day == null) "No work day is marked for today yet." else "Today is marked ${day.status}."
            }
            "focus" in q || "study" in q -> "The local focus timer is ${state.value.timer?.status ?: "idle"}."
            else -> "I can answer from this phone's local LifeOS data. Cloud JARVIS is not connected in this V3 build yet. Try asking about spending, tasks, habits, goals, savings, work, or focus."
        }
    }
}
