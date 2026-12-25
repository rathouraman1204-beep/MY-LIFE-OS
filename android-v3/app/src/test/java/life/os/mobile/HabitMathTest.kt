package life.os.mobile

import life.os.mobile.core.common.HabitMath
import org.junit.Assert.assertEquals
import org.junit.Test

class HabitMathTest {
    @Test
    fun skippedRestDayPreservesStreakWithoutCountingAsCompleted() {
        val stats = HabitMath.compute(
            habitId = "h1",
            frequency = "daily",
            targetDaysPerWeek = 7,
            scheduledDays = 0,
            logs = listOf(
                "2026-12-06" to "completed",
                "2026-12-07" to "skipped",
                "2026-12-08" to "completed",
            ),
            todayIso = "2026-12-08",
        )
        assertEquals(2, stats.currentStreak)
        assertEquals("completed", stats.todayStatus)
        assertEquals(2, stats.weeklyCompleted)
    }
}
