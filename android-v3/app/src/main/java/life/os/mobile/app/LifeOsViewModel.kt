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
    val jarvisThinking: Boolean = false,
)

data class BackupOutcome(val running: Boolean = false, val imported: Map<String, Int> = emptyMap(), val rejected: Int = 0, val error: String? = null)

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
    private val cloudSync: life.os.mobile.core.cloud.CloudSync,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val conversationId = "default"
    private val jarvisThinking = MutableStateFlow(false)
    private val bootError = MutableStateFlow<String?>(null)
    private val authState = MutableStateFlow(cloudSession.status())
    val auth = authState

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
            ).also { life.os.mobile.diagnostics.PerfProbe.stateEmitted() }
        },
        combine(repository.outboxCount, repository.allHabits, repository.workSettings, devicePreferences.flow) { outbox, allHabits, workSettings, device ->
            Triple(outbox, allHabits, Pair(workSettings, device))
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

    /** Writes still in progress, so the widget pop-up can wait for them before closing. */
    val pendingWrites = MutableStateFlow(0)

    /** Runs a write and reports the outcome to the user. */
    private fun write(done: String? = null, block: suspend () -> Unit): kotlinx.coroutines.Job {
        pendingWrites.value++
        return viewModelScope.launch { runWrite(done, block) }.also { job -> job.invokeOnCompletion { pendingWrites.value-- } }
    }

    private suspend fun runWrite(done: String?, block: suspend () -> Unit) {
        try {
            block()
            cloudSync.schedule()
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
                cloudSession.restore()
                authState.value = cloudSession.status()
                if (cloudSession.status().signedIn) cloudSync.schedule()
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

    fun deleteHabit(id: String) = write("Habit deleted") { repository.deleteHabit(id) }
    fun saveHabit(habit: HabitEntity, done: String = "Habit saved") = write(done) { repository.saveHabit(habit) }
    fun setHabitLog(habit: HabitEntity, date: String, status: String?) = write {
        when (status) {
            "completed" -> repository.toggleHabit(habit, date, false)
            "skipped" -> repository.skipHabit(habit, date)
            else -> repository.toggleHabit(habit, date, true)
        }
    }
    fun toggleHabit(habit: HabitEntity, completed: Boolean) = viewModelScope.launch {
        repository.toggleHabit(habit, state.value.today.ifBlank { LifeOsTime.todayIso("Asia/Kolkata") }, completed)
    }

    fun saveJournal(entry: JournalEntryEntity) = write("Entry saved") { repository.saveJournal(entry) }
    fun deleteJournal(id: String) = write("Entry deleted") { repository.deleteJournal(id) }

    fun saveGoal(goal: GoalEntity, done: String? = "Goal saved") = write(done) { repository.saveGoal(goal) }
    fun deleteGoal(id: String, done: String? = "Goal deleted") = write(done) { repository.deleteGoal(id) }

    fun deleteSavings(id: String) = write("Savings goal deleted") { repository.deleteSavings(id) }
    fun saveSavings(goal: SavingsGoalEntity) = write("Savings goal saved") { repository.saveSavings(goal) }

    fun saveSubject(subject: SubjectEntity, done: String? = "Subject saved") = write(done) { repository.saveSubject(subject) }
    fun saveProject(project: ProjectEntity, done: String? = "Project saved") = write(done) { repository.saveProject(project) }
    fun deleteProject(id: String, done: String? = "Project deleted") = write(done) { repository.deleteProject(id) }
    fun saveCoding(item: CodingItemEntity, done: String? = "Saved") = write(done) { repository.saveCoding(item) }
    fun deleteCoding(id: String, done: String? = "Deleted") = write(done) { repository.deleteCoding(id) }
    fun saveLearningNode(node: life.os.mobile.core.database.LearningNodeEntity, done: String? = "Topic saved") = write(done) { repository.saveLearningNode(node) }
    fun deleteLearningNode(id: String, done: String? = "Topic deleted") = write(done) { repository.deleteLearningNode(id) }

    /** One-tap attendance that keeps any times and notes already on that day. */
    fun markWork(status: String, date: String = state.value.today) = write {
        val existing = repository.savedWorkDay(date)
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

    fun deleteTransaction(id: String) = write("Transaction deleted") { repository.deleteTransaction(id) }

    fun saveAccount(account: AccountEntity, done: String = "Account saved") = write(done) { repository.saveAccount(account) }

    fun saveBudget(category: String, limit: String, month: String = state.value.today.take(7)) = write {
        val minor = Money.parseToMinor(limit)
        if (minor > 0 && month.length == 7) {
            repository.saveBudget(month, category, minor)
            notify("Budget saved")
        }
    }

    fun deleteBudget(id: String) = write("Budget deleted") { repository.deleteBudget(id) }

    fun saveLoan(loan: LoanEntity) = write("Loan saved") { repository.saveLoan(loan) }
    fun deleteLoan(id: String) = write("Loan deleted") { repository.deleteLoan(id) }

    fun setAppearance(theme: String? = null, style: String? = null) = viewModelScope.launch {
        repository.updatePreferences {
            it.copy(
                theme = if (theme in setOf("light", "dark", "system")) theme!! else it.theme,
                visualStyle = "classic",
            )
        }
    }

    fun updatePrefs(done: String? = "Settings saved", change: (PreferencesEntity) -> PreferencesEntity) = write(done) {
        repository.updatePreferences(change)
        repository.refreshWidget()
    }

    fun setNotifications(enabled: Boolean) = viewModelScope.launch {
        repository.updatePreferences { it.copy(notificationsEnabled = enabled) }
    }

    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch {
        devicePreferences.setReducedMotion(enabled)
        repository.updatePreferences { it.copy(reducedMotion = enabled) }
    }

    fun setGlassLevel(level: Int) = viewModelScope.launch { devicePreferences.setGlassLevel(level) }
    fun toggleTodayCard(card: String) = viewModelScope.launch { devicePreferences.toggleTodayCard(card) }

    fun cloudStatus() = cloudSession.status()
    val cloudDashboard = cloudSync.dashboard

    fun refreshCloudStatus() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { cloudSync.refreshStatus() }

    fun signInCloud(email: String, password: String, done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val signedIn = cloudSession.signIn(email, password)
        authState.value = cloudSession.status()
        val message = if (cloudSession.status().signedIn) {
            cloudSync.schedule()
            "Signed in. Loading your records."
        } else signedIn
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun requestPasswordReset(email: String, done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val message = cloudSession.requestPasswordReset(email)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun resetPassword(token: String, password: String, done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val message = cloudSession.resetPassword(token, password)
        authState.value = cloudSession.status()
        if (cloudSession.status().signedIn) cloudSync.schedule()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun changePassword(password: String, done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val message = cloudSession.updatePassword(password)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun signOutCloud() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        cloudSession.signOut()
        authState.value = cloudSession.status()
        cloudSync.refreshStatus("Signed out. Sign in again to open AMAX.")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            notify("Signed out.")
        }
    }

    fun syncCloudNow(done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val message = cloudSync.syncNow()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun retryFailedSync(done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val message = cloudSync.retryFailed()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun refreshCloudData(done: (String) -> Unit) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val message = cloudSync.refreshCloud()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { done(message) }
    }

    fun wipeData() = write {
        _backup.value = null
        repository.wipeLocalData()
        life.os.mobile.places.PlaceStore.clear(context)
        life.os.mobile.protection.LimitLock.clear(context)
    }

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

    fun journalMarkdown(): String = buildString {
        appendLine("# AMAX journal")
        state.value.journal.forEach { entry ->
            appendLine()
            appendLine("## ${entry.date}${entry.title?.let { " · $it" } ?: ""}")
            entry.mood?.let { appendLine("Mood: $it") }
            appendLine(entry.content)
            val thanks = life.os.mobile.core.common.JsonLists.strings(entry.gratitudeJson)
            if (thanks.isNotEmpty()) { appendLine(); appendLine("Grateful for:"); thanks.forEach { appendLine("- $it") } }
        }
    }

    private val ai = life.os.mobile.jarvis.AmaxAiService(cloudSession)
    private var jarvisJob: kotlinx.coroutines.Job? = null
    val pendingFinance = MutableStateFlow<life.os.mobile.jarvis.FinanceDraft?>(null)

    fun sendJarvis(text: String) {
        val question = text.trim()
        if (question.isEmpty() || jarvisThinking.value) return
        jarvisJob = viewModelScope.launch {
            repository.addJarvisMessage(conversationId, "user", question)
            jarvisThinking.value = true
            try {
                val history = state.value.jarvis
                val turn = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ai.route(question, state.value.today, state.value.accounts, history)
                }
                when (turn) {
                    is life.os.mobile.jarvis.AiTurn.Finance -> {
                        pendingFinance.value = turn.draft
                        val note = if (turn.draft.ambiguous) turn.draft.detail else "Check this ${turn.draft.type} before saving."
                        repository.addJarvisMessage(conversationId, "assistant", note)
                    }
                    is life.os.mobile.jarvis.AiTurn.Reply -> repository.addJarvisMessage(conversationId, "assistant", turn.text)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                repository.addJarvisMessage(conversationId, "assistant", "Stopped.")
                throw cancelled
            } catch (error: Exception) {
                repository.addJarvisMessage(conversationId, "assistant", error.message ?: "JARVIS could not answer.")
            } finally {
                jarvisThinking.value = false
            }
        }
    }

    fun interruptJarvis() {
        jarvisJob?.cancel()
        jarvisThinking.value = false
    }

    fun confirmFinance(draft: life.os.mobile.jarvis.FinanceDraft) = write {
        if (draft.ambiguous || draft.amountMinor <= 0) return@write
        val accountId = draft.accountId ?: life.os.mobile.core.common.DailyLogic.defaultAccount(state.value.accounts, state.value.device.lastAccountId)
        if (accountId.isBlank()) {
            notify("Add an account before saving this.")
            return@write
        }
        if (draft.type == "transfer" && draft.toAccountId.isNullOrBlank()) return@write
        val id = repository.addTransaction(
            draft.type, draft.amountMinor, accountId, draft.category, draft.description, draft.date, draft.toAccountId,
        )
        if (id.isBlank()) return@write
        pendingFinance.value = null
        notify("${life.os.mobile.core.common.Labels.of(draft.type)} saved") { write("Removed") { repository.deleteTransaction(id) } }
    }

    fun dismissFinance() {
        pendingFinance.value = null
    }

    fun newJarvisConversation() = viewModelScope.launch {
        repository.clearJarvis(conversationId)
    }

    fun setJarvisPreview(enabled: Boolean) = viewModelScope.launch {
        devicePreferences.setJarvisPreview(enabled)
    }

    fun setJarvisSpeakReplies(enabled: Boolean) = viewModelScope.launch {
        devicePreferences.setJarvisSpeakReplies(enabled)
    }

    fun setJarvisSpeechRate(rate: Float) = viewModelScope.launch {
        devicePreferences.setJarvisSpeechRate(rate)
    }

    private val _backup = MutableStateFlow<BackupOutcome?>(null)
    val backup: StateFlow<BackupOutcome?> = _backup

    fun importBackup(raw: String) = viewModelScope.launch {
        if (_backup.value?.running == true) return@launch
        _backup.value = BackupOutcome(running = true)
        _backup.value = try {
            val report = repository.importAtomically { importer.importJson(raw) }
            repository.refreshWidget()
            BackupOutcome(imported = report.imported, rejected = report.rejected)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            BackupOutcome(error = if (e is IllegalArgumentException && e.message != null) e.message!!.replace("LIFE OS", "AMAX") else "The file looks damaged.")
        }
    }

    fun clearBackupOutcome() { _backup.value = null }

    suspend fun exportBackup(): String = exporter.exportJson()

    fun rememberSearch(query: String) = viewModelScope.launch { repository.rememberSearch(query) }
}
