package life.os.mobile.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.newId
import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.ActiveTimerEntity
import life.os.mobile.core.database.CodingItemEntity
import life.os.mobile.core.database.GoalEntity
import life.os.mobile.core.database.HabitEntity
import life.os.mobile.core.database.HabitLogEntity
import life.os.mobile.core.database.JarvisMessageEntity
import life.os.mobile.core.database.JournalEntryEntity
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.database.PreferencesEntity
import life.os.mobile.core.database.ProjectEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.SearchHistoryEntity
import life.os.mobile.core.database.StudySessionEntity
import life.os.mobile.core.database.SubjectEntity
import life.os.mobile.core.database.SyncOutboxEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.database.WorkDayEntity
import life.os.mobile.core.database.ensureInitialized
import life.os.mobile.widget.WidgetSnapshot
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LifeOsRepository @Inject constructor(
    private val db: LifeOsDatabase,
    @ApplicationContext private val context: Context,
) {
    val preferences = db.preferences().observe()
    val accounts = db.accounts().observeActive()
    val transactions = db.transactions().observeAll()
    val tasks = db.tasks().observeAll()
    val habits = db.habits().observeActive()
    val habitLogs = db.habits().observeAllLogs()
    val journal = db.journal().observeAll()
    val goals = db.goals().observeActive()
    val savings = db.financeExtra().observeSavings()
    val subjects = db.growthExtra().observeSubjects()
    val nodes = db.growthExtra().observeNodes()
    val projects = db.growthExtra().observeProjects()
    val coding = db.growthExtra().observeCoding()
    val timer = db.study().observeTimer()
    val workDays = db.work().observeDays()
    val outboxCount = db.outbox().observeCount()
    val recentSearches = db.search().observeRecent()

    fun tasksOn(date: String) = db.tasks().observeOn(date)
    fun transactionsOn(date: String) = db.transactions().observeOn(date)
    fun habitLogsOn(date: String) = db.habits().observeLogsOn(date)
    fun studyOn(date: String) = db.study().observeSessionsOn("$date%")
    fun workDay(date: String) = db.work().observeDay(date)
    fun jarvis(conversationId: String) = db.jarvis().observe(conversationId)

    suspend fun initialize() {
        db.ensureInitialized()
        refreshWidget()
    }

    suspend fun updatePreferences(transform: (PreferencesEntity) -> PreferencesEntity) {
        val current = db.preferences().get() ?: return
        db.preferences().upsert(transform(current).copy(updatedAt = LifeOsTime.nowIso()))
        queue("preferences", "default", "upsert")
    }

    suspend fun addAccount(name: String, type: String = "cash") {
        val now = LifeOsTime.nowIso()
        val entity = AccountEntity(newId(), name.trim(), type, null, 0, "#C4AAF2", false, false, now, now)
        db.accounts().upsert(entity)
        queue("accounts", entity.id, "upsert")
    }

    suspend fun addTransaction(
        type: String,
        amountMinor: Long,
        accountId: String,
        category: String,
        description: String,
        date: String,
    ) {
        val now = LifeOsTime.nowIso()
        val entity = TransactionEntity(
            id = newId(),
            type = type,
            amountMinor = amountMinor,
            accountId = accountId,
            toAccountId = null,
            category = category,
            incomeSource = if (type == "income") "other" else null,
            essentiality = if (type == "expense") "discretionary" else null,
            date = date,
            occurredAt = now,
            description = description.ifBlank { category },
            notes = null,
            isRecurring = false,
            recurrenceRule = "none",
            incomeStatus = if (type == "income") "received" else null,
            expectedAmountMinor = null,
            importHash = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.transactions().upsert(entity)
        queue("transactions", entity.id, "upsert")
        refreshWidget()
    }

    suspend fun addTask(title: String, date: String, category: String = "Personal") {
        val now = LifeOsTime.nowIso()
        val entity = TaskEntity(
            id = newId(),
            title = title.trim(),
            category = category,
            priority = "medium",
            status = "todo",
            date = date,
            dueDate = date,
            startTime = null,
            endTime = null,
            crossesMidnight = false,
            blockType = "task",
            recurrence = "none",
            linkedGoalId = null,
            notes = null,
            order = 0,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.tasks().upsert(entity)
        queue("tasks", entity.id, "upsert")
        refreshWidget()
    }

    suspend fun toggleTask(task: TaskEntity) {
        val next = if (task.status == "done") "todo" else "done"
        db.tasks().upsert(task.copy(status = next, updatedAt = LifeOsTime.nowIso()))
        queue("tasks", task.id, "upsert")
        refreshWidget()
    }

    suspend fun addHabit(name: String) {
        val now = LifeOsTime.nowIso()
        val entity = HabitEntity(newId(), name.trim(), "Personal", "daily", 7, null, null, null, false, false, now, now)
        db.habits().upsertHabit(entity)
        queue("habits", entity.id, "upsert")
    }

    suspend fun toggleHabit(habit: HabitEntity, date: String, completed: Boolean) {
        if (completed) {
            db.habits().deleteLog(habit.id, date)
            queue("habitLogs", "${habit.id}:$date", "delete")
        } else {
            val log = HabitLogEntity(newId(), habit.id, date, "completed", null, false, LifeOsTime.nowIso())
            db.habits().upsertLog(log)
            queue("habitLogs", log.id, "upsert")
        }
    }

    suspend fun addJournal(content: String, date: String) {
        val now = LifeOsTime.nowIso()
        val entity = JournalEntryEntity(
            id = newId(),
            date = date,
            title = null,
            content = content.trim(),
            mood = null,
            gratitudeJson = "[]",
            achievementsJson = "[]",
            challenges = null,
            promptsJson = "{}",
            tagsJson = "[]",
            reflectionType = "daily",
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.journal().upsert(entity)
        queue("journalEntries", entity.id, "upsert")
    }

    suspend fun addGoal(title: String) {
        val now = LifeOsTime.nowIso()
        val entity = GoalEntity(
            id = newId(),
            title = title.trim(),
            horizon = "year",
            category = "Personal",
            priority = "medium",
            targetDate = null,
            status = "active",
            progressPercent = 0,
            milestonesJson = "[]",
            linkedSavingsGoalId = null,
            linkedSubjectId = null,
            notes = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.goals().upsert(entity)
        queue("goals", entity.id, "upsert")
    }

    suspend fun addSavingsGoal(name: String, targetMinor: Long) {
        val now = LifeOsTime.nowIso()
        val entity = SavingsGoalEntity(
            id = newId(),
            name = name.trim(),
            category = "General",
            targetAmountMinor = targetMinor,
            currentSavedMinor = 0,
            monthlyTargetMinor = 0,
            targetDate = "",
            linkedAccountId = null,
            notes = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.financeExtra().upsertSaving(entity)
        queue("savingsGoals", entity.id, "upsert")
    }

    suspend fun addSubject(name: String) {
        val now = LifeOsTime.nowIso()
        val entity = SubjectEntity(newId(), name.trim(), "#CDB6F8", 0.0, null, false, now, now)
        db.growthExtra().upsertSubject(entity)
        queue("subjects", entity.id, "upsert")
    }

    suspend fun addProject(title: String) {
        val now = LifeOsTime.nowIso()
        val entity = ProjectEntity(newId(), title.trim(), "idea", null, null, "[]", "[]", null, false, now, now)
        db.growthExtra().upsertProject(entity)
        queue("projects", entity.id, "upsert")
    }

    suspend fun addCoding(title: String) {
        val now = LifeOsTime.nowIso()
        val entity = CodingItemEntity(newId(), "course", title.trim(), null, 0, null, null, null, false, now, now)
        db.growthExtra().upsertCodingItem(entity)
        queue("codingItems", entity.id, "upsert")
    }

    suspend fun markWorkDay(date: String, status: String, notes: String = "") {
        db.work().upsertDay(
            WorkDayEntity(
                id = date,
                status = status,
                units = if (status == "half") 0.5 else 1.0,
                startTime = null,
                endTime = null,
                breakMinutes = 0,
                notes = notes,
                payRuleJson = null,
                updatedAt = LifeOsTime.nowIso(),
            ),
        )
        queue("workDays", date, "upsert")
    }

    suspend fun startTimer() {
        val current = db.study().getTimer() ?: return
        db.study().upsertTimer(
            current.copy(status = "running", startedAtMs = System.currentTimeMillis(), phase = "focus"),
        )
    }

    suspend fun pauseTimer() {
        val current = db.study().getTimer() ?: return
        val started = current.startedAtMs ?: System.currentTimeMillis()
        val elapsed = current.pausedAccumulatedMs + (System.currentTimeMillis() - started)
        db.study().upsertTimer(current.copy(status = "paused", startedAtMs = null, pausedAccumulatedMs = elapsed))
    }

    suspend fun stopTimer(date: String) {
        val current = db.study().getTimer() ?: return
        val started = current.startedAtMs
        val elapsed = current.pausedAccumulatedMs + if (current.status == "running" && started != null) {
            System.currentTimeMillis() - started
        } else {
            0L
        }
        val minutes = (elapsed / 60000L).toInt().coerceAtLeast(0)
        if (minutes > 0) {
            val now = LifeOsTime.nowIso()
            db.study().upsertSession(
                StudySessionEntity(
                    id = newId(),
                    subjectId = current.subjectId ?: "general",
                    topicId = current.topicId,
                    mode = current.mode,
                    startedAt = now,
                    endedAt = now,
                    durationMinutes = minutes,
                    notes = current.notes.ifBlank { null },
                    isDemo = false,
                    createdAt = now,
                ),
            )
        }
        db.study().upsertTimer(
            current.copy(status = "idle", startedAtMs = null, pausedAccumulatedMs = 0, phase = "focus"),
        )
    }

    suspend fun addJarvisMessage(conversationId: String, role: String, content: String) {
        db.jarvis().upsert(JarvisMessageEntity(newId(), conversationId, role, content, LifeOsTime.nowIso()))
    }

    suspend fun clearJarvis(conversationId: String) {
        db.jarvis().clear(conversationId)
    }

    suspend fun rememberSearch(query: String) {
        if (query.isBlank()) return
        db.search().upsert(SearchHistoryEntity(query.trim(), System.currentTimeMillis()))
    }

    suspend fun snapshotForSearch(): SearchSnapshot = SearchSnapshot(
        tasks = db.tasks().all(),
        transactions = db.transactions().all(),
        habits = db.habits().allHabits(),
        journal = db.journal().all(),
        goals = db.goals().all(),
        accounts = db.accounts().all(),
        subjects = db.growthExtra().allSubjects(),
        projects = db.growthExtra().allProjects(),
        coding = db.growthExtra().allCoding(),
    )

    suspend fun refreshWidget() {
        val prefs = db.preferences().get()
        val timezone = prefs?.timezone ?: "Asia/Kolkata"
        val today = LifeOsTime.todayIso(timezone)
        val open = db.tasks().all().filter { it.date == today && it.status != "done" }
        val spent = db.transactions().all().filter { it.date == today && it.type == "expense" }.sumOf { it.amountMinor }
        WidgetSnapshot.write(
            context = context,
            date = today,
            openTasks = open.size,
            titles = open.take(4).map { it.title },
            spentMinor = spent,
            currency = prefs?.currency ?: "INR",
        )
    }

    private suspend fun queue(table: String, recordId: String, op: String) {
        db.outbox().upsert(
            SyncOutboxEntity(
                id = "$table:$recordId",
                tableName = table,
                recordId = recordId,
                op = op,
                payloadJson = null,
                updatedAt = LifeOsTime.nowIso(),
                queuedAt = System.currentTimeMillis(),
            ),
        )
    }
}

data class SearchSnapshot(
    val tasks: List<TaskEntity>,
    val transactions: List<TransactionEntity>,
    val habits: List<HabitEntity>,
    val journal: List<JournalEntryEntity>,
    val goals: List<GoalEntity>,
    val accounts: List<AccountEntity>,
    val subjects: List<SubjectEntity>,
    val projects: List<ProjectEntity>,
    val coding: List<CodingItemEntity>,
)
