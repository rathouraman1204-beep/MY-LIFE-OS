package life.os.mobile.ui

import androidx.compose.ui.test.*
import life.os.mobile.core.common.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
class WorkFlowTest : UiTest() {
    @Test
    fun setUpPayAndRecordSalaryForSelectedMonth() {
        start("work", seeded = false)
        tap("Set up pay")
        type("Pay per month", "50000")
        type("Payday", "5")
        tap("Save pay settings")
        await("rule") { state.workSettings?.payRuleJson != null }
        tapIcon("Previous")
        tap("Record salary")
        tap("Mark received")
        await("salary") { state.transactions.size == 1 }
        val prev = java.time.YearMonth.parse(app.today.take(7)).minusMonths(1)
        assertEquals("$prev-05", state.transactions.single().date)
        assertEquals(50_000_00L, state.transactions.single().amountMinor)
        see("Salary received")
    }

    @Test
    fun quickMarkKeepsDetailsAndGridEditsDays() {
        start("work", seeded = false)
        db { app.repo.saveWorkDay(app.today, "worked", 1.0, "09:00", "17:00", 30, "Office") }
        tap("Half day")
        await("half") { state.workDays.single().units == 0.5 }
        assertEquals("09:00", state.workDays.single().startTime)
        assertEquals("Office", state.workDays.single().notes)
        val other = app.today.take(8) + if (app.today.endsWith("15")) "16" else "15"
        click(hasContentDescription(Labels.date(other), substring = true))
        tap("Day off")
        tap("Save day")
        await("day off") { state.workDays.any { it.id == other && it.status == "day_off" } }
        assertTrue(state.workDays.size == 2)
    }
}
