package life.os.mobile.core.cloud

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

class CloudMapper(
    private val db: LifeOsDatabase,
    private val cache: CloudPayloadCache,
) {
    suspend fun localTimestamp(table: String, recordId: String): String? = when (table) {
        "preferences" -> db.preferences().get()?.updatedAt
        "accounts" -> db.accounts().get(recordId)?.updatedAt
        "transactions" -> db.transactions().get(recordId)?.updatedAt
        "budgets" -> db.financeExtra().allBudgets().firstOrNull { it.id == recordId }?.updatedAt
        "loans" -> db.financeExtra().getLoan(recordId)?.updatedAt
        "loanPayments" -> db.financeExtra().allPayments().firstOrNull { it.id == recordId }?.createdAt
        "savingsGoals" -> db.financeExtra().getSaving(recordId)?.updatedAt
        "savingsContributions" -> db.financeExtra().allContributions().firstOrNull { it.id == recordId }?.createdAt
        "subjects" -> db.growthExtra().allSubjects().firstOrNull { it.id == recordId }?.updatedAt
        "learningNodes" -> db.growthExtra().allNodes().firstOrNull { it.id == recordId }?.updatedAt
        "studySessions" -> db.study().getSession(recordId)?.createdAt
        "codingItems" -> db.growthExtra().allCoding().firstOrNull { it.id == recordId }?.updatedAt
        "projects" -> db.growthExtra().allProjects().firstOrNull { it.id == recordId }?.updatedAt
        "habits" -> db.habits().getHabit(recordId)?.updatedAt
        "habitLogs" -> findLog(recordId)?.createdAt
        "goals" -> db.goals().all().firstOrNull { it.id == recordId }?.updatedAt
        "journalEntries" -> db.journal().all().firstOrNull { it.id == recordId }?.updatedAt
        "tasks" -> db.tasks().get(recordId)?.updatedAt
        "workDays" -> db.work().allDays().firstOrNull { it.id == recordId }?.updatedAt
        "workSettings" -> db.work().getSettings()?.updatedAt
        else -> null
    }

    suspend fun exists(table: String, recordId: String): Boolean = localTimestamp(table, recordId) != null || when (table) {
        "preferences" -> db.preferences().get() != null
        "workSettings" -> db.work().getSettings() != null
        else -> false
    }

    suspend fun apply(table: String, recordId: String, payload: JSONObject, remoteUpdatedAt: String) {
        cache.put(table, recordId, payload)
        val o = JSONObject(payload.toString()).put("id", recordId)
        if (!o.has("updatedAt") || o.isNull("updatedAt")) o.put("updatedAt", remoteUpdatedAt)
        when (table) {
            "preferences" -> applyPreferences(o)
            "accounts" -> db.accounts().upsert(account(o))
            "transactions" -> db.transactions().upsert(transaction(o))
            "budgets" -> db.financeExtra().upsertBudget(budget(o))
            "loans" -> db.financeExtra().upsertLoan(loan(o))
            "loanPayments" -> db.financeExtra().upsertPayment(loanPayment(o))
            "savingsGoals" -> db.financeExtra().upsertSaving(saving(o))
            "savingsContributions" -> db.financeExtra().upsertContribution(contribution(o))
            "subjects" -> db.growthExtra().upsertSubject(subject(o))
            "learningNodes" -> db.growthExtra().upsertNode(node(o))
            "studySessions" -> db.study().upsertSession(session(o))
            "codingItems" -> db.growthExtra().upsertCodingItem(coding(o))
            "projects" -> db.growthExtra().upsertProject(project(o))
            "habits" -> db.habits().upsertHabit(habit(o))
            "habitLogs" -> db.habits().upsertLog(habitLog(o))
            "goals" -> db.goals().upsert(goal(o))
            "journalEntries" -> db.journal().upsert(journal(o))
            "tasks" -> db.tasks().upsert(task(o))
            "workDays" -> db.work().upsertDay(workDay(o))
            "workSettings" -> db.work().upsertSettings(workSettings(o))
        }
    }

    suspend fun deleteLocal(table: String, recordId: String) {
        cache.remove(table, recordId)
        when (table) {
            "accounts" -> db.accounts().delete(recordId)
            "transactions" -> db.transactions().delete(recordId)
            "budgets" -> db.financeExtra().deleteBudget(recordId)
            "loans" -> {
                db.financeExtra().deletePaymentsForLoan(recordId)
                db.financeExtra().deleteLoan(recordId)
            }
            "loanPayments" -> db.financeExtra().deletePayment(recordId)
            "savingsGoals" -> {
                db.financeExtra().deleteContributionsForGoal(recordId)
                db.financeExtra().deleteSaving(recordId)
            }
            "savingsContributions" -> db.financeExtra().deleteContribution(recordId)
            "subjects" -> db.growthExtra().deleteSubject(recordId)
            "learningNodes" -> db.growthExtra().deleteNode(recordId)
            "studySessions" -> db.study().deleteSession(recordId)
            "codingItems" -> db.growthExtra().deleteCoding(recordId)
            "projects" -> db.growthExtra().deleteProject(recordId)
            "habits" -> {
                db.habits().deleteLogsForHabit(recordId)
                db.habits().deleteHabit(recordId)
            }
            "habitLogs" -> findLog(recordId)?.let { db.habits().deleteLog(it.habitId, it.date) }
            "goals" -> db.goals().delete(recordId)
            "journalEntries" -> db.journal().delete(recordId)
            "tasks" -> db.tasks().delete(recordId)
            "workDays" -> db.work().deleteDay(recordId)
        }
    }

    suspend fun encode(table: String, recordId: String): JSONObject? {
        val encoded = when (table) {
            "preferences" -> db.preferences().get()?.let { preferencesJson(it) }
            "accounts" -> db.accounts().get(recordId)?.let { accountJson(it) }
            "transactions" -> db.transactions().get(recordId)?.let { transactionJson(it) }
            "budgets" -> db.financeExtra().allBudgets().firstOrNull { it.id == recordId }?.let { budgetJson(it) }
            "loans" -> db.financeExtra().getLoan(recordId)?.let { loanJson(it) }
            "loanPayments" -> db.financeExtra().allPayments().firstOrNull { it.id == recordId }?.let { paymentJson(it) }
            "savingsGoals" -> db.financeExtra().getSaving(recordId)?.let { savingJson(it) }
            "savingsContributions" -> db.financeExtra().allContributions().firstOrNull { it.id == recordId }?.let { contributionJson(it) }
            "subjects" -> db.growthExtra().allSubjects().firstOrNull { it.id == recordId }?.let { subjectJson(it) }
            "learningNodes" -> db.growthExtra().allNodes().firstOrNull { it.id == recordId }?.let { nodeJson(it) }
            "studySessions" -> db.study().getSession(recordId)?.let { sessionJson(it) }
            "codingItems" -> db.growthExtra().allCoding().firstOrNull { it.id == recordId }?.let { codingJson(it) }
            "projects" -> db.growthExtra().allProjects().firstOrNull { it.id == recordId }?.let { projectJson(it) }
            "habits" -> db.habits().getHabit(recordId)?.let { habitJson(it) }
            "habitLogs" -> findLog(recordId)?.let { logJson(it) }
            "goals" -> db.goals().all().firstOrNull { it.id == recordId }?.let { goalJson(it) }
            "journalEntries" -> db.journal().all().firstOrNull { it.id == recordId }?.let { journalJson(it) }
            "tasks" -> db.tasks().get(recordId)?.let { taskJson(it) }
            "workDays" -> db.work().allDays().firstOrNull { it.id == recordId }?.let { workDayJson(it) }
            "workSettings" -> db.work().getSettings()?.let { workSettingsJson(it) }
            else -> null
        } ?: return cache.get(table, recordId)
        val original = cache.get(table, recordId)
        if (original != null) {
            val merged = JSONObject(original.toString())
            encoded.keys().forEach { key -> merged.put(key, encoded.get(key)) }
            return merged
        }
        return encoded
    }

    suspend fun localRecordCount(): Int =
        (if (db.preferences().get() != null) 1 else 0) +
            db.accounts().all().size +
            db.transactions().all().size +
            db.financeExtra().allBudgets().size +
            db.financeExtra().allLoans().size +
            db.financeExtra().allPayments().size +
            db.financeExtra().allSavings().size +
            db.financeExtra().allContributions().size +
            db.growthExtra().allSubjects().size +
            db.growthExtra().allNodes().size +
            db.study().allSessions().size +
            db.growthExtra().allCoding().size +
            db.growthExtra().allProjects().size +
            db.habits().allHabits().size +
            db.habits().allLogs().size +
            db.goals().all().size +
            db.journal().all().size +
            db.tasks().all().size +
            db.work().allDays().size +
            (if (db.work().getSettings() != null) 1 else 0)

    fun glassLevel(payload: JSONObject): Int? =
        if (payload.has("glassLevel") && !payload.isNull("glassLevel")) payload.optInt("glassLevel").coerceIn(0, 2) else null

    private suspend fun applyPreferences(o: JSONObject) {
        val current = db.preferences().get()
        db.preferences().upsert(
            PreferencesEntity(
                profileName = o.str("profileName", current?.profileName ?: "Explorer"),
                tagline = o.str("tagline", current?.tagline ?: "Architect Your Future."),
                currency = o.str("currency", current?.currency ?: "INR"),
                timezone = o.str("timezone", current?.timezone ?: "Asia/Kolkata"),
                theme = o.str("theme", current?.theme ?: "dark"),
                visualStyle = o.str("visualStyle", current?.visualStyle ?: "dusk"),
                accentColor = o.str("accentColor", current?.accentColor ?: "indigo"),
                dailyStudyTargetMinutes = o.int("dailyStudyTargetMinutes", current?.dailyStudyTargetMinutes ?: 120),
                emergencyFundMonthsTarget = o.int("emergencyFundMonthsTarget", current?.emergencyFundMonthsTarget ?: 6),
                onboardingCompleted = (current?.onboardingCompleted == true) || o.bool("onboardingCompleted"),
                demoModeActive = o.bool("demoModeActive"),
                reducedMotion = o.bool("reducedMotion"),
                notificationsEnabled = o.optBoolean("notificationsEnabled", current?.notificationsEnabled ?: true),
                dashboardWidgetsJson = o.optJSONArray("dashboardWidgets")?.toString() ?: current?.dashboardWidgetsJson ?: "[]",
                customExpenseCategoriesJson = o.optJSONArray("customExpenseCategories")?.toString() ?: current?.customExpenseCategoriesJson ?: "[]",
                customTaskCategoriesJson = o.optJSONArray("customTaskCategories")?.toString() ?: current?.customTaskCategoriesJson ?: "[]",
                updatedAt = o.str("updatedAt"),
            ),
        )
    }

    private suspend fun findLog(recordId: String): HabitLogEntity? {
        db.habits().getLog(recordId)?.let { return it }
        val parts = recordId.split(":")
        if (parts.size == 2) return db.habits().allLogs().firstOrNull { it.habitId == parts[0] && it.date == parts[1] }
        return null
    }

    private fun account(o: JSONObject) = AccountEntity(
        o.str("id"), o.str("name"), o.str("type", "cash"), o.optNullable("institution"),
        o.long("openingBalanceMinor"), o.str("color", "#C4AAF2"), o.bool("isArchived"),
        o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
    )

    private fun transaction(o: JSONObject) = TransactionEntity(
        o.str("id"), o.str("type"), o.long("amountMinor"), o.str("accountId"),
        o.optNullable("toAccountId"), o.str("category"), o.optNullable("incomeSource"),
        o.optNullable("essentiality"), o.str("date"), o.str("occurredAt", o.str("date")), o.str("description"),
        o.optNullable("notes"), o.bool("isRecurring"), o.str("recurrenceRule", "none"),
        o.optNullable("incomeStatus"),
        if (o.has("expectedAmountMinor") && !o.isNull("expectedAmountMinor")) o.optLong("expectedAmountMinor") else null,
        o.optNullable("importHash"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
    )

    private fun budget(o: JSONObject) = BudgetEntity(o.str("id"), o.str("month"), o.str("category"), o.long("limitMinor"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun loan(o: JSONObject) = LoanEntity(
        o.str("id"), o.str("name"), o.optNullable("lender"),
        if (o.has("principalMinor") && !o.isNull("principalMinor")) o.optLong("principalMinor") else null,
        if (o.has("annualInterestRate") && !o.isNull("annualInterestRate")) o.optDouble("annualInterestRate") else null,
        o.long("emiMinor"),
        if (o.has("totalInstallments") && !o.isNull("totalInstallments")) o.optInt("totalInstallments") else null,
        o.int("paidInstallments"), o.str("startDate"), o.int("paymentDay", 1),
        o.optNullable("linkedAccountId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
    )
    private fun loanPayment(o: JSONObject) = LoanPaymentEntity(o.str("id"), o.str("loanId"), o.long("amountMinor"), o.str("paymentDate"), o.optNullable("transactionId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"))
    private fun saving(o: JSONObject) = SavingsGoalEntity(o.str("id"), o.str("name"), o.str("category"), o.long("targetAmountMinor"), o.long("currentSavedMinor"), o.long("monthlyTargetMinor"), o.str("targetDate"), o.optNullable("linkedAccountId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun contribution(o: JSONObject) = SavingsContributionEntity(o.str("id"), o.str("goalId"), o.long("amountMinor"), o.str("date"), o.optNullable("notes"), o.optNullable("transactionId"), o.bool("isDemo"), o.str("createdAt"))
    private fun subject(o: JSONObject) = SubjectEntity(o.str("id"), o.str("name"), o.str("color", "#C4AAF2"), o.optDouble("targetHoursPerWeek", 0.0), o.optNullable("description"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun node(o: JSONObject) = LearningNodeEntity(
        o.str("id"), o.str("subjectId"), o.optNullable("parentId"), o.str("level", "topic"), o.str("title"),
        o.str("difficulty", "beginner"), o.str("status", "not_started"), o.int("understanding", 1),
        o.optNullable("nextRevisionDate"), o.int("studyMinutesLogged"), o.optNullable("notes"),
        o.optJSONArray("resources")?.toString() ?: "[]", o.optNullable("milestoneLabel"), o.int("order"),
        o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"),
    )
    private fun session(o: JSONObject) = StudySessionEntity(o.str("id"), o.str("subjectId"), o.optNullable("topicId"), o.str("mode", "manual"), o.str("startedAt"), o.str("endedAt", o.str("startedAt")), o.int("durationMinutes"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt", o.str("startedAt")))
    private fun coding(o: JSONObject) = CodingItemEntity(o.str("id"), o.str("kind"), o.str("title"), o.optNullable("language"), o.int("progressPercent"), if (o.has("exercisesCompleted")) o.optInt("exercisesCompleted") else null, if (o.has("targetExercises")) o.optInt("targetExercises") else null, o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun project(o: JSONObject) = ProjectEntity(o.str("id"), o.str("title"), o.str("stage"), o.optNullable("githubUrl"), o.optNullable("deadline"), o.optJSONArray("techStack")?.toString() ?: "[]", o.optJSONArray("milestones")?.toString() ?: "[]", o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun habit(o: JSONObject) = HabitEntity(o.str("id"), o.str("name"), o.str("category"), o.str("frequency", "daily"), o.int("targetDaysPerWeek", 7), o.optJSONArray("scheduledDays")?.toString(), o.optNullable("reminderTime"), o.optNullable("notes"), o.bool("archived"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun habitLog(o: JSONObject) = HabitLogEntity(o.str("id"), o.str("habitId"), o.str("date"), o.str("status"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"))
    private fun goal(o: JSONObject) = GoalEntity(o.str("id"), o.str("title"), o.str("horizon"), o.str("category"), o.str("priority"), o.optNullable("targetDate"), o.str("status"), o.int("progressPercent"), o.optJSONArray("milestones")?.toString() ?: "[]", o.optNullable("linkedSavingsGoalId"), o.optNullable("linkedSubjectId"), o.optNullable("notes"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun journal(o: JSONObject) = JournalEntryEntity(o.str("id"), o.str("date"), o.optNullable("title"), o.str("content"), o.optNullable("mood"), o.optJSONArray("gratitude")?.toString() ?: "[]", o.optJSONArray("achievements")?.toString() ?: "[]", o.optNullable("challenges"), o.optJSONObject("prompts")?.toString() ?: "{}", o.optJSONArray("tags")?.toString() ?: "[]", o.str("reflectionType", "daily"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun task(o: JSONObject) = TaskEntity(o.str("id"), o.str("title"), o.str("category", "Personal"), o.str("priority", "medium"), o.str("status", "todo"), o.str("date"), o.optNullable("dueDate"), o.optNullable("startTime"), o.optNullable("endTime"), o.bool("crossesMidnight"), o.str("blockType", "task"), o.str("recurrence", "none"), o.optNullable("linkedGoalId"), o.optNullable("notes"), o.int("order"), o.bool("isDemo"), o.str("createdAt"), o.str("updatedAt"))
    private fun workDay(o: JSONObject) = WorkDayEntity(o.str("id"), o.str("status"), o.optDouble("units", 1.0), o.optNullable("startTime"), o.optNullable("endTime"), o.int("breakMinutes"), o.str("notes"), o.optJSONObject("payRule")?.toString(), o.str("updatedAt"))
    private fun workSettings(o: JSONObject) = WorkSettingsEntity(payRuleJson = o.optJSONObject("payRule")?.toString(), annualPaidLeaveDays = if (o.has("annualPaidLeaveDays") && !o.isNull("annualPaidLeaveDays")) o.optDouble("annualPaidLeaveDays") else null, updatedAt = o.str("updatedAt"))

    private fun preferencesJson(e: PreferencesEntity) = JSONObject()
        .put("id", "default")
        .put("profileName", e.profileName)
        .put("tagline", e.tagline)
        .put("currency", e.currency)
        .put("timezone", e.timezone)
        .put("theme", e.theme)
        .put("visualStyle", e.visualStyle)
        .put("accentColor", e.accentColor)
        .put("dailyStudyTargetMinutes", e.dailyStudyTargetMinutes)
        .put("emergencyFundMonthsTarget", e.emergencyFundMonthsTarget)
        .put("onboardingCompleted", e.onboardingCompleted)
        .put("demoModeActive", e.demoModeActive)
        .put("reducedMotion", e.reducedMotion)
        .put("notificationsEnabled", e.notificationsEnabled)
        .put("dashboardWidgets", JSONArray(e.dashboardWidgetsJson.ifBlank { "[]" }))
        .put("customExpenseCategories", JSONArray(e.customExpenseCategoriesJson.ifBlank { "[]" }))
        .put("customTaskCategories", JSONArray(e.customTaskCategoriesJson.ifBlank { "[]" }))
        .put("updatedAt", e.updatedAt)

    private fun accountJson(e: AccountEntity) = JSONObject()
        .put("id", e.id).put("name", e.name).put("type", e.type).putNullable("institution", e.institution)
        .put("openingBalanceMinor", e.openingBalanceMinor).put("color", e.color).put("isArchived", e.isArchived)
        .put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)

    private fun transactionJson(e: TransactionEntity) = JSONObject()
        .put("id", e.id).put("type", e.type).put("amountMinor", e.amountMinor).put("accountId", e.accountId)
        .putNullable("toAccountId", e.toAccountId).put("category", e.category).putNullable("incomeSource", e.incomeSource)
        .putNullable("essentiality", e.essentiality).put("date", e.date).put("occurredAt", e.occurredAt)
        .put("description", e.description).putNullable("notes", e.notes).put("isRecurring", e.isRecurring)
        .put("recurrenceRule", e.recurrenceRule).putNullable("incomeStatus", e.incomeStatus)
        .putNullable("expectedAmountMinor", e.expectedAmountMinor).putNullable("importHash", e.importHash)
        .put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)

    private fun budgetJson(e: BudgetEntity) = JSONObject().put("id", e.id).put("month", e.month).put("category", e.category).put("limitMinor", e.limitMinor).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun loanJson(e: LoanEntity) = JSONObject().put("id", e.id).put("name", e.name).putNullable("lender", e.lender).putNullable("principalMinor", e.principalMinor).putNullable("annualInterestRate", e.annualInterestRate).put("emiMinor", e.emiMinor).putNullable("totalInstallments", e.totalInstallments).put("paidInstallments", e.paidInstallments).put("startDate", e.startDate).put("paymentDay", e.paymentDay).putNullable("linkedAccountId", e.linkedAccountId).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun paymentJson(e: LoanPaymentEntity) = JSONObject().put("id", e.id).put("loanId", e.loanId).put("amountMinor", e.amountMinor).put("paymentDate", e.paymentDate).putNullable("transactionId", e.transactionId).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.createdAt)
    private fun savingJson(e: SavingsGoalEntity) = JSONObject().put("id", e.id).put("name", e.name).put("category", e.category).put("targetAmountMinor", e.targetAmountMinor).put("currentSavedMinor", e.currentSavedMinor).put("monthlyTargetMinor", e.monthlyTargetMinor).put("targetDate", e.targetDate).putNullable("linkedAccountId", e.linkedAccountId).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun contributionJson(e: SavingsContributionEntity) = JSONObject().put("id", e.id).put("goalId", e.goalId).put("amountMinor", e.amountMinor).put("date", e.date).putNullable("notes", e.notes).putNullable("transactionId", e.transactionId).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.createdAt)
    private fun subjectJson(e: SubjectEntity) = JSONObject().put("id", e.id).put("name", e.name).put("color", e.color).put("targetHoursPerWeek", e.targetHoursPerWeek).putNullable("description", e.description).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun nodeJson(e: LearningNodeEntity) = JSONObject().put("id", e.id).put("subjectId", e.subjectId).putNullable("parentId", e.parentId).put("level", e.level).put("title", e.title).put("difficulty", e.difficulty).put("status", e.status).put("understanding", e.understanding).putNullable("nextRevisionDate", e.nextRevisionDate).put("studyMinutesLogged", e.studyMinutesLogged).putNullable("notes", e.notes).put("resources", JSONArray(e.resourcesJson.ifBlank { "[]" })).putNullable("milestoneLabel", e.milestoneLabel).put("order", e.order).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun sessionJson(e: StudySessionEntity) = JSONObject().put("id", e.id).put("subjectId", e.subjectId).putNullable("topicId", e.topicId).put("mode", e.mode).put("startedAt", e.startedAt).put("endedAt", e.endedAt).put("durationMinutes", e.durationMinutes).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.createdAt)
    private fun codingJson(e: CodingItemEntity) = JSONObject().put("id", e.id).put("kind", e.kind).put("title", e.title).putNullable("language", e.language).put("progressPercent", e.progressPercent).putNullable("exercisesCompleted", e.exercisesCompleted).putNullable("targetExercises", e.targetExercises).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun projectJson(e: ProjectEntity) = JSONObject().put("id", e.id).put("title", e.title).put("stage", e.stage).putNullable("githubUrl", e.githubUrl).putNullable("deadline", e.deadline).put("techStack", JSONArray(e.techStackJson.ifBlank { "[]" })).put("milestones", JSONArray(e.milestonesJson.ifBlank { "[]" })).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun habitJson(e: HabitEntity) = JSONObject().put("id", e.id).put("name", e.name).put("category", e.category).put("frequency", e.frequency).put("targetDaysPerWeek", e.targetDaysPerWeek).put("scheduledDays", e.scheduledDaysJson?.let { JSONArray(it) } ?: JSONObject.NULL).putNullable("reminderTime", e.reminderTime).putNullable("notes", e.notes).put("archived", e.archived).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun logJson(e: HabitLogEntity) = JSONObject().put("id", e.id).put("habitId", e.habitId).put("date", e.date).put("status", e.status).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.createdAt)
    private fun goalJson(e: GoalEntity) = JSONObject().put("id", e.id).put("title", e.title).put("horizon", e.horizon).put("category", e.category).put("priority", e.priority).putNullable("targetDate", e.targetDate).put("status", e.status).put("progressPercent", e.progressPercent).put("milestones", JSONArray(e.milestonesJson.ifBlank { "[]" })).putNullable("linkedSavingsGoalId", e.linkedSavingsGoalId).putNullable("linkedSubjectId", e.linkedSubjectId).putNullable("notes", e.notes).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun journalJson(e: JournalEntryEntity) = JSONObject().put("id", e.id).put("date", e.date).putNullable("title", e.title).put("content", e.content).putNullable("mood", e.mood).put("gratitude", JSONArray(e.gratitudeJson.ifBlank { "[]" })).put("achievements", JSONArray(e.achievementsJson.ifBlank { "[]" })).putNullable("challenges", e.challenges).put("prompts", JSONObject(e.promptsJson.ifBlank { "{}" })).put("tags", JSONArray(e.tagsJson.ifBlank { "[]" })).put("reflectionType", e.reflectionType).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun taskJson(e: TaskEntity) = JSONObject().put("id", e.id).put("title", e.title).put("category", e.category).put("priority", e.priority).put("status", e.status).put("date", e.date).putNullable("dueDate", e.dueDate).putNullable("startTime", e.startTime).putNullable("endTime", e.endTime).put("crossesMidnight", e.crossesMidnight).put("blockType", e.blockType).put("recurrence", e.recurrence).putNullable("linkedGoalId", e.linkedGoalId).putNullable("notes", e.notes).put("order", e.order).put("isDemo", e.isDemo).put("createdAt", e.createdAt).put("updatedAt", e.updatedAt)
    private fun workDayJson(e: WorkDayEntity) = JSONObject().put("id", e.id).put("status", e.status).put("units", e.units).putNullable("startTime", e.startTime).putNullable("endTime", e.endTime).put("breakMinutes", e.breakMinutes).put("notes", e.notes).put("payRule", e.payRuleJson?.let { JSONObject(it) } ?: JSONObject.NULL).put("updatedAt", e.updatedAt)
    private fun workSettingsJson(e: WorkSettingsEntity) = JSONObject().put("id", "default").put("payRule", e.payRuleJson?.let { JSONObject(it) } ?: JSONObject.NULL).putNullable("annualPaidLeaveDays", e.annualPaidLeaveDays).put("updatedAt", e.updatedAt)

    private fun JSONObject.str(key: String, fallback: String = "") = optString(key, fallback)
    private fun JSONObject.long(key: String, fallback: Long = 0) = if (has(key) && !isNull(key)) optLong(key) else fallback
    private fun JSONObject.int(key: String, fallback: Int = 0) = if (has(key) && !isNull(key)) optInt(key) else fallback
    private fun JSONObject.bool(key: String) = optBoolean(key, false)
    private fun JSONObject.optNullable(key: String) = if (!has(key) || isNull(key)) null else optString(key)
    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject = put(key, value ?: JSONObject.NULL)
}
