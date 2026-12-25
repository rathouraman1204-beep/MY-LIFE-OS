package life.os.mobile

import life.os.mobile.core.common.PlannerMath
import life.os.mobile.core.common.TimeSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerMathTest {
    @Test
    fun overnightShiftCrossesMidnightAndConflictsWithNextMorning() {
        val night = PlannerMath.resolveBlockInterval(
            TimeSpan("night", "2026-12-08", "22:30", "06:00", crossesMidnight = true),
        )
        assertEquals(true, night?.crossesMidnight)
        val conflicts = PlannerMath.detectConflicts(
            listOf(
                TimeSpan("night", "2026-12-08", "22:30", "06:00", true),
                TimeSpan("morning", "2026-12-09", "05:30", "07:00"),
            ),
        )
        assertTrue(conflicts.any { it.first == "night" && it.second == "morning" || it.first == "morning" && it.second == "night" })
    }

    @Test
    fun sameDayBlocksWithoutOverlapAreClear() {
        val conflicts = PlannerMath.detectConflicts(
            listOf(
                TimeSpan("a", "2026-12-08", "09:00", "10:00"),
                TimeSpan("b", "2026-12-08", "10:00", "11:00"),
            ),
        )
        assertEquals(0, conflicts.size)
    }
}
