package life.os.mobile.core.data

import life.os.mobile.core.database.AccountEntity
import life.os.mobile.core.database.BudgetEntity
import life.os.mobile.core.database.CodingItemEntity
import life.os.mobile.core.database.GoalEntity
import life.os.mobile.core.database.HabitEntity
import life.os.mobile.core.database.HabitLogEntity
import life.os.mobile.core.database.JournalEntryEntity
import life.os.mobile.core.database.LearningNodeEntity
import life.os.mobile.core.database.LifeOsDatabase
import life.os.mobile.core.database.LoanEntity
import life.os.mobile.core.database.LoanPaymentEntity
import life.os.mobile.core.database.PreferencesEntity
import life.os.mobile.core.database.ProjectEntity
import life.os.mobile.core.database.SavingsContributionEntity
import life.os.mobile.core.database.SavingsGoalEntity
import life.os.mobile.core.database.StudySessionEntity
import life.os.mobile.core.database.SubjectEntity
import life.os.mobile.core.database.TaskEntity
import life.os.mobile.core.database.TransactionEntity
import life.os.mobile.core.database.WorkDayEntity
import life.os.mobile.core.database.WorkSettingsEntity
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class ImportReport(
    val imported: Map<String, Int>,
    val rejected: Int,
)

@Singleton
class BackupImporter @Inject constructor(
    private val db: LifeOsDatabase,
) {
    suspend fun importJson(raw: String): ImportReport {
        val root = JSONObject(raw)
        require(root.optString("app") == "LIFE_OS") { "This file is not a LIFE OS backup." }
        val data = root.getJSONObject("data")
        val counts = linkedMapOf<String, Int>()
        var rejected = 0

        fun array(name: String) = data.optJSONArray(name) ?: JSONArray()
        fun JSONObject.str(key: String, fallback: String = "") = optString(key, fallback)
        fun JSONObject.long(key: String, fallback: Long = 0) = if (has(key) && !isNull(key)) optLong(key) else fallback
        fun JSONObject.int(key: String, fallback: Int = 0) = if (has(key) && !isNull(key)) optInt(key) else fallback
        fun JSONObject.bool(key: String) = optBoolean(key, false)
        fun JSONObject.optNullable(key: String) = if (!has(key) || isNull(key)) null else optString(key)

        val prefs = array("preferences")
        if (prefs.length() > 0) {
            val p = prefs.getJSONObject(0)
            val alreadyOnboarded = db.preferences().get()?.onboardingCompleted == true
            db.preferences().upsert(
                PreferencesEntity(
                    profileName = p.str("profileName", "Explorer"),
                    tagline = p.str("tagline", "Architect Your Future."),
                    currency = p.str("currency", "INR"),
                    timezone = p.str("timezone", "Asia/Kolkata"),
                    theme = p.str("theme", "dark"),
                    visualStyle = p.str("visualStyle", "dusk"),
                    accentColor = p.str("accentColor", "indigo"),
                    dailyStudyTargetMinutes = p.int("dailyStudyTargetMinutes", 120),
                    emergencyFundMonthsTarget = p.int("emergencyFundMonthsTarget", 6),
                    onboardingCompleted = alreadyOnboarded || p.bool("onboardingCompleted"),
                    demoModeActive = p.bool("demoModeActive"),
                    reducedMotion = p.bool("reducedMotion"),
                    notificationsEnabled = p.optBoolean("notificationsEnabled", true),
                    dashboardWidgetsJson = p.optJSONArray("dashboardWidgets")?.toString() ?: "[]",
                    customExpenseCategoriesJson = p.optJSONArray("customExpenseCategories")?.toString() ?: "[]",
                    customTaskCategoriesJson = p.optJSONArray("customTaskCategories")?.toString() ?: "[]",
                    updatedAt = p.str("updatedAt"),
                ),
            )
            counts["preferences"] = 1
        }

        val accounts = mutableListOf<AccountEntity>()
        for (i in 0 until array("accounts").length()) {
            val o = array("accounts").getJSONObject(i)
            accounts += AccountEntity(
                o.str("id"), o.str("name"), o.str("type", "cash"), o.optNullable("institution"),
                o.long("openingBalanceMinor"), o.str("color", "#C4AAF2"), o.bool("isArchived"),
                o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
            )
        }
        db.accounts().upsertAll(accounts)
        counts["accounts"] = accounts.size

        val txs = mutableListOf<TransactionEntity>()
        for (i in 0 until array("transactions").length()) {
            val o = array("transactions").getJSONObject(i)
            runCatching {
                txs += TransactionEntity(
                    o.str("id"), o.str("type"), o.long("amountMinor"), o.str("accountId"),
                    o.optNullable("toAccountId"), o.str("category"), o.optNullable("incomeSource"),
                    o.optNullable("essentiality"), o.str("date"), o.str("occurredAt"), o.str("description"),
                    o.optNullable("notes"), o.bool("isRecurring"), o.str("recurrenceRule", "none"),
                    o.optNullable("incomeStatus"),
                    if (o.has("expectedAmountMinor") && !o.isNull("expectedAmountMinor")) o.optLong("expectedAmountMinor") else null,
                    o.optNullable("importHash"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
                )
            }.onFailure { rejected++ }
        }
        db.transactions().upsertAll(txs)
        counts["transactions"] = txs.size

        fun importList(name: String, block: (JSONObject) -> Unit) {
            var n = 0
            val arr = array(name)
            for (i in 0 until arr.length()) {
                runCatching { block(arr.getJSONObject(i)); n++ }.onFailure { rejected++ }
            }
            counts[name] = n
        }

        val budgets = mutableListOf<BudgetEntity>()
        importList("budgets") { o ->
            budgets += BudgetEntity(o.str("id"), o.str("month"), o.str("category"), o.long("limitMinor"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.financeExtra().upsertBudgets(budgets)

        val loans = mutableListOf<LoanEntity>()
        importList("loans") { o ->
            loans += LoanEntity(
                o.str("id"), o.str("name"), o.optNullable("lender"),
                if (o.has("principalMinor") && !o.isNull("principalMinor")) o.optLong("principalMinor") else null,
                if (o.has("annualInterestRate") && !o.isNull("annualInterestRate")) o.optDouble("annualInterestRate") else null,
                o.long("emiMinor"),
                if (o.has("totalInstallments") && !o.isNull("totalInstallments")) o.optInt("totalInstallments") else null,
                o.int("paidInstallments"), o.str("startDate"), o.int("paymentDay", 1),
                o.optNullable("linkedAccountId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
            )
        }
        db.financeExtra().upsertLoans(loans)

        val payments = mutableListOf<LoanPaymentEntity>()
        importList("loanPayments") { o ->
            payments += LoanPaymentEntity(o.str("id"), o.str("loanId"), o.long("amountMinor"), o.str("paymentDate"), o.optNullable("transactionId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"))
        }
        db.financeExtra().upsertLoanPayments(payments)

        val goals = mutableListOf<SavingsGoalEntity>()
        importList("savingsGoals") { o ->
            goals += SavingsGoalEntity(o.str("id"), o.str("name"), o.str("category"), o.long("targetAmountMinor"), o.long("currentSavedMinor"), o.long("monthlyTargetMinor"), o.str("targetDate"), o.optNullable("linkedAccountId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.financeExtra().upsertSavings(goals)

        val contrib = mutableListOf<SavingsContributionEntity>()
        importList("savingsContributions") { o ->
            contrib += SavingsContributionEntity(o.str("id"), o.str("goalId"), o.long("amountMinor"), o.str("date"), o.optNullable("notes"), o.optNullable("transactionId"), o.bool("isDemo"), o.str("createdAt"))
        }
        db.financeExtra().upsertContributions(contrib)

        val subjects = mutableListOf<SubjectEntity>()
        importList("subjects") { o ->
            subjects += SubjectEntity(o.str("id"), o.str("name"), o.str("color", "#C4AAF2"), o.optDouble("targetHoursPerWeek", 0.0), o.optNullable("description"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.growthExtra().upsertSubjects(subjects)

        val nodes = mutableListOf<LearningNodeEntity>()
        importList("learningNodes") { o ->
            nodes += LearningNodeEntity(
                o.str("id"), o.str("subjectId"), o.optNullable("parentId"), o.str("level"), o.str("title"),
                o.str("difficulty", "beginner"), o.str("status", "not_started"), o.int("understanding", 1),
                o.optNullable("nextRevisionDate"), o.int("studyMinutesLogged"), o.optNullable("notes"),
                o.optJSONArray("resources")?.toString() ?: "[]", o.optNullable("milestoneLabel"), o.int("order"),
                o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
            )
        }
        db.growthExtra().upsertNodes(nodes)

        val sessions = mutableListOf<StudySessionEntity>()
        importList("studySessions") { o ->
            sessions += StudySessionEntity(o.str("id"), o.str("subjectId"), o.optNullable("topicId"), o.str("mode"), o.str("startedAt"), o.str("endedAt"), o.int("durationMinutes"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"))
        }
        db.study().upsertSessions(sessions)

        val coding = mutableListOf<CodingItemEntity>()
        importList("codingItems") { o ->
            coding += CodingItemEntity(o.str("id"), o.str("kind"), o.str("title"), o.optNullable("language"), o.int("progressPercent"), if (o.has("exercisesCompleted")) o.optInt("exercisesCompleted") else null, if (o.has("targetExercises")) o.optInt("targetExercises") else null, o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.growthExtra().upsertCoding(coding)

        val projects = mutableListOf<ProjectEntity>()
        importList("projects") { o ->
            projects += ProjectEntity(o.str("id"), o.str("title"), o.str("stage"), o.optNullable("githubUrl"), o.optNullable("deadline"), o.optJSONArray("techStack")?.toString() ?: "[]", o.optJSONArray("milestones")?.toString() ?: "[]", o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.growthExtra().upsertProjects(projects)

        val habits = mutableListOf<HabitEntity>()
        importList("habits") { o ->
            habits += HabitEntity(o.str("id"), o.str("name"), o.str("category"), o.str("frequency", "daily"), o.int("targetDaysPerWeek", 7), o.optJSONArray("scheduledDays")?.toString(), o.optNullable("reminderTime"), o.optNullable("notes"), o.bool("archived"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.habits().upsertHabits(habits)

        val logs = mutableListOf<HabitLogEntity>()
        importList("habitLogs") { o ->
            logs += HabitLogEntity(o.str("id"), o.str("habitId"), o.str("date"), o.str("status"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"))
        }
        db.habits().upsertLogs(logs)

        val lifeGoals = mutableListOf<GoalEntity>()
        importList("goals") { o ->
            lifeGoals += GoalEntity(o.str("id"), o.str("title"), o.str("horizon"), o.str("category"), o.str("priority"), o.optNullable("targetDate"), o.str("status"), o.int("progressPercent"), o.optJSONArray("milestones")?.toString() ?: "[]", o.optNullable("linkedSavingsGoalId"), o.optNullable("linkedSubjectId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.goals().upsertAll(lifeGoals)

        val journal = mutableListOf<JournalEntryEntity>()
        importList("journalEntries") { o ->
            journal += JournalEntryEntity(o.str("id"), o.str("date"), o.optNullable("title"), o.str("content"), o.optNullable("mood"), o.optJSONArray("gratitude")?.toString() ?: "[]", o.optJSONArray("achievements")?.toString() ?: "[]", o.optNullable("challenges"), o.optJSONObject("prompts")?.toString() ?: "{}", o.optJSONArray("tags")?.toString() ?: "[]", o.str("reflectionType", "daily"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.journal().upsertAll(journal)

        val tasks = mutableListOf<TaskEntity>()
        importList("tasks") { o ->
            tasks += TaskEntity(o.str("id"), o.str("title"), o.str("category"), o.str("priority", "medium"), o.str("status", "todo"), o.str("date"), o.optNullable("dueDate"), o.optNullable("startTime"), o.optNullable("endTime"), o.bool("crossesMidnight"), o.str("blockType", "task"), o.str("recurrence", "none"), o.optNullable("linkedGoalId"), o.optNullable("notes"), o.int("order"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
        }
        db.tasks().upsertAll(tasks)

        val days = mutableListOf<WorkDayEntity>()
        importList("workDays") { o ->
            days += WorkDayEntity(o.str("id"), o.str("status"), o.optDouble("units", 1.0), o.optNullable("startTime"), o.optNullable("endTime"), o.int("breakMinutes"), o.str("notes"), o.optJSONObject("payRule")?.toString(), o.str("updatedAt"))
        }
        db.work().upsertDays(days)

        val workSettings = array("workSettings")
        if (workSettings.length() > 0) {
            val o = workSettings.getJSONObject(0)
            db.work().upsertSettings(WorkSettingsEntity(payRuleJson = o.optJSONObject("payRule")?.toString(), annualPaidLeaveDays = if (o.has("annualPaidLeaveDays")) o.optDouble("annualPaidLeaveDays") else null, updatedAt = o.str("updatedAt")))
            counts["workSettings"] = 1
        }

        return ImportReport(counts, rejected)
    }
}
