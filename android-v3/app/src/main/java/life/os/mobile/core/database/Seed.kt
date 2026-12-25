package life.os.mobile.core.database

import life.os.mobile.core.common.Defaults
import life.os.mobile.core.common.LifeOsTime
import life.os.mobile.core.common.newId

suspend fun LifeOsDatabase.ensureInitialized() {
    if (preferences().get() != null) return
    val now = LifeOsTime.nowIso()
    preferences().upsert(
        PreferencesEntity(
            profileName = "Explorer",
            tagline = "Architect Your Future.",
            currency = "INR",
            timezone = "Asia/Kolkata",
            theme = "dark",
            visualStyle = "dusk",
            accentColor = "indigo",
            dailyStudyTargetMinutes = 120,
            emergencyFundMonthsTarget = 6,
            onboardingCompleted = false,
            demoModeActive = false,
            reducedMotion = false,
            notificationsEnabled = true,
            dashboardWidgetsJson = "[]",
            customExpenseCategoriesJson = Defaults.expenseCategories.joinToString(prefix = "[", postfix = "]") { "\"$it\"" },
            customTaskCategoriesJson = Defaults.taskCategories.joinToString(prefix = "[", postfix = "]") { "\"$it\"" },
            updatedAt = now,
        ),
    )
    study().upsertTimer(
        ActiveTimerEntity(
            status = "idle",
            mode = "pomodoro",
            phase = "focus",
            startedAtMs = null,
            pausedAccumulatedMs = 0,
            targetDurationMs = 25 * 60 * 1000,
            focusMinutes = 25,
            breakMinutes = 5,
            subjectId = null,
            topicId = null,
            notes = "",
        ),
    )
    accounts().upsert(
        AccountEntity(
            id = newId(),
            name = "Cash",
            type = "cash",
            institution = null,
            openingBalanceMinor = 0,
            color = "#C4AAF2",
            isArchived = false,
            isDemo = false,
            createdAt = now,
            updatedAt = now,
        ),
    )
}
