package life.os.mobile.core.data

import androidx.room.withTransaction
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.newId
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
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.LoanPaymentEntity
import life.os.mobile.core.database.PreferencesEntity
import life.os.mobile.core.database.ProjectEntity
import life.os.mobile.core.database.SavingsContributionEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.SearchHistoryEntity
import life.os.mobile.core.database.StudySessionEntity
import life.os.mobile.core.database.SubjectEntity
import life.os.mobile.core.database.SyncOutboxEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.database.WorkDayEntity
import life.os.mobile.core.database.WorkSettingsEntity
import life.os.mobile.core.database.ensureInitialized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    val goals = db.goals().observeAll()
    val savings = db.financeExtra().observeSavings()
    val subjects = db.growthExtra().observeSubjects()
    val nodes = db.growthExtra().observeNodes()
    val projects = db.growthExtra().observeProjects()
    val coding = db.growthExtra().observeCoding()
    val timer = db.study().observeTimer()
    val workDays = db.work().observeDays()
    val outboxCount = db.outbox().observeCount()
    val recentSearches = db.search().observeRecent()
    val budgets = db.financeExtra().observeBudgets()
    val loans = db.financeExtra().observeLoans()
    val loanPayments = db.financeExtra().observePayments()
    val contributions = db.financeExtra().observeContributions()
    val studySessions = db.study().observeSessions()
    val workSettings = db.work().observeSettings()
    val allHabits = db.habits().observeAllHabits()
    val allAccounts = db.accounts().observeAll()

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

    suspend fun addAccount(name: String, type: String = "cash", openingBalanceMinor: Long = 0, institution: String? = null) {
        val now = LifeOsTime.nowIso()
        val entity = AccountEntity(newId(), name.trim(), type.ifBlank { "cash" }, institution?.ifBlank { null }, openingBalanceMinor, "#C4AAF2", false, false, now, now)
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
        toAccountId: String? = null,
        notes: String? = null,
        importHash: String? = null,
        incomeSource: String? = null,
        incomeStatus: String? = null,
        expectedAmountMinor: Long? = null,
        essentiality: String? = null,
    ): String {
        if (type == "transfer" && (toAccountId.isNullOrBlank() || toAccountId == accountId)) return ""
        val now = LifeOsTime.nowIso()
        val entity = TransactionEntity(
            id = newId(),
            type = type,
            amountMinor = amountMinor,
            accountId = accountId,
            toAccountId = toAccountId,
            category = category,
            incomeSource = if (type == "income") incomeSource ?: "other" else null,
            essentiality = if (type == "expense") essentiality ?: "discretionary" else null,
            date = date,
            occurredAt = now,
            description = description.ifBlank { category },
            notes = notes,
            isRecurring = false,
            recurrenceRule = "none",
            incomeStatus = if (type == "income") incomeStatus ?: "received" else null,
            expectedAmountMinor = expectedAmountMinor,
            importHash = importHash,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.transactions().upsert(entity)
        queue("transactions", entity.id, "upsert")
        refreshWidget()
        return entity.id
    }

    suspend fun saveTransaction(entity: TransactionEntity) {
        db.transactions().upsert(entity.copy(updatedAt = LifeOsTime.nowIso()))
        queue("transactions", entity.id, "upsert")
        refreshWidget()
    }

    suspend fun deleteTransaction(id: String) {
        val payment = db.financeExtra().paymentForTransaction(id)
        if (payment != null) {
            val loan = db.financeExtra().getLoan(payment.loanId)
            if (loan != null) {
                db.financeExtra().upsertLoan(loan.copy(paidInstallments = (loan.paidInstallments - 1).coerceAtLeast(0), updatedAt = LifeOsTime.nowIso()))
                queue("loans", loan.id, "upsert")
            }
            db.financeExtra().deletePayment(payment.id)
            queue("loanPayments", payment.id, "delete")
        }
        val contribution = db.financeExtra().contributionForTransaction(id)
        if (contribution != null) {
            val goal = db.financeExtra().getSaving(contribution.goalId)
            if (goal != null) {
                db.financeExtra().upsertSaving(goal.copy(currentSavedMinor = (goal.currentSavedMinor - contribution.amountMinor).coerceAtLeast(0), updatedAt = LifeOsTime.nowIso()))
                queue("savingsGoals", goal.id, "upsert")
            }
            db.financeExtra().deleteContribution(contribution.id)
            queue("savingsContributions", contribution.id, "delete")
        }
        db.transactions().delete(id)
        queue("transactions", id, "delete")
        refreshWidget()
    }

    suspend fun saveAccount(entity: AccountEntity) {
        db.accounts().upsert(entity.copy(updatedAt = LifeOsTime.nowIso()))
        queue("accounts", entity.id, "upsert")
    }

    suspend fun saveBudget(month: String, category: String, limitMinor: Long) {
        val now = LifeOsTime.nowIso()
        val existing = db.financeExtra().allBudgets().find { it.month == month && it.category == category }
        val entity = existing?.copy(limitMinor = limitMinor, updatedAt = now) ?: BudgetEntity(
            id = newId(),
            month = month,
            category = category,
            limitMinor = limitMinor,
            notes = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.financeExtra().upsertBudget(entity)
        queue("budgets", entity.id, "upsert")
    }

    suspend fun deleteBudget(id: String) {
        db.financeExtra().deleteBudget(id)
        queue("budgets", id, "delete")
    }

    suspend fun saveLoan(entity: LoanEntity) {
        db.financeExtra().upsertLoan(entity.copy(updatedAt = LifeOsTime.nowIso()))
        queue("loans", entity.id, "upsert")
    }

    suspend fun addLoan(name: String, emiMinor: Long, principalMinor: Long?, rate: Double?, tenure: Int?) {
        val now = LifeOsTime.nowIso()
        val entity = LoanEntity(
            id = newId(),
            name = name.trim(),
            lender = null,
            principalMinor = principalMinor,
            annualInterestRate = rate,
            emiMinor = emiMinor,
            totalInstallments = tenure,
            paidInstallments = 0,
            startDate = LifeOsTime.todayIso("Asia/Kolkata"),
            paymentDay = 1,
            linkedAccountId = null,
            notes = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.financeExtra().upsertLoan(entity)
        queue("loans", entity.id, "upsert")
    }

    suspend fun recordLoanPayment(loan: LoanEntity, date: String) {
        if (loan.totalInstallments != null && loan.paidInstallments >= loan.totalInstallments) return
        if (db.financeExtra().paymentsOn(loan.id, date).isNotEmpty()) return
        val accountId = loan.linkedAccountId ?: db.accounts().all().firstOrNull { !it.isArchived }?.id ?: return
        val now = LifeOsTime.nowIso()
        val transactionId = addTransaction(
            type = "expense",
            amountMinor = loan.emiMinor,
            accountId = accountId,
            category = "EMI & Debt",
            description = "EMI · ${loan.name}",
            date = date,
            notes = "loan:${loan.id}",
            essentiality = "essential",
        )
        val payment = LoanPaymentEntity(newId(), loan.id, loan.emiMinor, date, transactionId, "Installment #${loan.paidInstallments + 1}", false, now)
        db.financeExtra().upsertPayment(payment)
        db.financeExtra().upsertLoan(loan.copy(paidInstallments = loan.paidInstallments + 1, updatedAt = now))
        queue("loanPayments", payment.id, "upsert")
        queue("loans", loan.id, "upsert")
    }

    suspend fun deleteLoan(id: String) {
        db.financeExtra().paymentsForLoan(id).forEach { payment ->
            payment.transactionId?.let { txId ->
                db.transactions().delete(txId)
                queue("transactions", txId, "delete")
            }
            queue("loanPayments", payment.id, "delete")
        }
        db.financeExtra().deletePaymentsForLoan(id)
        db.financeExtra().deleteLoan(id)
        queue("loans", id, "delete")
        refreshWidget()
    }

    private suspend fun savingsHoldingAccount(goal: SavingsGoalEntity): AccountEntity? {
        val accounts = db.accounts().all().filter { !it.isArchived }
        goal.linkedAccountId?.let { id -> accounts.find { it.id == id } }?.let { return it }
        accounts.find { it.type == "savings" }?.let { return it }
        val now = LifeOsTime.nowIso()
        val created = AccountEntity(newId(), "Savings", "savings", null, 0, "#C4AAF2", false, false, now, now)
        db.accounts().upsert(created)
        queue("accounts", created.id, "upsert")
        return created
    }

    suspend fun contributeToSavings(goalId: String, amountMinor: Long, date: String, fromAccountId: String? = null) {
        if (amountMinor <= 0) return
        var goal = db.financeExtra().getSaving(goalId) ?: return
        val holding = savingsHoldingAccount(goal) ?: return
        val accounts = db.accounts().all().filter { !it.isArchived && it.id != holding.id }
        val source = (if (fromAccountId == null) accounts.firstOrNull() else accounts.find { it.id == fromAccountId }) ?: return
        val now = LifeOsTime.nowIso()
        if (goal.linkedAccountId != holding.id) {
            goal = goal.copy(linkedAccountId = holding.id, updatedAt = now)
            db.financeExtra().upsertSaving(goal)
        }
        val transactionId = addTransaction(
            type = "transfer",
            amountMinor = amountMinor,
            accountId = source.id,
            category = "Savings",
            description = "Savings · ${goal.name}",
            date = date,
            toAccountId = holding.id,
            notes = "savings:${goal.id}",
        )
        if (transactionId.isBlank()) return
        val contribution = SavingsContributionEntity(newId(), goalId, amountMinor, date, null, transactionId, false, now)
        db.financeExtra().upsertContribution(contribution)
        db.financeExtra().upsertSaving(goal.copy(currentSavedMinor = goal.currentSavedMinor + amountMinor, updatedAt = now))
        queue("savingsContributions", contribution.id, "upsert")
        queue("savingsGoals", goalId, "upsert")
    }

    suspend fun withdrawFromSavings(goalId: String, amountMinor: Long, date: String, toAccountId: String? = null) {
        val goal = db.financeExtra().getSaving(goalId) ?: return
        if (amountMinor <= 0 || amountMinor > goal.currentSavedMinor) return
        val holding = savingsHoldingAccount(goal) ?: return
        val accounts = db.accounts().all().filter { !it.isArchived && it.id != holding.id }
        val destination = (if (toAccountId == null) accounts.firstOrNull() else accounts.find { it.id == toAccountId }) ?: return
        val now = LifeOsTime.nowIso()
        val transactionId = addTransaction(
            type = "transfer",
            amountMinor = amountMinor,
            accountId = holding.id,
            category = "Savings",
            description = "Savings withdrawal · ${goal.name}",
            date = date,
            toAccountId = destination.id,
            notes = "savings-withdraw:${goal.id}",
        )
        if (transactionId.isBlank()) return
        val contribution = SavingsContributionEntity(newId(), goalId, -amountMinor, date, "Withdrawal", transactionId, false, now)
        db.financeExtra().upsertContribution(contribution)
        db.financeExtra().upsertSaving(goal.copy(linkedAccountId = holding.id, currentSavedMinor = goal.currentSavedMinor - amountMinor, updatedAt = now))
        queue("savingsContributions", contribution.id, "upsert")
        queue("savingsGoals", goalId, "upsert")
    }

    suspend fun recordSalary(
        amountMinor: Long,
        date: String,
        received: Boolean,
        expectedMinor: Long?,
        accountId: String,
        paymentDay: Int,
    ) {
        val month = date.take(7)
        val payDate = life.os.mobile.core.common.SalaryLedger.paymentDate(date, paymentDay)
        val existing = life.os.mobile.core.common.SalaryLedger.managedRowForMonth(db.transactions().all(), month)
        val status = if (received) "received" else "expected"
        val recorded = if (received) amountMinor else (expectedMinor ?: amountMinor)
        if (existing != null) {
            saveTransaction(
                existing.copy(
                    amountMinor = recorded,
                    accountId = accountId,
                    date = payDate,
                    description = if (received) life.os.mobile.core.common.SalaryLedger.ReceivedDescription else life.os.mobile.core.common.SalaryLedger.ExpectedDescription,
                    incomeStatus = status,
                    expectedAmountMinor = expectedMinor ?: amountMinor,
                ),
            )
            return
        }
        addTransaction(
            type = "income",
            amountMinor = recorded,
            accountId = accountId,
            category = "Salary",
            description = if (received) "Salary received" else "Salary expected",
            date = payDate,
            incomeSource = "salary",
            incomeStatus = status,
            expectedAmountMinor = expectedMinor ?: amountMinor,
        )
    }

    suspend fun deleteSavings(id: String) {
        db.financeExtra().contributionsForGoal(id).forEach { contribution ->
            contribution.transactionId?.let { txId ->
                db.transactions().delete(txId)
                queue("transactions", txId, "delete")
            }
            queue("savingsContributions", contribution.id, "delete")
        }
        db.financeExtra().deleteContributionsForGoal(id)
        db.financeExtra().deleteSaving(id)
        queue("savingsGoals", id, "delete")
        refreshWidget()
    }

    suspend fun saveSavings(entity: SavingsGoalEntity) {
        db.financeExtra().upsertSaving(entity.copy(updatedAt = LifeOsTime.nowIso()))
        queue("savingsGoals", entity.id, "upsert")
    }

    suspend fun addTask(
        title: String,
        date: String,
        category: String = "Personal",
        startTime: String? = null,
        endTime: String? = null,
        recurrence: String = "none",
        notes: String? = null,
        priority: String = "medium",
    ) {
        val now = LifeOsTime.nowIso()
        val crosses = !startTime.isNullOrBlank() && !endTime.isNullOrBlank() &&
            life.os.mobile.core.common.PlannerMath.timeToMinutes(endTime) <= life.os.mobile.core.common.PlannerMath.timeToMinutes(startTime)
        val entity = TaskEntity(
            id = newId(),
            title = title.trim(),
            category = category,
            priority = priority,
            status = "todo",
            date = date,
            dueDate = date,
            startTime = startTime?.ifBlank { null },
            endTime = endTime?.ifBlank { null },
            crossesMidnight = crosses,
            blockType = if (startTime.isNullOrBlank()) "task" else "block",
            recurrence = recurrence,
            linkedGoalId = null,
            notes = notes,
            order = 0,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.tasks().upsert(entity)
        queue("tasks", entity.id, "upsert")
        refreshWidget()
    }

    suspend fun saveTask(task: TaskEntity) {
        db.tasks().upsert(task.copy(updatedAt = LifeOsTime.nowIso()))
        queue("tasks", task.id, "upsert")
        refreshWidget()
    }

    suspend fun deleteTask(id: String) {
        db.tasks().delete(id)
        queue("tasks", id, "delete")
        refreshWidget()
    }

    suspend fun toggleTask(task: TaskEntity) {
        val next = if (task.status == "done") "todo" else "done"
        db.tasks().upsert(task.copy(status = next, updatedAt = LifeOsTime.nowIso()))
        queue("tasks", task.id, "upsert")
        refreshWidget()
    }

    suspend fun deleteHabit(id: String) {
        db.habits().deleteLogsForHabit(id)
        db.habits().deleteHabit(id)
        queue("habits", id, "delete")
    }

    suspend fun addHabit(name: String, frequency: String = "daily") {
        val now = LifeOsTime.nowIso()
        val entity = HabitEntity(newId(), name.trim(), "Personal", frequency, 7, null, null, null, false, false, now, now)
        db.habits().upsertHabit(entity)
        queue("habits", entity.id, "upsert")
    }

    suspend fun saveHabit(habit: HabitEntity) {
        db.habits().upsertHabit(habit.copy(updatedAt = LifeOsTime.nowIso()))
        queue("habits", habit.id, "upsert")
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

    suspend fun skipHabit(habit: HabitEntity, date: String) {
        val log = HabitLogEntity(newId(), habit.id, date, "skipped", null, false, LifeOsTime.nowIso())
        db.habits().upsertLog(log)
        queue("habitLogs", log.id, "upsert")
    }

    suspend fun addJournal(
        content: String,
        date: String,
        title: String? = null,
        mood: String? = null,
        tagsJson: String = "[]",
        gratitudeJson: String = "[]",
    ) {
        val now = LifeOsTime.nowIso()
        val entity = JournalEntryEntity(
            id = newId(),
            date = date,
            title = title,
            content = content.trim(),
            mood = mood,
            gratitudeJson = gratitudeJson,
            achievementsJson = "[]",
            challenges = null,
            promptsJson = "{}",
            tagsJson = tagsJson,
            reflectionType = "daily",
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.journal().upsert(entity)
        queue("journalEntries", entity.id, "upsert")
    }

    suspend fun saveJournal(entry: JournalEntryEntity) {
        db.journal().upsert(entry.copy(updatedAt = LifeOsTime.nowIso()))
        queue("journalEntries", entry.id, "upsert")
    }

    suspend fun deleteJournal(id: String) {
        db.journal().delete(id)
        queue("journalEntries", id, "delete")
    }

    suspend fun saveGoal(goal: GoalEntity) {
        db.goals().upsert(goal.copy(updatedAt = LifeOsTime.nowIso()))
        queue("goals", goal.id, "upsert")
    }

    suspend fun deleteGoal(id: String) {
        db.goals().delete(id)
        queue("goals", id, "delete")
    }

    suspend fun addLearningNode(subjectId: String, title: String, parentId: String?, level: String) {
        val now = LifeOsTime.nowIso()
        val entity = LearningNodeEntity(
            id = newId(),
            subjectId = subjectId,
            parentId = parentId,
            level = level,
            title = title.trim(),
            difficulty = "medium",
            status = "not_started",
            understanding = 0,
            nextRevisionDate = null,
            studyMinutesLogged = 0,
            notes = null,
            resourcesJson = "[]",
            milestoneLabel = null,
            order = 0,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.growthExtra().upsertNode(entity)
        queue("learningNodes", entity.id, "upsert")
    }

    suspend fun saveSubject(subject: SubjectEntity) {
        db.growthExtra().upsertSubject(subject.copy(updatedAt = LifeOsTime.nowIso()))
        queue("subjects", subject.id, "upsert")
    }

    suspend fun saveProject(project: ProjectEntity) {
        db.growthExtra().upsertProject(project.copy(updatedAt = LifeOsTime.nowIso()))
        queue("projects", project.id, "upsert")
    }

    suspend fun saveLearningNode(node: LearningNodeEntity) {
        db.growthExtra().upsertNode(node.copy(updatedAt = LifeOsTime.nowIso()))
        queue("learningNodes", node.id, "upsert")
    }

    suspend fun deleteLearningNode(id: String) {
        db.growthExtra().deleteNode(id)
        queue("learningNodes", id, "delete")
    }

    suspend fun deleteProject(id: String) {
        db.growthExtra().deleteProject(id)
        queue("projects", id, "delete")
    }

    suspend fun deleteCoding(id: String) {
        db.growthExtra().deleteCoding(id)
        queue("codingItems", id, "delete")
    }

    suspend fun saveCoding(item: CodingItemEntity) {
        db.growthExtra().upsertCodingItem(item.copy(updatedAt = LifeOsTime.nowIso()))
        queue("codingItems", item.id, "upsert")
    }

    suspend fun saveWorkSettings(settings: WorkSettingsEntity) {
        db.work().upsertSettings(settings.copy(updatedAt = LifeOsTime.nowIso()))
        queue("workSettings", "default", "upsert")
    }

    suspend fun <T> importAtomically(block: suspend () -> T): T = withContext(Dispatchers.IO) { db.withTransaction { block() } }

    suspend fun wipeLocalData() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        db.ensureInitialized()
        refreshWidget()
    }

    suspend fun addGoal(
        title: String,
        horizon: String = "yearly",
        targetDate: String? = null,
        linkedSavingsGoalId: String? = null,
        category: String = "Personal",
    ) {
        val now = LifeOsTime.nowIso()
        val entity = GoalEntity(
            id = newId(),
            title = title.trim(),
            horizon = horizon.ifBlank { "yearly" },
            category = category.ifBlank { "Personal" },
            priority = "medium",
            targetDate = targetDate?.ifBlank { null },
            status = "active",
            progressPercent = 0,
            milestonesJson = "[]",
            linkedSavingsGoalId = linkedSavingsGoalId,
            linkedSubjectId = null,
            notes = null,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        )
        db.goals().upsert(entity)
        queue("goals", entity.id, "upsert")
    }

    suspend fun addSavingsGoal(
        name: String,
        targetMinor: Long,
        monthlyTargetMinor: Long = 0,
        targetDate: String = "",
        category: String = "General",
        alreadySavedMinor: Long = 0,
    ) {
        val now = LifeOsTime.nowIso()
        val entity = SavingsGoalEntity(
            id = newId(),
            name = name.trim(),
            category = category.ifBlank { "General" },
            targetAmountMinor = targetMinor,
            currentSavedMinor = alreadySavedMinor.coerceAtLeast(0),
            monthlyTargetMinor = monthlyTargetMinor.coerceAtLeast(0),
            targetDate = targetDate,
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
        val mapped = when (status) {
            "present" -> "worked"
            "half" -> "worked"
            "leave" -> "paid_leave"
            else -> status
        }
        saveWorkDay(
            date = date,
            status = mapped,
            units = if (status == "half") 0.5 else 1.0,
            startTime = null,
            endTime = null,
            breakMinutes = 0,
            notes = notes,
        )
    }

    suspend fun savedWorkDay(date: String): WorkDayEntity? = db.work().allDays().find { it.id == date }

    suspend fun saveWorkDay(
        date: String,
        status: String,
        units: Double,
        startTime: String?,
        endTime: String?,
        breakMinutes: Int,
        notes: String,
    ) {
        val ruleJson = db.work().getSettings()?.payRuleJson
        db.work().upsertDay(
            WorkDayEntity(
                id = date,
                status = status,
                units = units,
                startTime = startTime?.ifBlank { null },
                endTime = endTime?.ifBlank { null },
                breakMinutes = breakMinutes.coerceAtLeast(0),
                notes = notes,
                payRuleJson = ruleJson,
                updatedAt = LifeOsTime.nowIso(),
            ),
        )
        queue("workDays", date, "upsert")
    }

    suspend fun deleteWorkDay(date: String) {
        db.work().deleteDay(date)
        queue("workDays", date, "delete")
    }

    suspend fun startTimer() {
        val current = db.study().getTimer() ?: return
        if (current.status == "running") return
        db.study().upsertTimer(
            current.copy(status = "running", startedAtMs = System.currentTimeMillis(), phase = "focus"),
        )
        life.os.mobile.core.work.FocusNotice.show(context, "Focus timer running")
        refreshWidget()
    }

    suspend fun pauseTimer() {
        val current = db.study().getTimer() ?: return
        if (current.status != "running") return
        val started = current.startedAtMs ?: System.currentTimeMillis()
        val elapsed = current.pausedAccumulatedMs + (System.currentTimeMillis() - started)
        db.study().upsertTimer(current.copy(status = "paused", startedAtMs = null, pausedAccumulatedMs = elapsed))
        life.os.mobile.core.work.FocusNotice.show(context, "Focus timer paused")
        refreshWidget()
    }

    suspend fun stopTimer(date: String, save: Boolean = true) {
        val current = db.study().getTimer() ?: return
        if (current.status == "idle") return
        val started = current.startedAtMs
        val raw = current.pausedAccumulatedMs + if (current.status == "running" && started != null) {
            System.currentTimeMillis() - started
        } else {
            0L
        }
        // A countdown never logs more than its target, even if the app was closed when it ended.
        val elapsed = if (current.mode == "pomodoro" && current.targetDurationMs > 0) raw.coerceAtMost(current.targetDurationMs) else raw
        val minutes = (elapsed / 60000L).toInt().coerceAtLeast(0)
        if (save && minutes > 0) {
            val ended = java.time.Instant.now().minusMillis((raw - elapsed).coerceAtLeast(0))
            val now = ended.toString()
            val startedAt = ended.minusMillis(elapsed).toString()
            db.study().upsertSession(
                StudySessionEntity(
                    id = newId(),
                    subjectId = current.subjectId ?: "general",
                    topicId = current.topicId,
                    mode = current.mode,
                    startedAt = startedAt,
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
        life.os.mobile.core.work.FocusNotice.clear(context)
        refreshWidget()
    }

    suspend fun configureTimer(mode: String, focusMinutes: Int) {
        val current = db.study().getTimer() ?: return
        if (current.status != "idle") return
        db.study().upsertTimer(current.copy(mode = mode, focusMinutes = focusMinutes, targetDurationMs = focusMinutes * 60_000L))
    }

    suspend fun deleteSubject(id: String) {
        db.growthExtra().allNodes().filter { it.subjectId == id }.forEach { deleteLearningNode(it.id) }
        db.growthExtra().deleteSubject(id)
        queue("subjects", id, "delete")
        if (db.study().getTimer()?.subjectId == id) setTimerSubject(null)
    }

    suspend fun setTimerSubject(subjectId: String?) {
        val current = db.study().getTimer() ?: return
        db.study().upsertTimer(current.copy(subjectId = subjectId))
    }

    suspend fun logStudySession(subjectId: String, minutes: Int, date: String, notes: String?) {
        if (minutes <= 0) return
        val now = LifeOsTime.nowIso()
        db.study().upsertSession(
            StudySessionEntity(
                id = newId(),
                subjectId = subjectId.ifBlank { "general" },
                topicId = null,
                mode = "manual",
                startedAt = "${date}T00:00:00Z",
                endedAt = now,
                durationMinutes = minutes,
                notes = notes?.ifBlank { null },
                isDemo = false,
                createdAt = now,
            ),
        )
    }

    suspend fun deleteStudySession(id: String) {
        db.study().deleteSession(id)
        queue("studySessions", id, "delete")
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
        WidgetSnapshot.writeTimer(context, db.study().getTimer()?.status ?: "idle")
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
