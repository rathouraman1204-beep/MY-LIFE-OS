package life.os.mobile.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "preferences")
data class PreferencesEntity(
    @PrimaryKey val id: String = "default",
    val profileName: String,
    val tagline: String,
    val currency: String,
    val timezone: String,
    val theme: String,
    val visualStyle: String,
    val accentColor: String,
    val dailyStudyTargetMinutes: Int,
    val emergencyFundMonthsTarget: Int,
    val onboardingCompleted: Boolean,
    val demoModeActive: Boolean,
    val reducedMotion: Boolean,
    val notificationsEnabled: Boolean,
    val dashboardWidgetsJson: String,
    val customExpenseCategoriesJson: String,
    val customTaskCategoriesJson: String,
    val updatedAt: String,
)

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    val institution: String?,
    val openingBalanceMinor: Long,
    val color: String,
    val isArchived: Boolean,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(
    tableName = "transactions",
    indices = [Index("accountId"), Index("date"), Index("type"), Index("category")],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: String,
    val amountMinor: Long,
    val accountId: String,
    val toAccountId: String?,
    val category: String,
    val incomeSource: String?,
    val essentiality: String?,
    val date: String,
    val occurredAt: String,
    val description: String,
    val notes: String?,
    val isRecurring: Boolean,
    val recurrenceRule: String,
    val incomeStatus: String?,
    val expectedAmountMinor: Long?,
    val importHash: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "budgets", indices = [Index(value = ["month", "category"], unique = true)])
data class BudgetEntity(
    @PrimaryKey val id: String,
    val month: String,
    val category: String,
    val limitMinor: Long,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey val id: String,
    val name: String,
    val lender: String?,
    val principalMinor: Long?,
    val annualInterestRate: Double?,
    val emiMinor: Long,
    val totalInstallments: Int?,
    val paidInstallments: Int,
    val startDate: String,
    val paymentDay: Int,
    val linkedAccountId: String?,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "loan_payments", indices = [Index("loanId")])
data class LoanPaymentEntity(
    @PrimaryKey val id: String,
    val loanId: String,
    val amountMinor: Long,
    val paymentDate: String,
    val transactionId: String?,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
)

@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val targetAmountMinor: Long,
    val currentSavedMinor: Long,
    val monthlyTargetMinor: Long,
    val targetDate: String,
    val linkedAccountId: String?,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "savings_contributions", indices = [Index("goalId")])
data class SavingsContributionEntity(
    @PrimaryKey val id: String,
    val goalId: String,
    val amountMinor: Long,
    val date: String,
    val notes: String?,
    val transactionId: String?,
    val isDemo: Boolean,
    val createdAt: String,
)

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: String,
    val targetHoursPerWeek: Double,
    val description: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "learning_nodes", indices = [Index("subjectId"), Index("parentId")])
data class LearningNodeEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val parentId: String?,
    val level: String,
    val title: String,
    val difficulty: String,
    val status: String,
    val understanding: Int,
    val nextRevisionDate: String?,
    val studyMinutesLogged: Int,
    val notes: String?,
    val resourcesJson: String,
    val milestoneLabel: String?,
    val order: Int,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "study_sessions", indices = [Index("subjectId"), Index("startedAt")])
data class StudySessionEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val topicId: String?,
    val mode: String,
    val startedAt: String,
    val endedAt: String,
    val durationMinutes: Int,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
)

@Entity(tableName = "active_timer")
data class ActiveTimerEntity(
    @PrimaryKey val id: String = "active",
    val status: String,
    val mode: String,
    val phase: String,
    val startedAtMs: Long?,
    val pausedAccumulatedMs: Long,
    val targetDurationMs: Long,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val subjectId: String?,
    val topicId: String?,
    val notes: String,
)

@Entity(tableName = "coding_items")
data class CodingItemEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val language: String?,
    val progressPercent: Int,
    val exercisesCompleted: Int?,
    val targetExercises: Int?,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val title: String,
    val stage: String,
    val githubUrl: String?,
    val deadline: String?,
    val techStackJson: String,
    val milestonesJson: String,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val frequency: String,
    val targetDaysPerWeek: Int,
    val scheduledDaysJson: String?,
    val reminderTime: String?,
    val notes: String?,
    val archived: Boolean,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "habit_logs", indices = [Index(value = ["habitId", "date"], unique = true)])
data class HabitLogEntity(
    @PrimaryKey val id: String,
    val habitId: String,
    val date: String,
    val status: String,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
)

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey val id: String,
    val title: String,
    val horizon: String,
    val category: String,
    val priority: String,
    val targetDate: String?,
    val status: String,
    val progressPercent: Int,
    val milestonesJson: String,
    val linkedSavingsGoalId: String?,
    val linkedSubjectId: String?,
    val notes: String?,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "journal_entries", indices = [Index("date")])
data class JournalEntryEntity(
    @PrimaryKey val id: String,
    val date: String,
    val title: String?,
    val content: String,
    val mood: String?,
    val gratitudeJson: String,
    val achievementsJson: String,
    val challenges: String?,
    val promptsJson: String,
    val tagsJson: String,
    val reflectionType: String,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "tasks", indices = [Index("date"), Index("status")])
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val priority: String,
    val status: String,
    val date: String,
    val dueDate: String?,
    val startTime: String?,
    val endTime: String?,
    val crossesMidnight: Boolean,
    val blockType: String,
    val recurrence: String,
    val linkedGoalId: String?,
    val notes: String?,
    val order: Int,
    val isDemo: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Entity(tableName = "work_days")
data class WorkDayEntity(
    @PrimaryKey val id: String,
    val status: String,
    val units: Double,
    val startTime: String?,
    val endTime: String?,
    val breakMinutes: Int,
    val notes: String,
    val payRuleJson: String?,
    val updatedAt: String,
)

@Entity(tableName = "work_settings")
data class WorkSettingsEntity(
    @PrimaryKey val id: String = "default",
    val payRuleJson: String?,
    val annualPaidLeaveDays: Double?,
    val updatedAt: String,
)

@Entity(tableName = "sync_outbox")
data class SyncOutboxEntity(
    @PrimaryKey val id: String,
    val tableName: String,
    val recordId: String,
    val op: String,
    val payloadJson: String?,
    val updatedAt: String,
    val queuedAt: Long,
)

@Entity(tableName = "jarvis_messages", indices = [Index("conversationId")])
data class JarvisMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val createdAt: String,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long,
)
