package life.os.mobile.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PreferencesDao {
    @Query("SELECT * FROM preferences WHERE id = 'default'")
    fun observe(): Flow<PreferencesEntity?>

    @Query("SELECT * FROM preferences WHERE id = 'default'")
    suspend fun get(): PreferencesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PreferencesEntity)
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE isArchived = 0 ORDER BY name")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    suspend fun all(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun get(id: String): AccountEntity?

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM accounts")
    fun observeAll(): Flow<List<AccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AccountEntity>)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC, occurredAt DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE date = :date ORDER BY occurredAt DESC")
    fun observeOn(date: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions")
    suspend fun all(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TransactionEntity>)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun get(id: String): TransactionEntity?
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE date = :date ORDER BY `order`, createdAt")
    fun observeOn(date: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY date, `order`")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks")
    suspend fun all(): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: String): TaskEntity?
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY name")
    fun observeActive(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habit_logs WHERE date = :date")
    fun observeLogsOn(date: String): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs")
    fun observeAllLogs(): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habits")
    suspend fun allHabits(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun getHabit(id: String): HabitEntity?

    @Query("SELECT * FROM habit_logs")
    suspend fun allLogs(): List<HabitLogEntity>

    @Query("SELECT * FROM habit_logs WHERE id = :id")
    suspend fun getLog(id: String): HabitLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabit(entity: HabitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabits(entities: List<HabitEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLog(entity: HabitLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLogs(entities: List<HabitLogEntity>)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND date = :date")
    suspend fun deleteLog(habitId: String, date: String)

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun deleteHabit(id: String)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId")
    suspend fun deleteLogsForHabit(habitId: String)

    @Query("SELECT * FROM habits")
    fun observeAllHabits(): Flow<List<HabitEntity>>
}

@Dao
interface StudyDao {
    @Query("SELECT * FROM study_sessions WHERE startedAt LIKE :dayPrefix")
    fun observeSessionsOn(dayPrefix: String): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM active_timer WHERE id = 'active'")
    fun observeTimer(): Flow<ActiveTimerEntity?>

    @Query("SELECT * FROM active_timer WHERE id = 'active'")
    suspend fun getTimer(): ActiveTimerEntity?

    @Query("SELECT * FROM study_sessions")
    suspend fun allSessions(): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions WHERE id = :id")
    suspend fun getSession(id: String): StudySessionEntity?

    @Query("SELECT * FROM study_sessions ORDER BY startedAt DESC")
    fun observeSessions(): Flow<List<StudySessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(entity: StudySessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessions(entities: List<StudySessionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTimer(entity: ActiveTimerEntity)

    @Query("DELETE FROM study_sessions WHERE id = :id")
    suspend fun deleteSession(id: String)
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal_entries ORDER BY date DESC, updatedAt DESC")
    fun observeAll(): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries")
    suspend fun all(): List<JournalEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: JournalEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<JournalEntryEntity>)

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals WHERE status = 'active' ORDER BY priority DESC")
    fun observeActive(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals")
    suspend fun all(): List<GoalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: GoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<GoalEntity>)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface WorkDao {
    @Query("SELECT * FROM work_days WHERE id = :date")
    fun observeDay(date: String): Flow<WorkDayEntity?>

    @Query("SELECT * FROM work_days ORDER BY id DESC")
    fun observeDays(): Flow<List<WorkDayEntity>>

    @Query("SELECT * FROM work_days")
    suspend fun allDays(): List<WorkDayEntity>

    @Query("SELECT * FROM work_settings WHERE id = 'default'")
    suspend fun getSettings(): WorkSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDay(entity: WorkDayEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDays(entities: List<WorkDayEntity>)

    @Query("DELETE FROM work_days WHERE id = :id")
    suspend fun deleteDay(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(entity: WorkSettingsEntity)

    @Query("SELECT * FROM work_settings WHERE id = 'default'")
    fun observeSettings(): Flow<WorkSettingsEntity?>
}

@Dao
interface FinanceExtraDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudgets(entities: List<BudgetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoans(entities: List<LoanEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoanPayments(entities: List<LoanPaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavings(entities: List<SavingsGoalEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContributions(entities: List<SavingsContributionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSaving(entity: SavingsGoalEntity)

    @Query("SELECT * FROM savings_goals")
    fun observeSavings(): Flow<List<SavingsGoalEntity>>

    @Query("SELECT * FROM savings_goals")
    suspend fun allSavings(): List<SavingsGoalEntity>

    @Query("SELECT * FROM budgets")
    suspend fun allBudgets(): List<BudgetEntity>

    @Query("SELECT * FROM loans")
    suspend fun allLoans(): List<LoanEntity>

    @Query("SELECT * FROM loan_payments")
    suspend fun allPayments(): List<LoanPaymentEntity>

    @Query("SELECT * FROM savings_contributions")
    suspend fun allContributions(): List<SavingsContributionEntity>

    @Query("SELECT * FROM budgets")
    fun observeBudgets(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM loans")
    fun observeLoans(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loan_payments")
    fun observePayments(): Flow<List<LoanPaymentEntity>>

    @Query("SELECT * FROM savings_contributions")
    fun observeContributions(): Flow<List<SavingsContributionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(entity: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoan(entity: LoanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPayment(entity: LoanPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContribution(entity: SavingsContributionEntity)

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun deleteBudget(id: String)

    @Query("DELETE FROM loans WHERE id = :id")
    suspend fun deleteLoan(id: String)

    @Query("DELETE FROM loan_payments WHERE loanId = :loanId")
    suspend fun deletePaymentsForLoan(loanId: String)

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId")
    suspend fun paymentsForLoan(loanId: String): List<LoanPaymentEntity>

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId AND paymentDate = :date")
    suspend fun paymentsOn(loanId: String, date: String): List<LoanPaymentEntity>

    @Query("SELECT * FROM loan_payments WHERE transactionId = :transactionId LIMIT 1")
    suspend fun paymentForTransaction(transactionId: String): LoanPaymentEntity?

    @Query("DELETE FROM loan_payments WHERE id = :id")
    suspend fun deletePayment(id: String)

    @Query("SELECT * FROM savings_contributions WHERE transactionId = :transactionId LIMIT 1")
    suspend fun contributionForTransaction(transactionId: String): SavingsContributionEntity?

    @Query("SELECT * FROM savings_contributions WHERE goalId = :goalId")
    suspend fun contributionsForGoal(goalId: String): List<SavingsContributionEntity>

    @Query("DELETE FROM savings_contributions WHERE goalId = :goalId")
    suspend fun deleteContributionsForGoal(goalId: String)

    @Query("DELETE FROM savings_contributions WHERE id = :id")
    suspend fun deleteContribution(id: String)

    @Query("DELETE FROM savings_goals WHERE id = :id")
    suspend fun deleteSaving(id: String)

    @Query("SELECT * FROM savings_goals WHERE id = :id")
    suspend fun getSaving(id: String): SavingsGoalEntity?

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun getLoan(id: String): LoanEntity?
}

@Dao
interface GrowthExtraDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubjects(entities: List<SubjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNodes(entities: List<LearningNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoding(entities: List<CodingItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProjects(entities: List<ProjectEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubject(entity: SubjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProject(entity: ProjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCodingItem(entity: CodingItemEntity)

    @Query("SELECT * FROM subjects")
    fun observeSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM learning_nodes")
    fun observeNodes(): Flow<List<LearningNodeEntity>>

    @Query("SELECT * FROM projects")
    fun observeProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM coding_items")
    fun observeCoding(): Flow<List<CodingItemEntity>>

    @Query("SELECT * FROM subjects")
    suspend fun allSubjects(): List<SubjectEntity>

    @Query("SELECT * FROM learning_nodes")
    suspend fun allNodes(): List<LearningNodeEntity>

    @Query("SELECT * FROM projects")
    suspend fun allProjects(): List<ProjectEntity>

    @Query("SELECT * FROM coding_items")
    suspend fun allCoding(): List<CodingItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNode(entity: LearningNodeEntity)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteSubject(id: String)

    @Query("DELETE FROM learning_nodes WHERE id = :id")
    suspend fun deleteNode(id: String)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: String)

    @Query("DELETE FROM coding_items WHERE id = :id")
    suspend fun deleteCoding(id: String)
}

@Dao
interface JarvisDao {
    @Query("SELECT * FROM jarvis_messages WHERE conversationId = :conversationId ORDER BY createdAt")
    fun observe(conversationId: String): Flow<List<JarvisMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: JarvisMessageEntity)

    @Query("DELETE FROM jarvis_messages WHERE conversationId = :conversationId")
    suspend fun clear(conversationId: String)
}

@Dao
interface SearchDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 8")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SyncOutboxEntity)

    @Query("SELECT * FROM sync_outbox ORDER BY queuedAt")
    suspend fun all(): List<SyncOutboxEntity>

    @Query("SELECT * FROM sync_outbox WHERE id = :id")
    suspend fun get(id: String): SyncOutboxEntity?

    @Query("DELETE FROM sync_outbox WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun observeCount(): Flow<Int>
}
