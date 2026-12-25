package life.os.mobile.core.data

import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.database.LifeOsDatabase
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupExporter @Inject constructor(
    private val db: LifeOsDatabase,
) {
    suspend fun exportJson(): String {
        val data = JSONObject()
        db.preferences().get()?.let { p ->
            data.put("preferences", JSONArray().put(JSONObject().apply {
                put("id", p.id)
                put("profileName", p.profileName)
                put("tagline", p.tagline)
                put("currency", p.currency)
                put("timezone", p.timezone)
                put("theme", p.theme)
                put("visualStyle", p.visualStyle)
                put("accentColor", p.accentColor)
                put("dailyStudyTargetMinutes", p.dailyStudyTargetMinutes)
                put("emergencyFundMonthsTarget", p.emergencyFundMonthsTarget)
                put("onboardingCompleted", p.onboardingCompleted)
                put("demoModeActive", p.demoModeActive)
                put("reducedMotion", p.reducedMotion)
                put("notificationsEnabled", p.notificationsEnabled)
                put("dashboardWidgets", JSONArray(p.dashboardWidgetsJson))
                put("customExpenseCategories", JSONArray(p.customExpenseCategoriesJson))
                put("customTaskCategories", JSONArray(p.customTaskCategoriesJson))
                put("updatedAt", p.updatedAt)
            }))
        } ?: data.put("preferences", JSONArray())

        data.put("accounts", JSONArray().also { arr ->
            db.accounts().all().forEach { a ->
                arr.put(JSONObject().apply {
                    put("id", a.id); put("name", a.name); put("type", a.type)
                    put("institution", a.institution); put("openingBalanceMinor", a.openingBalanceMinor)
                    put("color", a.color); put("isArchived", a.isArchived); put("isDemo", a.isDemo)
                    put("createdAt", a.createdAt); put("updatedAt", a.updatedAt)
                })
            }
        })
        data.put("transactions", JSONArray().also { arr ->
            db.transactions().all().forEach { t ->
                arr.put(JSONObject().apply {
                    put("id", t.id); put("type", t.type); put("amountMinor", t.amountMinor)
                    put("accountId", t.accountId); put("toAccountId", t.toAccountId); put("category", t.category)
                    put("incomeSource", t.incomeSource); put("essentiality", t.essentiality); put("date", t.date)
                    put("occurredAt", t.occurredAt); put("description", t.description); put("notes", t.notes)
                    put("isRecurring", t.isRecurring); put("recurrenceRule", t.recurrenceRule)
                    put("incomeStatus", t.incomeStatus); put("expectedAmountMinor", t.expectedAmountMinor)
                    put("importHash", t.importHash); put("isDemo", t.isDemo)
                    put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
                })
            }
        })
        data.put("budgets", JSONArray().also { arr ->
            db.financeExtra().allBudgets().forEach { b ->
                arr.put(JSONObject().apply {
                    put("id", b.id); put("month", b.month); put("category", b.category)
                    put("limitMinor", b.limitMinor); put("notes", b.notes); put("isDemo", b.isDemo)
                    put("createdAt", b.createdAt); put("updatedAt", b.updatedAt)
                })
            }
        })
        data.put("loans", JSONArray().also { arr ->
            db.financeExtra().allLoans().forEach { l ->
                arr.put(JSONObject().apply {
                    put("id", l.id); put("name", l.name); put("lender", l.lender)
                    put("principalMinor", l.principalMinor); put("annualInterestRate", l.annualInterestRate)
                    put("emiMinor", l.emiMinor); put("totalInstallments", l.totalInstallments)
                    put("paidInstallments", l.paidInstallments); put("startDate", l.startDate)
                    put("paymentDay", l.paymentDay); put("linkedAccountId", l.linkedAccountId)
                    put("notes", l.notes); put("isDemo", l.isDemo)
                    put("createdAt", l.createdAt); put("updatedAt", l.updatedAt)
                })
            }
        })
        data.put("loanPayments", JSONArray().also { arr ->
            db.financeExtra().allPayments().forEach { p ->
                arr.put(JSONObject().apply {
                    put("id", p.id); put("loanId", p.loanId); put("amountMinor", p.amountMinor)
                    put("paymentDate", p.paymentDate); put("transactionId", p.transactionId)
                    put("notes", p.notes); put("isDemo", p.isDemo); put("createdAt", p.createdAt)
                })
            }
        })
        data.put("savingsGoals", JSONArray().also { arr ->
            db.financeExtra().allSavings().forEach { g ->
                arr.put(JSONObject().apply {
                    put("id", g.id); put("name", g.name); put("category", g.category)
                    put("targetAmountMinor", g.targetAmountMinor); put("currentSavedMinor", g.currentSavedMinor)
                    put("monthlyTargetMinor", g.monthlyTargetMinor); put("targetDate", g.targetDate)
                    put("linkedAccountId", g.linkedAccountId); put("notes", g.notes); put("isDemo", g.isDemo)
                    put("createdAt", g.createdAt); put("updatedAt", g.updatedAt)
                })
            }
        })
        data.put("savingsContributions", JSONArray().also { arr ->
            db.financeExtra().allContributions().forEach { c ->
                arr.put(JSONObject().apply {
                    put("id", c.id); put("goalId", c.goalId); put("amountMinor", c.amountMinor)
                    put("date", c.date); put("notes", c.notes); put("transactionId", c.transactionId)
                    put("isDemo", c.isDemo); put("createdAt", c.createdAt)
                })
            }
        })
        data.put("subjects", JSONArray().also { arr ->
            db.growthExtra().allSubjects().forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("color", s.color)
                    put("targetHoursPerWeek", s.targetHoursPerWeek); put("description", s.description)
                    put("isDemo", s.isDemo); put("createdAt", s.createdAt); put("updatedAt", s.updatedAt)
                })
            }
        })
        data.put("learningNodes", JSONArray().also { arr ->
            db.growthExtra().allNodes().forEach { n ->
                arr.put(JSONObject().apply {
                    put("id", n.id); put("subjectId", n.subjectId); put("parentId", n.parentId)
                    put("level", n.level); put("title", n.title); put("difficulty", n.difficulty)
                    put("status", n.status); put("understanding", n.understanding)
                    put("nextRevisionDate", n.nextRevisionDate); put("studyMinutesLogged", n.studyMinutesLogged)
                    put("notes", n.notes); put("resources", JSONArray(n.resourcesJson))
                    put("milestoneLabel", n.milestoneLabel); put("order", n.order); put("isDemo", n.isDemo)
                    put("createdAt", n.createdAt); put("updatedAt", n.updatedAt)
                })
            }
        })
        data.put("studySessions", JSONArray().also { arr ->
            db.study().allSessions().forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id); put("subjectId", s.subjectId); put("topicId", s.topicId)
                    put("mode", s.mode); put("startedAt", s.startedAt); put("endedAt", s.endedAt)
                    put("durationMinutes", s.durationMinutes); put("notes", s.notes)
                    put("isDemo", s.isDemo); put("createdAt", s.createdAt)
                })
            }
        })
        data.put("codingItems", JSONArray().also { arr ->
            db.growthExtra().allCoding().forEach { c ->
                arr.put(JSONObject().apply {
                    put("id", c.id); put("kind", c.kind); put("title", c.title); put("language", c.language)
                    put("progressPercent", c.progressPercent); put("exercisesCompleted", c.exercisesCompleted)
                    put("targetExercises", c.targetExercises); put("notes", c.notes); put("isDemo", c.isDemo)
                    put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
                })
            }
        })
        data.put("projects", JSONArray().also { arr ->
            db.growthExtra().allProjects().forEach { p ->
                arr.put(JSONObject().apply {
                    put("id", p.id); put("title", p.title); put("stage", p.stage); put("githubUrl", p.githubUrl)
                    put("deadline", p.deadline); put("techStack", JSONArray(p.techStackJson))
                    put("milestones", JSONArray(p.milestonesJson)); put("notes", p.notes); put("isDemo", p.isDemo)
                    put("createdAt", p.createdAt); put("updatedAt", p.updatedAt)
                })
            }
        })
        data.put("habits", JSONArray().also { arr ->
            db.habits().allHabits().forEach { h ->
                arr.put(JSONObject().apply {
                    put("id", h.id); put("name", h.name); put("category", h.category); put("frequency", h.frequency)
                    put("targetDaysPerWeek", h.targetDaysPerWeek)
                    put("scheduledDays", h.scheduledDaysJson?.let { JSONArray(it) })
                    put("reminderTime", h.reminderTime); put("notes", h.notes)
                    put("archived", h.archived); put("isDemo", h.isDemo)
                    put("createdAt", h.createdAt); put("updatedAt", h.updatedAt)
                })
            }
        })
        data.put("habitLogs", JSONArray().also { arr ->
            db.habits().allLogs().forEach { l ->
                arr.put(JSONObject().apply {
                    put("id", l.id); put("habitId", l.habitId); put("date", l.date); put("status", l.status)
                    put("notes", l.notes); put("isDemo", l.isDemo); put("createdAt", l.createdAt)
                })
            }
        })
        data.put("goals", JSONArray().also { arr ->
            db.goals().all().forEach { g ->
                arr.put(JSONObject().apply {
                    put("id", g.id); put("title", g.title); put("horizon", g.horizon); put("category", g.category)
                    put("priority", g.priority); put("targetDate", g.targetDate); put("status", g.status)
                    put("progressPercent", g.progressPercent); put("milestones", JSONArray(g.milestonesJson))
                    put("linkedSavingsGoalId", g.linkedSavingsGoalId); put("linkedSubjectId", g.linkedSubjectId)
                    put("notes", g.notes); put("isDemo", g.isDemo)
                    put("createdAt", g.createdAt); put("updatedAt", g.updatedAt)
                })
            }
        })
        data.put("journalEntries", JSONArray().also { arr ->
            db.journal().all().forEach { j ->
                arr.put(JSONObject().apply {
                    put("id", j.id); put("date", j.date); put("title", j.title); put("content", j.content)
                    put("mood", j.mood); put("gratitude", JSONArray(j.gratitudeJson))
                    put("achievements", JSONArray(j.achievementsJson)); put("challenges", j.challenges)
                    put("prompts", JSONObject(j.promptsJson)); put("tags", JSONArray(j.tagsJson))
                    put("reflectionType", j.reflectionType); put("isDemo", j.isDemo)
                    put("createdAt", j.createdAt); put("updatedAt", j.updatedAt)
                })
            }
        })
        data.put("tasks", JSONArray().also { arr ->
            db.tasks().all().forEach { t ->
                arr.put(JSONObject().apply {
                    put("id", t.id); put("title", t.title); put("category", t.category); put("priority", t.priority)
                    put("status", t.status); put("date", t.date); put("dueDate", t.dueDate)
                    put("startTime", t.startTime); put("endTime", t.endTime); put("crossesMidnight", t.crossesMidnight)
                    put("blockType", t.blockType); put("recurrence", t.recurrence); put("linkedGoalId", t.linkedGoalId)
                    put("notes", t.notes); put("order", t.order); put("isDemo", t.isDemo)
                    put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
                })
            }
        })
        data.put("workDays", JSONArray().also { arr ->
            db.work().allDays().forEach { d ->
                arr.put(JSONObject().apply {
                    put("id", d.id); put("status", d.status); put("units", d.units)
                    put("startTime", d.startTime); put("endTime", d.endTime); put("breakMinutes", d.breakMinutes)
                    put("notes", d.notes); put("payRule", d.payRuleJson?.let { JSONObject(it) })
                    put("updatedAt", d.updatedAt)
                })
            }
        })
        data.put("workSettings", JSONArray().also { arr ->
            db.work().getSettings()?.let { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id); put("payRule", s.payRuleJson?.let { JSONObject(it) })
                    put("annualPaidLeaveDays", s.annualPaidLeaveDays); put("updatedAt", s.updatedAt)
                })
            }
        })

        return JSONObject()
            .put("schemaVersion", 1)
            .put("app", "LIFE_OS")
            .put("exportedAt", LifeOsTime.nowIso())
            .put("data", data)
            .toString(2)
    }
}
