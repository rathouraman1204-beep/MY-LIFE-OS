package life.os.mobile.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        PreferencesEntity::class,
        AccountEntity::class,
        TransactionEntity::class,
        BudgetEntity::class,
        LoanEntity::class,
        LoanPaymentEntity::class,
        SavingsGoalEntity::class,
        SavingsContributionEntity::class,
        SubjectEntity::class,
        LearningNodeEntity::class,
        StudySessionEntity::class,
        ActiveTimerEntity::class,
        CodingItemEntity::class,
        ProjectEntity::class,
        HabitEntity::class,
        HabitLogEntity::class,
        GoalEntity::class,
        JournalEntryEntity::class,
        TaskEntity::class,
        WorkDayEntity::class,
        WorkSettingsEntity::class,
        SyncOutboxEntity::class,
        JarvisMessageEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class LifeOsDatabase : RoomDatabase() {
    abstract fun preferences(): PreferencesDao
    abstract fun accounts(): AccountDao
    abstract fun transactions(): TransactionDao
    abstract fun tasks(): TaskDao
    abstract fun habits(): HabitDao
    abstract fun study(): StudyDao
    abstract fun journal(): JournalDao
    abstract fun goals(): GoalDao
    abstract fun work(): WorkDao
    abstract fun financeExtra(): FinanceExtraDao
    abstract fun growthExtra(): GrowthExtraDao
    abstract fun jarvis(): JarvisDao
    abstract fun search(): SearchDao
    abstract fun outbox(): OutboxDao
}
